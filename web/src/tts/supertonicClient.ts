import * as ort from 'onnxruntime-web';
import type { SpeechLanguage } from '../types/document';
import { supertonicModelStore, supertonic2ModelStore, type SupertonicModelStore } from './supertonicModelStore';

const DEFAULT_FLOW_STEPS = 5;
const VALID_VOICES = new Set(['F1', 'F2', 'F3', 'F4', 'F5', 'M1', 'M2', 'M3', 'M4', 'M5']);

interface VoiceStyleData {
  ttlDims: number[];
  ttlData: Float32Array;
  dpDims: number[];
  dpData: Float32Array;
}

function flattenNestedNumbers(arr: unknown, out: number[] = []): number[] {
  if (Array.isArray(arr)) {
    for (const item of arr) flattenNestedNumbers(item, out);
  } else if (typeof arr === 'number') {
    out.push(arr);
  }
  return out;
}

/** Seeded PRNG (mulberry32) + Box-Muller for reproducible Gaussian latent noise. */
function createGaussianRng(seed: number): () => number {
  let a = seed >>> 0;
  const nextUniform = () => {
    a = (a + 0x6d2b79f5) >>> 0;
    let t = Math.imul(a ^ (a >>> 15), 1 | a);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
  let spare: number | null = null;
  return () => {
    if (spare !== null) {
      const v = spare;
      spare = null;
      return v;
    }
    const u1 = Math.max(1e-7, nextUniform());
    const u2 = nextUniform();
    const mag = Math.sqrt(-2.0 * Math.log(u1));
    spare = mag * Math.sin(2.0 * Math.PI * u2);
    return mag * Math.cos(2.0 * Math.PI * u2);
  };
}

function preprocessText(rawText: string, lang: 'ko' | 'en'): string {
  let text = rawText
    .replace(/[·ㆍ…]/g, ', ')
    .replace(/[「」『』]/g, '"')
    .replace(/[〈〉《》【】]/g, ' ')
    .replace(/①/g, '1. ').replace(/②/g, '2. ').replace(/③/g, '3. ')
    .replace(/④/g, '4. ').replace(/⑤/g, '5. ').replace(/⑥/g, '6. ')
    .replace(/⑦/g, '7. ').replace(/⑧/g, '8. ').replace(/⑨/g, '9. ').replace(/⑩/g, '10. ');
  if (lang === 'ko') {
    text = text
      .replace(/(\d)\s*[~～]\s*(\d)/g, '$1에서 $2')
      .replace(/[~～]/g, ', ')
      .replace(/%/g, ' 퍼센트')
      .replace(/℃/g, ' 도');
  }
  const nfkd = text.normalize('NFKD').replace(/\s{2,}/g, ' ').trim();
  const safe = nfkd.endsWith('.') || nfkd.endsWith('!') || nfkd.endsWith('?') ? nfkd : `${nfkd}.`;
  return `<${lang}>${safe}</${lang}>`;
}

function chunkText(text: string, maxLen: number): string[] {
  const clean = text.replace(/\s{2,}/g, ' ').trim();
  if (clean.length <= maxLen) return [clean];
  const chunks: string[] = [];
  let rest = clean;
  while (rest.length > maxLen) {
    let splitAt = -1;
    for (const sep of ['. ', '! ', '? ', '。', ', ', '; ', ' ']) {
      const idx = rest.lastIndexOf(sep, maxLen);
      if (idx >= Math.floor(maxLen * 0.35)) {
        splitAt = idx + sep.length;
        break;
      }
    }
    if (splitAt <= 0) splitAt = maxLen;
    const part = rest.slice(0, splitAt).trim();
    if (part) chunks.push(part);
    rest = rest.slice(splitAt).trim();
  }
  if (rest) chunks.push(rest);
  return chunks;
}

function applyEdgeFade(samples: Float32Array, sampleRate: number): void {
  const fadeSamples = Math.min(Math.floor(samples.length / 4), Math.round(sampleRate * 0.008));
  for (let i = 0; i < fadeSamples; i++) {
    const g = i / Math.max(1, fadeSamples);
    samples[i] *= g;
    samples[samples.length - 1 - i] *= g;
  }
}

export function encodeWav16BitMono(samples: Float32Array, sampleRate: number): Blob {
  const numBytes = samples.length * 2;
  const buffer = new ArrayBuffer(44 + numBytes);
  const view = new DataView(buffer);

  const writeStr = (offset: number, s: string) => {
    for (let i = 0; i < s.length; i++) view.setUint8(offset + i, s.charCodeAt(i));
  };

  writeStr(0, 'RIFF');
  view.setUint32(4, 36 + numBytes, true);
  writeStr(8, 'WAVE');
  writeStr(12, 'fmt ');
  view.setUint32(16, 16, true);
  view.setUint16(20, 1, true); // PCM
  view.setUint16(22, 1, true); // mono
  view.setUint32(24, sampleRate, true);
  view.setUint32(28, sampleRate * 2, true);
  view.setUint16(32, 2, true);
  view.setUint16(34, 16, true);
  writeStr(36, 'data');
  view.setUint32(40, numBytes, true);

  let offset = 44;
  for (let i = 0; i < samples.length; i++, offset += 2) {
    const s = Math.max(-1, Math.min(1, samples[i]));
    view.setInt16(offset, s < 0 ? s * 0x8000 : s * 0x7fff, true);
  }
  return new Blob([buffer], { type: 'audio/wav' });
}

class SupertonicOnnxWebClient {
  private readonly modelStore: SupertonicModelStore;
  private dpSession: ort.InferenceSession | null = null;
  private textEncSession: ort.InferenceSession | null = null;
  private vectorEstSession: ort.InferenceSession | null = null;
  private vocoderSession: ort.InferenceSession | null = null;
  private unicodeIndexer: number[] | null = null;
  private styleCache = new Map<string, VoiceStyleData>();
  private audioCache = new Map<string, Blob>();
  private initPromise: Promise<void> | null = null;

  private sampleRate = 44100;
  private baseChunkSize = 512;
  private chunkCompressFactor = 6;
  private latentDim = 24;
  public activeBackend: 'webgpu' | 'wasm' | null = null;

  constructor(modelStore: SupertonicModelStore) {
    this.modelStore = modelStore;
  }

  private async ensureInitialized(): Promise<void> {
    if (this.dpSession && this.textEncSession && this.vectorEstSession && this.vocoderSession && this.unicodeIndexer) {
      return;
    }
    if (this.initPromise) return this.initPromise;

    this.initPromise = (async () => {
      const cfg = JSON.parse(await this.modelStore.readFileText('onnx/tts.json'));
      this.sampleRate = cfg?.ae?.sample_rate ?? 44100;
      this.baseChunkSize = cfg?.ae?.base_chunk_size ?? 512;
      this.chunkCompressFactor = cfg?.ttl?.chunk_compress_factor ?? 6;
      this.latentDim = cfg?.ttl?.latent_dim ?? 24;

      this.unicodeIndexer = JSON.parse(await this.modelStore.readFileText('onnx/unicode_indexer.json'));

      const executionProviders: ort.InferenceSession.ExecutionProviderConfig[] =
        typeof navigator !== 'undefined' && 'gpu' in navigator ? ['webgpu', 'wasm'] : ['wasm'];

      const opts: ort.InferenceSession.SessionOptions = { executionProviders };

      const [dpBytes, teBytes, veBytes, vocBytes] = await Promise.all([
        this.modelStore.readFileBytes('onnx/duration_predictor.onnx'),
        this.modelStore.readFileBytes('onnx/text_encoder.onnx'),
        this.modelStore.readFileBytes('onnx/vector_estimator.onnx'),
        this.modelStore.readFileBytes('onnx/vocoder.onnx'),
      ]);

      try {
        this.dpSession = await ort.InferenceSession.create(dpBytes, opts);
        this.textEncSession = await ort.InferenceSession.create(teBytes, opts);
        this.vectorEstSession = await ort.InferenceSession.create(veBytes, opts);
        this.vocoderSession = await ort.InferenceSession.create(vocBytes, opts);
        this.activeBackend = executionProviders[0] === 'webgpu' ? 'webgpu' : 'wasm';
      } catch {
        // Fallback strictly to WASM if WebGPU session creation fails
        const wasmOpts: ort.InferenceSession.SessionOptions = { executionProviders: ['wasm'] };
        this.dpSession = await ort.InferenceSession.create(dpBytes, wasmOpts);
        this.textEncSession = await ort.InferenceSession.create(teBytes, wasmOpts);
        this.vectorEstSession = await ort.InferenceSession.create(veBytes, wasmOpts);
        this.vocoderSession = await ort.InferenceSession.create(vocBytes, wasmOpts);
        this.activeBackend = 'wasm';
      }
    })().catch((err) => {
      this.initPromise = null;
      throw err;
    });

    return this.initPromise;
  }

  private async loadVoiceStyle(voiceId: string): Promise<VoiceStyleData> {
    const cached = this.styleCache.get(voiceId);
    if (cached) return cached;
    const root = JSON.parse(await this.modelStore.readFileText(`voice_styles/${voiceId}.json`));
    const ttlDims: number[] = root.style_ttl.dims;
    const ttlData = new Float32Array(flattenNestedNumbers(root.style_ttl.data));
    const dpDims: number[] = root.style_dp.dims;
    const dpData = new Float32Array(flattenNestedNumbers(root.style_dp.data));
    const data: VoiceStyleData = { ttlDims, ttlData, dpDims, dpData };
    this.styleCache.set(voiceId, data);
    return data;
  }

  private mapTextToTokenIds(text: string): BigInt64Array {
    const indexer = this.unicodeIndexer!;
    const ids: bigint[] = [];
    for (let i = 0; i < text.length; i++) {
      const code = text.charCodeAt(i);
      const mapped = code >= 0 && code < indexer.length ? indexer[code] : -1;
      if (mapped >= 0) ids.push(BigInt(mapped));
    }
    return BigInt64Array.from(ids);
  }

  private async inferSingleChunk(
    rawText: string,
    lang: 'ko' | 'en',
    style: VoiceStyleData,
    speed: number,
  ): Promise<Float32Array> {
    const processed = preprocessText(rawText, lang);
    const textIds = this.mapTextToTokenIds(processed);
    if (textIds.length === 0) {
      return new Float32Array(Math.max(1, Math.round(0.05 * this.sampleRate)));
    }
    const textLen = textIds.length;
    const textMaskData = new Float32Array(textLen).fill(1.0);

    const textIdsTensor = new ort.Tensor('int64', textIds, [1, textLen]);
    const textMaskTensor = new ort.Tensor('float32', textMaskData, [1, 1, textLen]);
    const styleDpTensor = new ort.Tensor('float32', style.dpData, style.dpDims);
    const styleTtlTensor = new ort.Tensor('float32', style.ttlData, style.ttlDims);

    // 1. Duration predictor
    const dpOut = await this.dpSession!.run({
      text_ids: textIdsTensor,
      style_dp: styleDpTensor,
      text_mask: textMaskTensor,
    });
    const rawDur = (Object.values(dpOut)[0].data as Float32Array)[0] ?? 1.0;
    const durSec = Math.max(0.15, Math.min(30.0, rawDur / speed));

    // 2. Text encoder
    const teOut = await this.textEncSession!.run({
      text_ids: textIdsTensor,
      style_ttl: styleTtlTensor,
      text_mask: textMaskTensor,
    });
    const textEmbTensor = Object.values(teOut)[0];

    // 3. Vector estimator (5-step flow matching)
    const chunkSize = this.baseChunkSize * this.chunkCompressFactor;
    const wavLen = Math.max(1, Math.floor(durSec * this.sampleRate));
    const latentLen = Math.max(1, Math.ceil(wavLen / chunkSize));
    const latentChannels = this.latentDim * this.chunkCompressFactor;

    const rng = createGaussianRng(42);
    let xtData = new Float32Array(latentChannels * latentLen);
    for (let i = 0; i < xtData.length; i++) xtData[i] = rng();

    const latentMaskTensor = new ort.Tensor('float32', new Float32Array(latentLen).fill(1.0), [1, 1, latentLen]);
    const totalStepTensor = new ort.Tensor('float32', Float32Array.from([DEFAULT_FLOW_STEPS]), [1]);

    for (let step = 0; step < DEFAULT_FLOW_STEPS; step++) {
      const xtTensor = new ort.Tensor('float32', xtData, [1, latentChannels, latentLen]);
      const curStepTensor = new ort.Tensor('float32', Float32Array.from([step]), [1]);
      const stepOut = await this.vectorEstSession!.run({
        noisy_latent: xtTensor,
        text_emb: textEmbTensor,
        style_ttl: styleTtlTensor,
        text_mask: textMaskTensor,
        latent_mask: latentMaskTensor,
        current_step: curStepTensor,
        total_step: totalStepTensor,
      });
      const outData = Object.values(stepOut)[0].data as Float32Array;
      xtData = new Float32Array(outData);
    }

    // 4. Vocoder
    const finalLatentTensor = new ort.Tensor('float32', xtData, [1, latentChannels, latentLen]);
    const vocOut = await this.vocoderSession!.run({ latent: finalLatentTensor });
    const rawWav = Object.values(vocOut)[0].data as Float32Array;
    const targetSamples = Math.max(1, Math.min(rawWav.length, wavLen));
    return rawWav.slice(0, targetSamples);
  }

  async synthesize(text: string, voiceId: string, language: SpeechLanguage, rate: number): Promise<Blob> {
    const cleanText = text.trim();
    const langCode: 'ko' | 'en' = language === 'en-US' ? 'en' : 'ko';
    const resolvedVoice = VALID_VOICES.has(voiceId) ? voiceId : 'F1';
    const speed = Math.max(0.85, Math.min(1.15, rate));
    const cacheKey = `${resolvedVoice}|${langCode}|${speed.toFixed(2)}|${cleanText}`;

    const cached = this.audioCache.get(cacheKey);
    if (cached) return cached;

    await this.ensureInitialized();
    const style = await this.loadVoiceStyle(resolvedVoice);
    const maxLen = langCode === 'ko' ? 65 : 240;
    const chunks = chunkText(cleanText, maxLen);

    const sentenceSilence = Math.round(0.22 * this.sampleRate);
    const clauseSilence = Math.round(0.1 * this.sampleRate);
    const parts: Float32Array[] = [];
    let totalLen = 0;

    for (let i = 0; i < chunks.length; i++) {
      const chunkWav = await this.inferSingleChunk(chunks[i], langCode, style, speed);
      applyEdgeFade(chunkWav, this.sampleRate);
      if (i > 0) {
        const prevEnds = /[.!?。]$/.test(chunks[i - 1].trim());
        const gap = prevEnds ? sentenceSilence : clauseSilence;
        parts.push(new Float32Array(gap));
        totalLen += gap;
      }
      parts.push(chunkWav);
      totalLen += chunkWav.length;
    }

    const merged = new Float32Array(totalLen);
    let offset = 0;
    for (const part of parts) {
      merged.set(part, offset);
      offset += part.length;
    }

    const blob = encodeWav16BitMono(merged, this.sampleRate);
    // Keep up to ~80 synthesized sentences in memory cache
    if (this.audioCache.size >= 80) {
      const oldestKey = this.audioCache.keys().next().value;
      if (oldestKey) this.audioCache.delete(oldestKey);
    }
    this.audioCache.set(cacheKey, blob);
    return blob;
  }

  release(): void {
    this.dpSession = null;
    this.textEncSession = null;
    this.vectorEstSession = null;
    this.vocoderSession = null;
    this.styleCache.clear();
    this.audioCache.clear();
    this.initPromise = null;
    this.activeBackend = null;
  }
}

export const supertonicClient = new SupertonicOnnxWebClient(supertonicModelStore);
export const supertonic2Client = new SupertonicOnnxWebClient(supertonic2ModelStore);
