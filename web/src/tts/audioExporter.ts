import type { SpeechSegment, TtsEngineId } from '../types/document';

function skipId3v2Header(bytes: Uint8Array): number {
  if (bytes.length >= 10 && bytes[0] === 0x49 && bytes[1] === 0x44 && bytes[2] === 0x33) {
    const size =
      ((bytes[6] & 0x7f) << 21) |
      ((bytes[7] & 0x7f) << 14) |
      ((bytes[8] & 0x7f) << 7) |
      (bytes[9] & 0x7f);
    const total = 10 + size;
    return total < bytes.length ? total : 0;
  }
  return 0;
}

function extractWavPcm(bytes: Uint8Array): { sampleRate: number; pcm: Uint8Array } | null {
  if (bytes.length < 44) return null;
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  const sampleRate = view.getUint32(24, true) || 24000;
  // Find 'data' chunk
  let offset = 12;
  while (offset + 8 <= bytes.length) {
    const id = String.fromCharCode(
      bytes[offset],
      bytes[offset + 1],
      bytes[offset + 2],
      bytes[offset + 3],
    );
    const chunkSize = view.getUint32(offset + 4, true);
    if (id === 'data') {
      const start = offset + 8;
      const end = Math.min(bytes.length, start + chunkSize);
      return { sampleRate, pcm: bytes.subarray(start, end) };
    }
    offset += 8 + chunkSize + (chunkSize % 2);
  }
  return { sampleRate, pcm: bytes.subarray(44) };
}

function buildMergedWav(pcmChunks: Uint8Array[], sampleRate: number): Blob {
  const silenceBytes = Math.round(sampleRate * 0.14) * 2; // 140ms silence between sentences
  const silence = new Uint8Array(silenceBytes);
  let totalPcm = 0;
  for (let i = 0; i < pcmChunks.length; i++) {
    totalPcm += pcmChunks[i].length;
    if (i < pcmChunks.length - 1) totalPcm += silenceBytes;
  }

  const out = new Uint8Array(44 + totalPcm);
  const view = new DataView(out.buffer);
  const writeStr = (off: number, s: string) => {
    for (let i = 0; i < s.length; i++) view.setUint8(off + i, s.charCodeAt(i));
  };
  writeStr(0, 'RIFF');
  view.setUint32(4, 36 + totalPcm, true);
  writeStr(8, 'WAVE');
  writeStr(12, 'fmt ');
  view.setUint32(16, 16, true);
  view.setUint16(20, 1, true);
  view.setUint16(22, 1, true);
  view.setUint32(24, sampleRate, true);
  view.setUint32(28, sampleRate * 2, true);
  view.setUint16(32, 2, true);
  view.setUint16(34, 16, true);
  writeStr(36, 'data');
  view.setUint32(40, totalPcm, true);

  let cursor = 44;
  for (let i = 0; i < pcmChunks.length; i++) {
    out.set(pcmChunks[i], cursor);
    cursor += pcmChunks[i].length;
    if (i < pcmChunks.length - 1) {
      out.set(silence, cursor);
      cursor += silenceBytes;
    }
  }
  return new Blob([out], { type: 'audio/wav' });
}

export async function exportDocumentAudio(
  documentTitle: string,
  segments: SpeechSegment[],
  engineId: TtsEngineId,
  synthesizeBlob: (seg: SpeechSegment) => Promise<Blob>,
  onProgress: (done: number, total: number) => void,
  signal?: AbortSignal,
): Promise<{ filename: string; count: number }> {
  if (engineId === 'web-speech') {
    throw new Error('브라우저 기본 음성(Web Speech)은 오디오 파일 추출을 지원하지 않습니다. Supertonic 또는 클라우드 엔진을 선택해 주세요.');
  }

  const isWavEngine = engineId === 'supertonic' || engineId === 'supertonic-2';
  const total = segments.length;
  let done = 0;
  let wavSampleRate = 24000;
  const chunks: Uint8Array[] = [];

  for (const seg of segments) {
    if (signal?.aborted) {
      throw new Error('오디오 내보내기가 취소되었습니다.');
    }
    const text = seg.spokenText.trim();
    if (text) {
      const blob = await synthesizeBlob(seg);
      const buf = new Uint8Array(await blob.arrayBuffer());
      if (isWavEngine) {
        const parsed = extractWavPcm(buf);
        if (parsed && parsed.pcm.length > 0) {
          wavSampleRate = parsed.sampleRate;
          chunks.push(parsed.pcm);
        }
      } else {
        const start = skipId3v2Header(buf);
        if (start < buf.length) {
          chunks.push(buf.subarray(start));
        }
      }
    }
    done++;
    onProgress(done, total);
  }

  if (chunks.length === 0) {
    throw new Error('내보낼 오디오 문장이 없습니다.');
  }

  const finalBlob = isWavEngine
    ? buildMergedWav(chunks, wavSampleRate)
    : new Blob(chunks as BlobPart[], { type: 'audio/mpeg' });
  const ext = isWavEngine ? 'wav' : 'mp3';
  const safeName = documentTitle.replace(/[\\/:*?"<>|]/g, '_').trim().slice(0, 48) || 'geulsum_audio';
  const filename = `${safeName}.${ext}`;

  const url = URL.createObjectURL(finalBlob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  document.body.removeChild(a);
  setTimeout(() => URL.revokeObjectURL(url), 5000);

  return { filename, count: done };
}
