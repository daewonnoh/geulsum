#!/usr/bin/env node
/**
 * Supertonic 3 로컬 ONNX 모델로 10명 성우(F1~F5, M1~M5)의
 * 한국어 / 한영혼용 / 영어 샘플 30개를 생성하고 macOS afconvert로 64kbps AAC(.m4a) 인코딩한다.
 */
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { execFileSync } from 'node:child_process';
import { createRequire } from 'node:module';

const require = createRequire(import.meta.url);
const ort = require('../web/node_modules/onnxruntime-web');

const OUT_DIR = path.resolve('docs/assets/voice-samples');
fs.mkdirSync(OUT_DIR, { recursive: true });

const SAMPLE_KO = '글숨은 긴 논문과 전자책을 자연스러운 목소리로 읽어 주는 앱입니다. 오늘도 눈의 피로를 덜고 편하게 들어 보세요.';
const SAMPLE_MIX = '글숨은 긴 PDF 논문과 전자책을 자연스러운 AI 목소리로 읽어 주는 앱입니다. 오늘도 편하게 들어 보세요.';
// 영어 TTS가 'Geulsum'의 'Ge'를 soft G('줄숨')로 읽는 문제를 막기 위해 합성용 발음 표기 사용
const SAMPLE_EN = 'Guhl-soom reads long academic papers aloud with natural voices, helping you listen comfortably anywhere.';

const VOICES = ['F1', 'F2', 'F3', 'F4', 'F5', 'M1', 'M2', 'M3', 'M4', 'M5'];
const DEFAULT_FLOW_STEPS = 5;

function findSnapshotDir() {
  const base = path.join(os.homedir(), '.cache/huggingface/hub/models--Supertone--supertonic-3/snapshots');
  const entries = fs.readdirSync(base).filter((e) => !e.startsWith('.'));
  if (!entries.length) throw new Error(`Supertonic 3 snapshot not found in ${base}`);
  return path.join(base, entries[0]);
}

function flattenNestedNumbers(arr, out = []) {
  if (Array.isArray(arr)) {
    for (const item of arr) flattenNestedNumbers(item, out);
  } else if (typeof arr === 'number') {
    out.push(arr);
  }
  return out;
}

function createGaussianRng(seed) {
  let a = seed >>> 0;
  const nextUniform = () => {
    a = (a + 0x6d2b79f5) >>> 0;
    let t = Math.imul(a ^ (a >>> 15), 1 | a);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
  let spare = null;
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

function preprocessText(rawText, lang) {
  let text = rawText
    .replace(/[·ㆍ…]/g, ', ')
    .replace(/[「」『』]/g, '"')
    .replace(/[〈〉《》【】]/g, ' ');
  const nfkd = text.normalize('NFKD').replace(/\s{2,}/g, ' ').trim();
  const safe = /[.!?]$/.test(nfkd) ? nfkd : `${nfkd}.`;
  return `<${lang}>${safe}</${lang}>`;
}

function chunkText(text, maxLen) {
  const clean = text.replace(/\s{2,}/g, ' ').trim();
  if (clean.length <= maxLen) return [clean];
  const chunks = [];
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

function applyEdgeFade(samples, sampleRate) {
  const fadeSamples = Math.min(Math.floor(samples.length / 4), Math.round(sampleRate * 0.008));
  for (let i = 0; i < fadeSamples; i++) {
    const g = i / Math.max(1, fadeSamples);
    samples[i] *= g;
    samples[samples.length - 1 - i] *= g;
  }
}

function encodeWav16BitMono(samples, sampleRate) {
  const numBytes = samples.length * 2;
  const buf = Buffer.alloc(44 + numBytes);
  buf.write('RIFF', 0);
  buf.writeUInt32LE(36 + numBytes, 4);
  buf.write('WAVE', 8);
  buf.write('fmt ', 12);
  buf.writeUInt32LE(16, 16);
  buf.writeUInt16LE(1, 20);
  buf.writeUInt16LE(1, 22);
  buf.writeUInt32LE(sampleRate, 24);
  buf.writeUInt32LE(sampleRate * 2, 28);
  buf.writeUInt16LE(2, 32);
  buf.writeUInt16LE(16, 34);
  buf.write('data', 36);
  buf.writeUInt32LE(numBytes, 40);
  let offset = 44;
  for (let i = 0; i < samples.length; i++, offset += 2) {
    const s = Math.max(-1, Math.min(1, samples[i]));
    buf.writeInt16LE(Math.round(s < 0 ? s * 0x8000 : s * 0x7fff), offset);
  }
  return buf;
}

async function main() {
  const modelDir = findSnapshotDir();
  console.log(`Loading Supertonic 3 model from ${modelDir}...`);

  const cfg = JSON.parse(fs.readFileSync(path.join(modelDir, 'onnx/tts.json'), 'utf-8'));
  const sampleRate = cfg?.ae?.sample_rate ?? 44100;
  const baseChunkSize = cfg?.ae?.base_chunk_size ?? 512;
  const chunkCompressFactor = cfg?.ttl?.chunk_compress_factor ?? 6;
  const latentDim = cfg?.ttl?.latent_dim ?? 24;
  const unicodeIndexer = JSON.parse(fs.readFileSync(path.join(modelDir, 'onnx/unicode_indexer.json'), 'utf-8'));

  const wasmOpts = { executionProviders: ['wasm'] };
  const [dpSession, textEncSession, vectorEstSession, vocoderSession] = await Promise.all([
    ort.InferenceSession.create(fs.readFileSync(path.join(modelDir, 'onnx/duration_predictor.onnx')), wasmOpts),
    ort.InferenceSession.create(fs.readFileSync(path.join(modelDir, 'onnx/text_encoder.onnx')), wasmOpts),
    ort.InferenceSession.create(fs.readFileSync(path.join(modelDir, 'onnx/vector_estimator.onnx')), wasmOpts),
    ort.InferenceSession.create(fs.readFileSync(path.join(modelDir, 'onnx/vocoder.onnx')), wasmOpts),
  ]);

  function mapTextToTokenIds(text) {
    const ids = [];
    for (let i = 0; i < text.length; i++) {
      const code = text.charCodeAt(i);
      const mapped = code >= 0 && code < unicodeIndexer.length ? unicodeIndexer[code] : -1;
      if (mapped >= 0) ids.push(BigInt(mapped));
    }
    return BigInt64Array.from(ids);
  }

  async function inferChunk(rawText, lang, style) {
    const processed = preprocessText(rawText, lang);
    const textIds = mapTextToTokenIds(processed);
    const textLen = textIds.length;
    const textMaskData = new Float32Array(textLen).fill(1.0);
    const textIdsTensor = new ort.Tensor('int64', textIds, [1, textLen]);
    const textMaskTensor = new ort.Tensor('float32', textMaskData, [1, 1, textLen]);
    const styleDpTensor = new ort.Tensor('float32', style.dpData, style.dpDims);
    const styleTtlTensor = new ort.Tensor('float32', style.ttlData, style.ttlDims);

    const dpOut = await dpSession.run({ text_ids: textIdsTensor, style_dp: styleDpTensor, text_mask: textMaskTensor });
    const rawDur = Object.values(dpOut)[0].data[0] ?? 1.0;
    const durSec = Math.max(0.15, Math.min(30.0, rawDur));

    const teOut = await textEncSession.run({ text_ids: textIdsTensor, style_ttl: styleTtlTensor, text_mask: textMaskTensor });
    const textEmbTensor = Object.values(teOut)[0];

    const chunkSize = baseChunkSize * chunkCompressFactor;
    const wavLen = Math.max(1, Math.floor(durSec * sampleRate));
    const latentLen = Math.max(1, Math.ceil(wavLen / chunkSize));
    const latentChannels = latentDim * chunkCompressFactor;

    const rng = createGaussianRng(42);
    let xtData = new Float32Array(latentChannels * latentLen);
    for (let i = 0; i < xtData.length; i++) xtData[i] = rng();

    const latentMaskTensor = new ort.Tensor('float32', new Float32Array(latentLen).fill(1.0), [1, 1, latentLen]);
    const totalStepTensor = new ort.Tensor('float32', Float32Array.from([DEFAULT_FLOW_STEPS]), [1]);

    for (let step = 0; step < DEFAULT_FLOW_STEPS; step++) {
      const xtTensor = new ort.Tensor('float32', xtData, [1, latentChannels, latentLen]);
      const curStepTensor = new ort.Tensor('float32', Float32Array.from([step]), [1]);
      const stepOut = await vectorEstSession.run({
        noisy_latent: xtTensor,
        text_emb: textEmbTensor,
        style_ttl: styleTtlTensor,
        text_mask: textMaskTensor,
        latent_mask: latentMaskTensor,
        current_step: curStepTensor,
        total_step: totalStepTensor,
      });
      xtData = new Float32Array(Object.values(stepOut)[0].data);
    }

    const vocOut = await vocoderSession.run({ latent: new ort.Tensor('float32', xtData, [1, latentChannels, latentLen]) });
    const rawWav = Object.values(vocOut)[0].data;
    return rawWav.slice(0, Math.max(1, Math.min(rawWav.length, wavLen)));
  }

  async function synthesizeToM4a(text, lang, style, outM4aPath) {
    const maxLen = lang === 'ko' ? 65 : 240;
    const chunks = chunkText(text, maxLen);
    const sentenceSilence = Math.round(0.22 * sampleRate);
    const clauseSilence = Math.round(0.1 * sampleRate);
    const parts = [];
    let totalLen = 0;
    for (let i = 0; i < chunks.length; i++) {
      const wav = await inferChunk(chunks[i], lang, style);
      applyEdgeFade(wav, sampleRate);
      if (i > 0) {
        const gap = /[.!?。]$/.test(chunks[i - 1].trim()) ? sentenceSilence : clauseSilence;
        parts.push(new Float32Array(gap));
        totalLen += gap;
      }
      parts.push(wav);
      totalLen += wav.length;
    }
    const merged = new Float32Array(totalLen);
    let offset = 0;
    for (const p of parts) {
      merged.set(p, offset);
      offset += p.length;
    }
    const tmpWav = `${outM4aPath}.tmp.wav`;
    fs.writeFileSync(tmpWav, encodeWav16BitMono(merged, sampleRate));
    execFileSync('/usr/bin/afconvert', ['-f', 'm4af', '-d', 'aac', '-b', '64000', tmpWav, outM4aPath]);
    fs.unlinkSync(tmpWav);
    const kb = (fs.statSync(outM4aPath).size / 1024).toFixed(1);
    console.log(`[Supertonic 3] ${path.basename(outM4aPath)} (${kb} KB)`);
  }

  const onlyEn = process.argv.includes('--only-en');
  for (const voiceId of VOICES) {
    const root = JSON.parse(fs.readFileSync(path.join(modelDir, `voice_styles/${voiceId}.json`), 'utf-8'));
    const style = {
      ttlDims: root.style_ttl.dims,
      ttlData: new Float32Array(flattenNestedNumbers(root.style_ttl.data)),
      dpDims: root.style_dp.dims,
      dpData: new Float32Array(flattenNestedNumbers(root.style_dp.data)),
    };
    const vLower = voiceId.toLowerCase();
    if (!onlyEn) {
      await synthesizeToM4a(SAMPLE_KO, 'ko', style, path.join(OUT_DIR, `st3_${vLower}_ko.m4a`));
      await synthesizeToM4a(SAMPLE_MIX, 'ko', style, path.join(OUT_DIR, `st3_${vLower}_mix.m4a`));
    }
    await synthesizeToM4a(SAMPLE_EN, 'en', style, path.join(OUT_DIR, `st3_${vLower}_en.m4a`));
  }
  console.log(onlyEn ? 'Supertonic 3 영어 10개 샘플 재생성 완료!' : 'Supertonic 3 30개 샘플 생성 완료!');
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});
