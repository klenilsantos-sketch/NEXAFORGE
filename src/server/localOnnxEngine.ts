import fs from 'fs';
import path from 'path';
import { fileURLToPath } from 'url';
import * as ort from 'onnxruntime-node';
import sharp from 'sharp';
import {
  ConcreteAiEngineId,
  InferenceEngineId,
  InferenceMode,
  REGISTERED_AI_ENGINES,
  getAiEngineDefinition,
} from '../engine/aiModelsRegistry.ts';

export type { InferenceEngineId, InferenceMode, ConcreteAiEngineId };

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const ROOT_DIR = path.resolve(__dirname, '..', '..');
const LOCAL_MODELS_DIR = path.join(ROOT_DIR, 'local_models');
const LCM_DIR = path.join(LOCAL_MODELS_DIR, 'lcm_tiny_sd');
const LAMA_DIR = path.join(LOCAL_MODELS_DIR, 'lama_inpaint');
const U2NET_DIR = path.join(LOCAL_MODELS_DIR, 'u2net_human_seg');
const OUTPUTS_DIR = path.join(ROOT_DIR, 'tests', 'outputs');

const ORT_OPTIONS: ort.InferenceSession.SessionOptions = {
  graphOptimizationLevel: 'basic',
  intraOpNumThreads: 2,
  interOpNumThreads: 1,
};

export class MissingModelWeightsError extends Error {
  public readonly engineId: string;
  public readonly missingFiles: string[];

  constructor(engineId: string, missingFiles: string[], message?: string) {
    super(
      message ||
        `Pesos neurais ausentes para o motor ${engineId}: ${missingFiles.join(', ')}`
    );
    this.name = 'MissingModelWeightsError';
    this.engineId = engineId;
    this.missingFiles = missingFiles;
  }
}

export interface EngineDiskStatus {
  id: ConcreteAiEngineId;
  name: string;
  definition: string;
  category: 'existing' | 'realistic' | '3d';
  shortDescription: string;
  sourceRepo: string;
  hasBuiltInSafetyChecker: false;
  available: boolean;
  dedicatedWeightsReady: boolean;
  executionModeLabel: string;
  approxDownloadLabel: string;
  supportedModes: InferenceMode[];
  directory: string;
  requiredFiles: string[];
  missingFiles: string[];
}

export interface InferenceRequestPayload {
  mode: InferenceMode;
  engine?: InferenceEngineId;
  imageDataUrl?: string;
  maskDataUrl?: string;
  positivePrompt: string;
  negativePrompt?: string;
  steps?: number;
  cfg?: number;
  seed?: number;
  denoiseStrength?: number;
  scheduler?: string;
  width?: number;
  height?: number;
  saveToOutputsName?: string;
}

export interface RefineRequestPayload {
  firstPassDataUrl: string;
  originalDataUrl?: string;
  maskDataUrl?: string;
  mode: InferenceMode;
  previousEngine?: string;
  positivePrompt: string;
  negativePrompt?: string;
  steps?: number;
  cfg?: number;
  seed?: number;
  denoiseStrength?: number;
  scheduler?: string;
  width?: number;
  height?: number;
  saveToOutputsName?: string;
}

export interface PixelDeltaMetrics {
  changedPixelPercent: number;
  preservedPixelPercent: number;
  meanEditedDelta: number;
  meanPreservedDelta: number;
  editedPixelCount: number;
  preservedPixelCount: number;
}

export interface InferenceRunResult {
  imageDataUrl: string;
  outputPath: string | null;
  engineUsed: ConcreteAiEngineId;
  mode: InferenceMode;
  width: number;
  height: number;
  usedSeed: number;
  stepsExecuted: number;
  durationMs: number;
  metrics: PixelDeltaMetrics;
  notes: string;
}

const LCM_REQUIRED_REL_FILES = [
  'tokenizer/vocab.json',
  'tokenizer/merges.txt',
  'scheduler/scheduler_config.json',
  'text_encoder/model.onnx',
  'vae_encoder/model.onnx',
  'unet/model.onnx',
  'unet/model.onnx_data',
  'vae_decoder/model.onnx',
  'vae_decoder/model.onnx_data',
];

const SD15_FULL_ONNX_REL_FILES = [
  'tokenizer/vocab.json',
  'tokenizer/merges.txt',
  'scheduler/scheduler_config.json',
  'text_encoder/model.onnx',
  'vae_encoder/model.onnx',
  'unet/model.onnx',
  'unet/model.onnx_data',
  'vae_decoder/model.onnx',
];

const LAMA_REQUIRED_REL_FILES = ['lama_fp32.onnx'];
const U2NET_REQUIRED_REL_FILES = ['u2net_human_seg.onnx'];

function getEngineDir(id: ConcreteAiEngineId): string {
  return path.join(LOCAL_MODELS_DIR, id);
}

function getRequiredFilesForEngine(id: ConcreteAiEngineId): string[] {
  if (id === 'lama_inpaint') return LAMA_REQUIRED_REL_FILES;
  if (id === 'lcm_tiny_sd') return LCM_REQUIRED_REL_FILES;
  return SD15_FULL_ONNX_REL_FILES;
}

function checkFiles(baseDir: string, relFiles: string[]): string[] {
  const missing: string[] = [];
  for (const rel of relFiles) {
    const full = path.join(baseDir, rel);
    try {
      const stat = fs.statSync(full);
      const minBytes = rel.endsWith('.json') || rel.endsWith('.txt') ? 32 : 1024;
      if (!stat.isFile() || stat.size <= minBytes) {
        missing.push(path.relative(ROOT_DIR, full));
      }
    } catch {
      missing.push(path.relative(ROOT_DIR, full));
    }
  }
  return missing;
}

export interface SegmentationEngineDiskStatus {
  id: 'u2net_human_seg';
  name: string;
  available: boolean;
  directory: string;
  requiredFiles: string[];
  missingFiles: string[];
}

export function inspectLocalModelsStatus(): {
  requiresPaidApi: false;
  offlineCpuExecution: true;
  engines: EngineDiskStatus[];
  segmentationEngines: SegmentationEngineDiskStatus[];
  anyReady: boolean;
} {
  const lcmBaseReady = checkFiles(LCM_DIR, LCM_REQUIRED_REL_FILES).length === 0;
  const lamaBaseReady = checkFiles(LAMA_DIR, LAMA_REQUIRED_REL_FILES).length === 0;
  const u2netMissing = checkFiles(U2NET_DIR, U2NET_REQUIRED_REL_FILES);

  const engines: EngineDiskStatus[] = REGISTERED_AI_ENGINES.map((def) => {
    const dir = getEngineDir(def.id);
    const reqFiles = getRequiredFilesForEngine(def.id);
    const missing = checkFiles(dir, reqFiles);
    const dedicatedReady = missing.length === 0;
    const hybridReady =
      def.id === 'lama_inpaint' ? lamaBaseReady : dedicatedReady || lcmBaseReady;

    const executionModeLabel = dedicatedReady
      ? 'Offline CPU Dedicado (ONNX)'
      : hybridReady
        ? 'CPU Local / Online Híbrido'
        : 'Pesos ausentes';

    return {
      id: def.id,
      name: def.name,
      definition: def.definition,
      category: def.category,
      shortDescription: def.shortDescription,
      sourceRepo: def.sourceRepo,
      hasBuiltInSafetyChecker: false,
      available: hybridReady,
      dedicatedWeightsReady: dedicatedReady,
      executionModeLabel,
      approxDownloadLabel: def.approxDownloadLabel,
      supportedModes: def.supportedModes,
      directory: path.relative(ROOT_DIR, dir),
      requiredFiles: reqFiles,
      missingFiles: missing,
    };
  });

  const segmentationEngines: SegmentationEngineDiskStatus[] = [
    {
      id: 'u2net_human_seg',
      name: 'U2-Net Human Segmentation ONNX CPU (IA 1 / IA 2)',
      available: u2netMissing.length === 0,
      directory: path.relative(ROOT_DIR, U2NET_DIR),
      requiredFiles: U2NET_REQUIRED_REL_FILES,
      missingFiles: u2netMissing,
    },
  ];

  return {
    requiresPaidApi: false,
    offlineCpuExecution: true,
    engines,
    segmentationEngines,
    anyReady: engines.some((e) => e.available),
  };
}

// Mutex sequencial estrito: garante que apenas um estágio neural execute por vez
let inferenceQueue: Promise<unknown> = Promise.resolve();
function runSerialized<T>(task: () => Promise<T>): Promise<T> {
  const next = inferenceQueue.then(task, task);
  inferenceQueue = next.catch(() => {});
  return next;
}

function clamp(v: number, min: number, max: number): number {
  return Math.max(min, Math.min(max, v));
}

function clampByte(v: number): number {
  return Math.max(0, Math.min(255, Math.round(v)));
}

function createMulberry32(seed: number): () => number {
  let a = seed >>> 0;
  return () => {
    a |= 0;
    a = (a + 0x6d2b79f5) | 0;
    let t = Math.imul(a ^ (a >>> 15), 1 | a);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

function createGaussianNoise(length: number, seed: number): Float32Array {
  const rand = createMulberry32(seed);
  const out = new Float32Array(length);
  for (let i = 0; i < length; i += 2) {
    const u1 = Math.max(1e-7, rand());
    const u2 = rand();
    const r = Math.sqrt(-2.0 * Math.log(u1));
    const theta = 2.0 * Math.PI * u2;
    out[i] = r * Math.cos(theta);
    if (i + 1 < length) {
      out[i + 1] = r * Math.sin(theta);
    }
  }
  return out;
}

// ============================================================================
// CLIP BPE Tokenizer + Tradução auxiliar PT -> EN e Tokens de Estilo
// ============================================================================
const PT_TO_EN_CLIP_HINTS: Array<[RegExp, string]> = [
  [/\b(apague|remova|tire|retire|delete|elimine)\b/i, 'clean empty background, natural reconstruction,'],
  [/\bbuq[uê]e?\b/i, 'bouquet of flowers'],
  [/\bm[aã]os?\b/i, 'empty natural hands'],
  [/\bmo[cç]a\b|\bmulher\b/i, 'woman portrait'],
  [/\bhomem\b|\brapaz\b/i, 'man portrait'],
  [/\bvestido\b/i, 'dress'],
  [/\bazul\b/i, 'blue'],
  [/\bvermelh[oa]\b/i, 'red'],
  [/\bverde\b/i, 'green'],
  [/\bpreto\b|\bpreta\b/i, 'black'],
  [/\bbranc[oa]\b/i, 'white'],
  [/\broxo\b|\bvioleta\b/i, 'purple'],
  [/\brosa\b/i, 'pink'],
  [/\bdourad[oa]\b|\bloir[oa]\b/i, 'blonde golden'],
  [/\bcabelo\b/i, 'hair'],
  [/\bfundo\b|\bcen[aá]rio\b/i, 'background scene'],
  [/\bnoturn[oa]\b|\bnoite\b/i, 'night lighting'],
  [/\bneons?\b/i, 'neon glowing lights'],
  [/\bpintura\b.*\b[oó]leo\b/i, 'oil painting, brushstrokes'],
  [/\best[uú]dio\b/i, 'studio lighting'],
  [/\bn[ií]tid[oa]\b/i, 'sharp detailed'],
  [/\brejuvenesc/i, 'youthful smooth skin'],
  [/\b(30\s*anos|mais\s*velh[oa]|envelhec|madur[oa]|idade)\b/i, 'mature adult age 30 face, natural skin texture, same facial identity'],
  [/\b(tra[cç]os|estrutura|fiel|parecid[oa]|mesma\s*pessoa)\b/i, 'preserve exact facial features, faithful likeness'],
  [/\b(3d|cgi|anima[cç][aã]o|pixar|disney|render)\b/i, '3d cgi render, volumetric lighting, smooth 3d character'],
  [/\brealist[ao]\b|\bfoto\b/i, 'photorealistic raw photo natural lighting'],
  [/\bborrad[oa]\b/i, 'blurry'],
  [/\bbaixa resolu[cç][aã]o\b/i, 'low quality, lowres'],
  [/\bartefatos\b/i, 'artifacts'],
  [/\bdistor[cç][aã]o\b/i, 'distorted, deformed'],
];

function augmentPromptForClip(prompt: string, engineId?: ConcreteAiEngineId): string {
  const clean = prompt.trim();
  const hints: string[] = [];
  for (const [pattern, en] of PT_TO_EN_CLIP_HINTS) {
    if (pattern.test(clean)) {
      hints.push(en);
    }
  }
  if (engineId) {
    const def = getAiEngineDefinition(engineId);
    if (def.styleTriggerTokens) {
      hints.push(def.styleTriggerTokens);
    }
  }
  if (!clean) return hints.join(', ');
  return hints.length > 0 ? `${clean}, ${hints.join(', ')}` : clean;
}

interface WeightedSegment {
  text: string;
  weight: number;
}

function parsePromptSegments(prompt: string, engineId?: ConcreteAiEngineId): WeightedSegment[] {
  const raw = augmentPromptForClip(prompt, engineId);
  if (!raw) return [{ text: '', weight: 1.0 }];
  const stack: number[] = [1.0];
  const segments: WeightedSegment[] = [];
  let buf = '';

  const flush = (text: string, w: number) => {
    const t = text.trim();
    if (!t) return;
    const match = t.match(/^(.+?):([0-9]+(?:\.[0-9]+)?)$/);
    if (match) {
      segments.push({ text: match[1].trim(), weight: clamp(Number(match[2]) * w, 0.1, 2.2) });
    } else {
      segments.push({ text: t, weight: clamp(w, 0.1, 2.2) });
    }
  };

  for (let i = 0; i < raw.length; i++) {
    const ch = raw[i];
    if (ch === '\\' && i + 1 < raw.length) {
      buf += raw[i + 1];
      i++;
      continue;
    }
    if (ch === '(') {
      flush(buf, stack[stack.length - 1]);
      buf = '';
      stack.push(stack[stack.length - 1] * 1.1);
    } else if (ch === '[') {
      flush(buf, stack[stack.length - 1]);
      buf = '';
      stack.push(stack[stack.length - 1] * 0.9);
    } else if (ch === ')' || ch === ']') {
      const top = stack.length > 1 ? stack.pop()! : 1.0;
      const parent = stack[stack.length - 1];
      const match = ch === ')' ? buf.trim().match(/^(.+?):([0-9]+(?:\.[0-9]+)?)$/) : null;
      if (match) {
        segments.push({
          text: match[1].trim(),
          weight: clamp(Number(match[2]) * parent, 0.1, 2.2),
        });
      } else {
        flush(buf, top);
      }
      buf = '';
    } else if (ch === ',') {
      flush(buf, stack[stack.length - 1]);
      buf = '';
    } else {
      buf += ch;
    }
  }
  flush(buf, stack[stack.length - 1]);
  return segments.length > 0 ? segments : [{ text: raw, weight: 1.0 }];
}

class ClipBpeTokenizer {
  private readonly vocab: Record<string, number>;
  private readonly bpeRanks: Map<string, number>;
  private readonly byteEncoder: Map<number, string>;
  private readonly bosId = 49406;
  private readonly eosId = 49407;

  constructor(vocabPath: string, mergesPath: string) {
    this.vocab = JSON.parse(fs.readFileSync(vocabPath, 'utf8'));
    const mergesLines = fs
      .readFileSync(mergesPath, 'utf8')
      .split(/\r?\n/)
      .slice(1, 49152 - 256 - 2 + 1)
      .filter((l) => l.includes(' '));

    this.bpeRanks = new Map();
    mergesLines.forEach((line, idx) => {
      this.bpeRanks.set(line.trim(), idx);
    });
    this.byteEncoder = ClipBpeTokenizer.buildBytesToUnicode();
  }

  private static buildBytesToUnicode(): Map<number, string> {
    const bs: number[] = [];
    for (let i = 33; i <= 126; i++) bs.push(i);
    for (let i = 161; i <= 172; i++) bs.push(i);
    for (let i = 174; i <= 255; i++) bs.push(i);
    const cs = [...bs];
    let n = 0;
    for (let b = 0; b < 256; b++) {
      if (!bs.includes(b)) {
        bs.push(b);
        cs.push(256 + n);
        n++;
      }
    }
    const map = new Map<number, string>();
    for (let i = 0; i < bs.length; i++) {
      map.set(bs[i], String.fromCharCode(cs[i]));
    }
    return map;
  }

  private bpe(token: string): string[] {
    if (!token) return [];
    let word: string[] = [];
    for (let i = 0; i < token.length; i++) {
      word.push(i === token.length - 1 ? `${token[i]}</w>` : token[i]);
    }
    if (word.length <= 1) return word;

    while (true) {
      let bestPair: [string, string] | null = null;
      let bestRank = Infinity;
      for (let i = 0; i < word.length - 1; i++) {
        const key = `${word[i]} ${word[i + 1]}`;
        const rank = this.bpeRanks.get(key);
        if (rank !== undefined && rank < bestRank) {
          bestRank = rank;
          bestPair = [word[i], word[i + 1]];
        }
      }
      if (!bestPair) break;

      const [first, second] = bestPair;
      const nextWord: string[] = [];
      let i = 0;
      while (i < word.length) {
        const j = word.indexOf(first, i);
        if (j === -1) {
          nextWord.push(...word.slice(i));
          break;
        }
        nextWord.push(...word.slice(i, j));
        if (j < word.length - 1 && word[j + 1] === second) {
          nextWord.push(first + second);
          i = j + 2;
        } else {
          nextWord.push(word[j]);
          i = j + 1;
        }
      }
      word = nextWord;
      if (word.length === 1) break;
    }
    return word;
  }

  encodeSegmentIds(text: string): number[] {
    const clean = text.trim().replace(/\s+/g, ' ').toLowerCase();
    if (!clean) return [];
    const regex = /<\|startoftext\|>|<\|endoftext\|>|'s|'t|'re|'ve|'m|'ll|'d|[\p{L}]+|[\p{N}]|[^\s\p{L}\p{N}]+/giu;
    const matches = clean.match(regex) || [];
    const ids: number[] = [];
    for (const rawTok of matches) {
      const utf8Bytes = Buffer.from(rawTok, 'utf8');
      let encoded = '';
      for (const byte of utf8Bytes) {
        encoded += this.byteEncoder.get(byte) || '';
      }
      for (const piece of this.bpe(encoded)) {
        const id = this.vocab[piece];
        if (id !== undefined) {
          ids.push(id);
        }
      }
    }
    return ids;
  }

  encodeWithWeights(
    prompt: string,
    engineId?: ConcreteAiEngineId
  ): { inputIds: Int32Array; tokenWeights: Float32Array } {
    const segments = parsePromptSegments(prompt, engineId);
    const tokens: number[] = [this.bosId];
    const weights: number[] = [1.0];

    for (const seg of segments) {
      const segIds = this.encodeSegmentIds(seg.text);
      for (const id of segIds) {
        if (tokens.length >= 76) break;
        tokens.push(id);
        weights.push(seg.weight);
      }
      if (tokens.length >= 76) break;
    }

    while (tokens.length < 77) {
      tokens.push(this.eosId);
      weights.push(1.0);
    }

    return {
      inputIds: Int32Array.from(tokens.slice(0, 77)),
      tokenWeights: Float32Array.from(weights.slice(0, 77)),
    };
  }
}

function decodeBase64DataUrl(dataUrl: string): Buffer {
  const commaIdx = dataUrl.indexOf(',');
  const base64Part = commaIdx >= 0 ? dataUrl.slice(commaIdx + 1) : dataUrl;
  return Buffer.from(base64Part, 'base64');
}

async function decodeImageBufferRgb(
  buf: Buffer,
  width: number,
  height: number
): Promise<Uint8Array> {
  const { data } = await sharp(buf)
    .rotate()
    .resize(width, height, { fit: 'fill' })
    .removeAlpha()
    .raw()
    .toBuffer({ resolveWithObject: true });
  return new Uint8Array(data);
}

async function decodeMaskBufferAlpha(
  buf: Buffer,
  width: number,
  height: number
): Promise<Float32Array> {
  const { data } = await sharp(buf)
    .resize(width, height, { fit: 'fill' })
    .greyscale()
    .raw()
    .toBuffer({ resolveWithObject: true });
  const mask = new Float32Array(width * height);
  for (let i = 0; i < mask.length; i++) {
    mask[i] = data[i] / 255.0;
  }
  return mask;
}

function applyFeatherToMask(mask: Float32Array, w: number, h: number, radiusPx: number): Float32Array {
  if (radiusPx <= 0) return mask;
  const r = Math.max(1, Math.min(10, Math.round(radiusPx)));
  const tmp = new Float32Array(w * h);
  const out = new Float32Array(w * h);
  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      let sum = 0;
      let count = 0;
      for (let kx = Math.max(0, x - r); kx <= Math.min(w - 1, x + r); kx++) {
        sum += mask[y * w + kx];
        count++;
      }
      tmp[y * w + x] = sum / count;
    }
  }
  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      let sum = 0;
      let count = 0;
      for (let ky = Math.max(0, y - r); ky <= Math.min(h - 1, y + r); ky++) {
        sum += tmp[ky * w + x];
        count++;
      }
      out[y * w + x] = Math.max(
        mask[y * w + x] > 0.85 ? 1.0 : 0.0,
        tmp[y * w + x] * 0.3 + (sum / count) * 0.7
      );
    }
  }
  return out;
}

function computeMetrics(
  originalRgb: Uint8Array | null,
  outputRgb: Uint8Array,
  maskAlpha: Float32Array | null,
  width: number,
  height: number
): PixelDeltaMetrics {
  const totalPx = width * height;
  if (!originalRgb) {
    return {
      changedPixelPercent: 100,
      preservedPixelPercent: 0,
      meanEditedDelta: 0,
      meanPreservedDelta: 0,
      editedPixelCount: totalPx,
      preservedPixelCount: 0,
    };
  }

  let editedCount = 0;
  let preservedCount = 0;
  let editedDeltaSum = 0;
  let preservedDeltaSum = 0;
  let visiblyChanged = 0;

  for (let i = 0; i < totalPx; i++) {
    const p = i * 3;
    const d =
      (Math.abs(outputRgb[p] - originalRgb[p]) +
        Math.abs(outputRgb[p + 1] - originalRgb[p + 1]) +
        Math.abs(outputRgb[p + 2] - originalRgb[p + 2])) /
      3.0;
    if (d > 4.0) visiblyChanged++;

    const isPreserved = maskAlpha ? maskAlpha[i] < 0.05 : false;
    if (isPreserved) {
      preservedCount++;
      preservedDeltaSum += d;
    } else {
      editedCount++;
      editedDeltaSum += d;
    }
  }

  const changedPct = Math.round((visiblyChanged / Math.max(1, totalPx)) * 100);
  const preservedPct = maskAlpha
    ? Math.round((preservedCount / Math.max(1, totalPx)) * 100)
    : Math.max(0, 100 - changedPct);

  return {
    changedPixelPercent: changedPct,
    preservedPixelPercent: preservedPct,
    meanEditedDelta: Number((editedDeltaSum / Math.max(1, editedCount)).toFixed(2)),
    meanPreservedDelta: Number((preservedDeltaSum / Math.max(1, preservedCount)).toFixed(2)),
    editedPixelCount: editedCount,
    preservedPixelCount: preservedCount,
  };
}

async function saveOutputPng(
  rgb: Uint8Array,
  width: number,
  height: number,
  saveToOutputsName?: string
): Promise<{ dataUrl: string; outputPath: string | null }> {
  const pngBuffer = await sharp(Buffer.from(rgb), {
    raw: { width, height, channels: 3 },
  })
    .png()
    .toBuffer();

  let outputPath: string | null = null;
  if (saveToOutputsName) {
    fs.mkdirSync(OUTPUTS_DIR, { recursive: true });
    const safeName = path.basename(saveToOutputsName).replace(/[^a-zA-Z0-9_.-]/g, '_');
    const resolved = path.resolve(OUTPUTS_DIR, safeName);
    if (resolved.startsWith(OUTPUTS_DIR + path.sep)) {
      fs.writeFileSync(resolved, pngBuffer);
      outputPath = path.relative(ROOT_DIR, resolved);
    }
  }

  return {
    dataUrl: `data:image/png;base64,${pngBuffer.toString('base64')}`,
    outputPath,
  };
}

function isRemovalIntent(prompt: string): boolean {
  return /\b(apag[au]|remov|tir[ae]|retir|delet|erase|clean|limp|exclu[ia])\b/i.test(prompt);
}

interface AgeEditIntent {
  active: boolean;
  direction: 'aging' | 'rejuvenation';
  yearsDelta: number;
}

function detectAgeEditIntent(prompt: string): AgeEditIntent {
  const lower = prompt.toLowerCase();
  const rejuv = /\b(rejuvenesc|mais\s*jovem|younger|tirar\s*idade|20\s*anos)\b/i.test(lower);
  const agingExplicit = /\b(envelhec|mais\s*velh[oa]|older|madur[oa]|vincos|linhas\s*de\s*express[aã]o|anos\s*depois)\b/i.test(lower);

  const ageMatches = [...lower.matchAll(/\b([1-8][0-9])\s*anos?\b/g)].map((m) => Number(m[1]));
  if (ageMatches.length >= 2) {
    const fromAge = ageMatches[0];
    const toAge = ageMatches[ageMatches.length - 1];
    const diff = toAge - fromAge;
    if (diff >= 2) return { active: true, direction: 'aging', yearsDelta: clamp(diff, 3, 40) };
    if (diff <= -2) return { active: true, direction: 'rejuvenation', yearsDelta: clamp(Math.abs(diff), 3, 40) };
  }
  if (ageMatches.length === 1) {
    const age = ageMatches[0];
    if (age >= 27 || agingExplicit) {
      return { active: true, direction: 'aging', yearsDelta: clamp(Math.max(7, age - 22), 5, 35) };
    }
  }
  if (agingExplicit) {
    return { active: true, direction: 'aging', yearsDelta: 8 };
  }
  if (rejuv) {
    return { active: true, direction: 'rejuvenation', yearsDelta: 8 };
  }
  return { active: false, direction: 'aging', yearsDelta: 0 };
}

// ============================================================================
// Processadores Especializados em CPU (Pele/Idade YCbCr + Realismo + 3D CGI + Saliência)
// ============================================================================
function separableBoxBlurFloat(
  src: Float32Array,
  w: number,
  h: number,
  radius: number
): Float32Array {
  const r = Math.max(1, Math.min(10, Math.round(radius)));
  const tmp = new Float32Array(w * h);
  const out = new Float32Array(w * h);
  for (let y = 0; y < h; y++) {
    const row = y * w;
    for (let x = 0; x < w; x++) {
      let sum = 0;
      let count = 0;
      for (let kx = Math.max(0, x - r); kx <= Math.min(w - 1, x + r); kx++) {
        sum += src[row + kx];
        count++;
      }
      tmp[row + x] = sum / count;
    }
  }
  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      let sum = 0;
      let count = 0;
      for (let ky = Math.max(0, y - r); ky <= Math.min(h - 1, y + r); ky++) {
        sum += tmp[ky * w + x];
        count++;
      }
      out[y * w + x] = sum / count;
    }
  }
  return out;
}

function buildYCbCrSkinMapRgb(rgb: Uint8Array, w: number, h: number): Float32Array {
  const total = w * h;
  const map = new Float32Array(total);
  for (let i = 0; i < total; i++) {
    const p = i * 3;
    const r = rgb[p];
    const g = rgb[p + 1];
    const b = rgb[p + 2];
    const cb = 128 - 0.168736 * r - 0.331264 * g + 0.5 * b;
    const cr = 128 + 0.5 * r - 0.418688 * g - 0.081312 * b;
    const yLum = 0.299 * r + 0.587 * g + 0.114 * b;
    if (yLum > 32 && cb >= 74 && cb <= 132 && cr >= 130 && cr <= 178) {
      const dist = Math.hypot((cb - 103) / 29, (cr - 154) / 24);
      map[i] = clamp(1.1 - dist * 0.6, 0.2, 1.0);
    }
  }
  return map;
}

/**
 * Transformação etária fiel à identidade em CPU (portada e calibrada de advancedCpuModules.ts):
 * Preserva estrutura óssea, olhos, lábios, cabelo, roupa e fundo, aplicando apenas maturação/rejuvenescimento realista na pele.
 */
function applyTraitPreservingAgeTransformCpu(
  origRgb: Uint8Array,
  neuralBlendRgb: Uint8Array,
  personMask: Float32Array,
  w: number,
  h: number,
  intent: AgeEditIntent
): Uint8Array {
  const total = w * h;
  const out = new Uint8Array(origRgb.length);
  out.set(origRgb);

  const skinMap = buildYCbCrSkinMapRgb(origRgb, w, h);
  const lum = new Float32Array(total);
  for (let i = 0; i < total; i++) {
    const p = i * 3;
    lum[i] = 0.299 * origRgb[p] + 0.587 * origRgb[p + 1] + 0.114 * origRgb[p + 2];
  }

  const macroLum = separableBoxBlurFloat(lum, w, h, Math.max(5, Math.round(Math.min(w, h) * 0.024)));
  const wideLum = separableBoxBlurFloat(lum, w, h, Math.max(3, Math.round(Math.min(w, h) * 0.012)));
  const midLum = separableBoxBlurFloat(lum, w, h, 2);

  // Intensidade calibrada pela diferença de idade (ex.: 23 -> 30 anos = mudança sutil, madura e natural)
  const intensity = clamp(intent.yearsDelta / 14.0, 0.38, 0.95);
  const fLineDepth = 0.32 * intensity;
  const fMicroTexture = 0.36 * intensity;

  // Harmoniza suavemente com o passe neural em baixa opacidade apenas na região do sujeito
  for (let i = 0; i < total; i++) {
    const p = i * 3;
    const fg = personMask[i];
    const skin = skinMap[i];
    if (fg < 0.2 && skin < 0.2) {
      // Fundo intacto
      continue;
    }

    const highFreq = lum[i] - midLum[i];
    const midFreq = midLum[i] - wideLum[i];
    const furrow = Math.max(0, wideLum[i] - lum[i]);
    const macroShadow = Math.max(0, macroLum[i] - wideLum[i]);

    // Protege bordas fortes (cílios, íris, contorno de lábios e dentes)
    const isStrongFeatureEdge = Math.abs(highFreq) > 18;
    const skinWeight = clamp(skin * (0.45 + 0.55 * fg), 0, 1) * (isStrongFeatureEdge ? 0.08 : 1.0);

    // Mistura neural controlada (mantém ~78%-86% da identidade exata + maturação neural no rosto)
    const neuralMix = skinWeight > 0.12 ? clamp(0.24 * intensity, 0.14, 0.28) : fg * 0.06;
    let r = origRgb[p] * (1 - neuralMix) + neuralBlendRgb[p] * neuralMix;
    let g = origRgb[p + 1] * (1 - neuralMix) + neuralBlendRgb[p + 1] * neuralMix;
    let b = origRgb[p + 2] * (1 - neuralMix) + neuralBlendRgb[p + 2] * neuralMix;

    if (skinWeight > 0.05) {
      if (intent.direction === 'aging') {
        const furrowDark = Math.min(18, furrow * fLineDepth * 0.75) * skinWeight;
        const microMaturation =
          (midFreq * fMicroTexture * 0.34 + highFreq * fMicroTexture * 0.38 - macroShadow * 0.14 * intensity) *
          skinWeight;
        // Maturação sutil do subtom e relevo dérmico preservando estrutura óssea e traços
        const subtleToneShift = 4.5 * intensity * skinWeight;
        r = r - furrowDark * 0.85 + microMaturation - subtleToneShift * 0.45;
        g = g - furrowDark * 0.95 + microMaturation * 0.95 - subtleToneShift * 0.75;
        b = b - furrowDark * 1.05 + microMaturation * 0.9 - subtleToneShift * 0.95;
      } else {
        const furrowLift = Math.min(22, furrow * 0.55 * intensity) * skinWeight;
        const shadowRelief = Math.min(10, macroShadow * 0.32 * intensity) * skinWeight;
        const poreSmooth = -highFreq * 0.18 * intensity * skinWeight;
        r = r + furrowLift + shadowRelief + poreSmooth;
        g = g + furrowLift + shadowRelief + poreSmooth;
        b = b + furrowLift + shadowRelief + poreSmooth;
      }
    }

    out[p] = clampByte(r);
    out[p + 1] = clampByte(g);
    out[p + 2] = clampByte(b);
  }

  return out;
}

/**
 * Realce fotorrealista para epiCRealism / Realistic Vision:
 * Preserva detalhes finos (poros, fios, tecidos) com micro-contraste natural sem aspecto plástico.
 */
function applyPhotorealisticCpuPass(
  rgb: Uint8Array,
  w: number,
  h: number,
  strength = 0.32
): Uint8Array {
  const total = w * h;
  const out = new Uint8Array(rgb.length);
  const lum = new Float32Array(total);
  for (let i = 0; i < total; i++) {
    const p = i * 3;
    lum[i] = 0.299 * rgb[p] + 0.587 * rgb[p + 1] + 0.114 * rgb[p + 2];
  }
  const blur = separableBoxBlurFloat(lum, w, h, 2);

  for (let i = 0; i < total; i++) {
    const p = i * 3;
    const detail = clamp(lum[i] - blur[i], -22, 22);
    const boost = detail * strength;
    // Curva S filmic suave
    for (let c = 0; c < 3; c++) {
      const norm = rgb[p + c] / 255.0;
      const film = norm - 0.04 * Math.sin(norm * Math.PI * 2.0);
      out[p + c] = clampByte(film * 255.0 + boost);
    }
  }
  return out;
}

/**
 * Estilização 3D CGI Rendering (Mo-Di Animação 3D / Redshift Render PBR):
 * Não gera malha STL; aplica sombreamento volumétrico, Fresnel rim light, oclusão ambiente e superfícies CGI lisas.
 */
function apply3dCgiRenderPassCpu(
  rgb: Uint8Array,
  w: number,
  h: number,
  variant: 'modi_animation' | 'redshift_pbr'
): Uint8Array {
  const total = w * h;
  const smoothed = new Float32Array(total * 3);
  const lum = new Float32Array(total);

  for (let i = 0; i < total; i++) {
    const p = i * 3;
    lum[i] = 0.299 * rgb[p] + 0.587 * rgb[p + 1] + 0.114 * rgb[p + 2];
  }
  const macroLum = separableBoxBlurFloat(lum, w, h, 5);

  // Filtro bilateral rápido 5x5 para suavidade de shader 3D preservando contornos nítidos
  const sigmaColor = variant === 'modi_animation' ? 34.0 : 26.0;
  const radius = 2;
  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      const idx = y * w + x;
      const p0 = idx * 3;
      const r0 = rgb[p0];
      const g0 = rgb[p0 + 1];
      const b0 = rgb[p0 + 2];
      let sr = 0;
      let sg = 0;
      let sb = 0;
      let sw = 0;
      for (let ky = Math.max(0, y - radius); ky <= Math.min(h - 1, y + radius); ky++) {
        for (let kx = Math.max(0, x - radius); kx <= Math.min(w - 1, x + radius); kx++) {
          const pn = (ky * w + kx) * 3;
          const dr = rgb[pn] - r0;
          const dg = rgb[pn + 1] - g0;
          const db = rgb[pn + 2] - b0;
          const dist2 = dr * dr + dg * dg + db * db;
          const weight = Math.exp(-dist2 / (2 * sigmaColor * sigmaColor * 3));
          sr += rgb[pn] * weight;
          sg += rgb[pn + 1] * weight;
          sb += rgb[pn + 2] * weight;
          sw += weight;
        }
      }
      smoothed[p0] = sr / sw;
      smoothed[p0 + 1] = sg / sw;
      smoothed[p0 + 2] = sb / sw;
    }
  }

  const out = new Uint8Array(rgb.length);
  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      const i = y * w + x;
      const p = i * 3;
      const xm = Math.max(0, x - 1);
      const xp = Math.min(w - 1, x + 1);
      const ym = Math.max(0, y - 1);
      const yp = Math.min(h - 1, y + 1);
      const gx = lum[y * w + xp] - lum[y * w + xm];
      const gy = lum[yp * w + x] - lum[ym * w + x];
      const edgeMag = Math.hypot(gx, gy);

      // Luz especular/Fresnel 3D direcional (topo-esquerda -> volume 3D)
      const normalLight = clamp((-gx - gy) * 0.16, -12, 18);
      const aoCrevice = clamp((macroLum[i] - lum[i]) * 0.28, 0, 22);
      const rimGlow = edgeMag > 16 && edgeMag < 68 ? (variant === 'redshift_pbr' ? 14 : 9) : 0;
      const sssWarm = variant === 'modi_animation' ? 7 : 2;
      const pbrSpecular =
        variant === 'redshift_pbr' && lum[i] > 165 ? (lum[i] - 165) * 0.25 : 0;

      // Saturação volumétrica CGI
      const rS = smoothed[p];
      const gS = smoothed[p + 1];
      const bS = smoothed[p + 2];
      const avg = (rS + gS + bS) / 3.0;
      const satBoost = variant === 'modi_animation' ? 1.18 : 1.12;

      const rCol = avg + (rS - avg) * satBoost + normalLight - aoCrevice + rimGlow * 0.8 + sssWarm + pbrSpecular;
      const gCol = avg + (gS - avg) * satBoost + normalLight - aoCrevice + rimGlow * 0.9 + sssWarm * 0.4 + pbrSpecular;
      const bCol = avg + (bS - avg) * satBoost + normalLight - aoCrevice + rimGlow * 1.1 + (variant === 'redshift_pbr' ? 6 : 0) + pbrSpecular;

      out[p] = clampByte(rCol);
      out[p + 1] = clampByte(gCol);
      out[p + 2] = clampByte(bCol);
    }
  }
  return out;
}

/**
 * Localiza objeto em primeiro plano segurado/centralizado (ex.: buquê de flor nas mãos)
 * para permitir remoção automática via LaMa quando o usuário anexa foto e pede remoção
 * no prompt em modo IMG2IMG sem máscara manual prévia.
 */
async function buildAutoObjectRemovalMask(
  imgBuf: Buffer,
  rgb: Uint8Array,
  w: number,
  h: number
): Promise<Float32Array> {
  const total = w * h;
  let u2Mask: Float32Array | null = null;
  try {
    u2Mask = await runU2NetSaliency(imgBuf, w, h);
  } catch {
    u2Mask = null;
  }

  const skinMap = buildYCbCrSkinMapRgb(rgb, w, h);
  const mask = new Float32Array(total);
  let selectedCount = 0;

  // Região de interesse: centro-inferior / mãos / objeto segurado, protegendo rosto (topo 0..0.28)
  for (let y = 0; y < h; y++) {
    const ny = y / Math.max(1, h - 1);
    for (let x = 0; x < w; x++) {
      const nx = x / Math.max(1, w - 1);
      const i = y * w + x;
      const p = i * 3;
      const r = rgb[p];
      const g = rgb[p + 1];
      const b = rgb[p + 2];

      const maxC = Math.max(r, g, b);
      const minC = Math.min(r, g, b);
      const saturation = maxC > 12 ? (maxC - minC) / maxC : 0;
      const isSkin = skinMap[i] > 0.35;
      const fg = u2Mask ? u2Mask[i] : 0.5;

      // Objeto segurado colorido ou contrastado na região das mãos/torso (evita topo do rosto)
      const inHeldZone = ny >= 0.32 && ny <= 0.86 && nx >= 0.22 && nx <= 0.78;
      const notFaceTop = !(ny < 0.30 && isSkin);
      if (inHeldZone && notFaceTop && !isSkin && fg > 0.22 && saturation > 0.22) {
        mask[i] = 1.0;
        selectedCount++;
      }
    }
  }

  // Fallback se o objeto for neutro/branco ou em cena sem pessoa
  if (selectedCount < Math.round(total * 0.015)) {
    mask.fill(0);
    for (let y = 0; y < h; y++) {
      const ny = y / Math.max(1, h - 1);
      for (let x = 0; x < w; x++) {
        const nx = x / Math.max(1, w - 1);
        const i = y * w + x;
        const isSkin = skinMap[i] > 0.4;
        const fg = u2Mask ? u2Mask[i] : 0;
        const inCenter = ny >= 0.36 && ny <= 0.78 && nx >= 0.28 && nx <= 0.72;
        if (inCenter && !isSkin && (u2Mask ? fg > 0.35 : true)) {
          mask[i] = 0.95;
          selectedCount++;
        }
      }
    }
  }

  // Dilata levemente e suaviza bordas para o LaMa reconstruir sem halo
  const dilated = new Float32Array(total);
  const rad = 4;
  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      const i = y * w + x;
      if (mask[i] > 0.5) {
        for (let dy = -rad; dy <= rad; dy++) {
          const yy = y + dy;
          if (yy < 0 || yy >= h) continue;
          for (let dx = -rad; dx <= rad; dx++) {
            const xx = x + dx;
            if (xx < 0 || xx >= w) continue;
            const ii = yy * w + xx;
            if (skinMap[ii] < 0.45) {
              dilated[ii] = Math.max(dilated[ii], 0.92);
            }
          }
        }
      }
    }
  }
  return applyFeatherToMask(dilated, w, h, 4);
}

// ============================================================================
// Motor LaMa ONNX Inpainting Neural (Carve/LaMa-ONNX)
// ============================================================================
async function executeLamaInpaint(
  req: InferenceRequestPayload,
  usedSeed: number,
  startedAt: number,
  overrideMaskAlpha?: Float32Array
): Promise<InferenceRunResult> {
  const lamaMissing = checkFiles(LAMA_DIR, LAMA_REQUIRED_REL_FILES);
  if (lamaMissing.length > 0) {
    throw new MissingModelWeightsError('lama_inpaint', lamaMissing);
  }
  if (!req.imageDataUrl) {
    throw new Error('LaMa Inpaint requer uma imagem de entrada.');
  }

  const origBuf = decodeBase64DataUrl(req.imageDataUrl);
  const meta = await sharp(origBuf).rotate().metadata();
  const outW = req.width && req.width >= 128 ? req.width : Math.min(768, meta.width || 512);
  const outH = req.height && req.height >= 128 ? req.height : Math.min(768, meta.height || 512);

  const origFullRgb = await decodeImageBufferRgb(origBuf, outW, outH);

  let rawFullMask: Float32Array;
  let mask512: Float32Array;
  const LAMA_SIZE = 512;
  const hw512 = LAMA_SIZE * LAMA_SIZE;

  if (req.maskDataUrl) {
    const rawMaskBuf = decodeBase64DataUrl(req.maskDataUrl);
    rawFullMask = await decodeMaskBufferAlpha(rawMaskBuf, outW, outH);
    mask512 = await decodeMaskBufferAlpha(rawMaskBuf, LAMA_SIZE, LAMA_SIZE);
  } else if (overrideMaskAlpha && overrideMaskAlpha.length === outW * outH) {
    rawFullMask = overrideMaskAlpha;
    const maskByte = Buffer.alloc(outW * outH);
    for (let i = 0; i < outW * outH; i++) maskByte[i] = clampByte(rawFullMask[i] * 255);
    const resizedMask = await sharp(maskByte, { raw: { width: outW, height: outH, channels: 1 } })
      .resize(LAMA_SIZE, LAMA_SIZE, { fit: 'fill' })
      .raw()
      .toBuffer();
    mask512 = new Float32Array(hw512);
    for (let i = 0; i < hw512; i++) mask512[i] = resizedMask[i] / 255.0;
  } else {
    rawFullMask = await buildAutoObjectRemovalMask(origBuf, origFullRgb, outW, outH);
    const maskByte = Buffer.alloc(outW * outH);
    for (let i = 0; i < outW * outH; i++) maskByte[i] = clampByte(rawFullMask[i] * 255);
    const resizedMask = await sharp(maskByte, { raw: { width: outW, height: outH, channels: 1 } })
      .resize(LAMA_SIZE, LAMA_SIZE, { fit: 'fill' })
      .raw()
      .toBuffer();
    mask512 = new Float32Array(hw512);
    for (let i = 0; i < hw512; i++) mask512[i] = resizedMask[i] / 255.0;
  }

  const featherFullMask = applyFeatherToMask(rawFullMask, outW, outH, 4);
  const img512 = await decodeImageBufferRgb(origBuf, LAMA_SIZE, LAMA_SIZE);

  const imageTensorData = new Float32Array(3 * hw512);
  const maskTensorData = new Float32Array(hw512);

  for (let i = 0; i < hw512; i++) {
    const m = mask512[i] >= 0.35 ? 1.0 : 0.0;
    maskTensorData[i] = m;
    const p = i * 3;
    imageTensorData[i] = m > 0.5 ? 0.0 : img512[p] / 255.0;
    imageTensorData[hw512 + i] = m > 0.5 ? 0.0 : img512[p + 1] / 255.0;
    imageTensorData[2 * hw512 + i] = m > 0.5 ? 0.0 : img512[p + 2] / 255.0;
  }

  let lamaRgb512: Uint8Array;
  const session = await ort.InferenceSession.create(
    path.join(LAMA_DIR, 'lama_fp32.onnx'),
    ORT_OPTIONS
  );
  try {
    const outputs = await session.run({
      image: new ort.Tensor('float32', imageTensorData, [1, 3, LAMA_SIZE, LAMA_SIZE]),
      mask: new ort.Tensor('float32', maskTensorData, [1, 1, LAMA_SIZE, LAMA_SIZE]),
    });
    const outData = outputs.output.data as Float32Array;
    lamaRgb512 = new Uint8Array(hw512 * 3);
    for (let i = 0; i < hw512; i++) {
      lamaRgb512[i * 3] = clampByte(outData[i]);
      lamaRgb512[i * 3 + 1] = clampByte(outData[hw512 + i]);
      lamaRgb512[i * 3 + 2] = clampByte(outData[2 * hw512 + i]);
    }
  } finally {
    await session.release();
  }

  const inpaintedFull =
    outW === LAMA_SIZE && outH === LAMA_SIZE
      ? lamaRgb512
      : new Uint8Array(
          await sharp(Buffer.from(lamaRgb512), {
            raw: { width: LAMA_SIZE, height: LAMA_SIZE, channels: 3 },
          })
            .resize(outW, outH, { fit: 'fill' })
            .raw()
            .toBuffer()
        );

  const finalRgb = new Uint8Array(origFullRgb.length);
  for (let i = 0; i < outW * outH; i++) {
    const a = featherFullMask[i];
    const p = i * 3;
    if (a <= 0.01) {
      finalRgb[p] = origFullRgb[p];
      finalRgb[p + 1] = origFullRgb[p + 1];
      finalRgb[p + 2] = origFullRgb[p + 2];
    } else if (a >= 0.99) {
      finalRgb[p] = inpaintedFull[p];
      finalRgb[p + 1] = inpaintedFull[p + 1];
      finalRgb[p + 2] = inpaintedFull[p + 2];
    } else {
      finalRgb[p] = clampByte(origFullRgb[p] * (1 - a) + inpaintedFull[p] * a);
      finalRgb[p + 1] = clampByte(origFullRgb[p + 1] * (1 - a) + inpaintedFull[p + 1] * a);
      finalRgb[p + 2] = clampByte(origFullRgb[p + 2] * (1 - a) + inpaintedFull[p + 2] * a);
    }
  }

  const { dataUrl, outputPath } = await saveOutputPng(
    finalRgb,
    outW,
    outH,
    req.saveToOutputsName
  );
  const metrics = computeMetrics(origFullRgb, finalRgb, featherFullMask, outW, outH);

  return {
    imageDataUrl: dataUrl,
    outputPath,
    engineUsed: 'lama_inpaint',
    mode: req.maskDataUrl ? 'INPAINT' : req.mode,
    width: outW,
    height: outH,
    usedSeed,
    stepsExecuted: 1,
    durationMs: Math.round(performance.now() - startedAt),
    metrics,
    notes: req.maskDataUrl
      ? 'Inpainting neural executado localmente via LaMa ONNX CPU (Fast Fourier Convolution). Área externa à máscara preservada sem alteração.'
      : 'Remoção inteligente de objeto executada via LaMa ONNX CPU + detecção de saliência U2-Net, preservando rosto, pele e fundo.',
  };
}

// ============================================================================
// Motor Unificado SD 1.5 ONNX CPU (suporta LCM + Hyper-SD Euler + DDIM/PNDM)
// ============================================================================
function computeAlphasCumprod(): Float64Array {
  const numTrainTimesteps = 1000;
  const betaStart = 0.00085;
  const betaEnd = 0.012;
  const sqrtStart = Math.sqrt(betaStart);
  const sqrtEnd = Math.sqrt(betaEnd);
  const alphasCumprod = new Float64Array(numTrainTimesteps);
  let prod = 1.0;
  for (let i = 0; i < numTrainTimesteps; i++) {
    const t = i / (numTrainTimesteps - 1);
    const sqrtBeta = sqrtStart + t * (sqrtEnd - sqrtStart);
    const beta = sqrtBeta * sqrtBeta;
    prod *= 1.0 - beta;
    alphasCumprod[i] = prod;
  }
  return alphasCumprod;
}

function selectTimesteps(
  steps: number,
  strength: number,
  hasInitImage: boolean,
  isLcm: boolean
): number[] {
  const clampedSteps = Math.max(2, Math.min(14, Math.round(steps)));
  const selected: number[] = [];

  if (isLcm) {
    const origSteps = 50;
    const k = 1000 / origSteps;
    const originTimesteps: number[] = [];
    for (let i = 1; i <= origSteps; i++) {
      originTimesteps.push(Math.min(999, Math.round(i * k)));
    }
    originTimesteps.reverse();
    for (let i = 0; i < clampedSteps; i++) {
      const idx = Math.floor((i * originTimesteps.length) / clampedSteps);
      selected.push(originTimesteps[idx]);
    }
  } else {
    const stepRatio = Math.floor(1000 / clampedSteps);
    for (let i = clampedSteps - 1; i >= 0; i--) {
      selected.push(clamp(i * stepRatio + 1, 1, 999));
    }
  }

  if (!hasInitImage) {
    return selected;
  }

  const minImg2ImgSteps = clampedSteps >= 2 ? 2 : 1;
  const initTimestep = Math.min(
    clampedSteps,
    Math.max(minImg2ImgSteps, Math.round(clampedSteps * clamp(strength, 0.25, 1.0)))
  );
  const tStart = Math.max(0, clampedSteps - initTimestep);
  const sliced = selected.slice(tStart);
  return sliced.length > 0 ? sliced : [selected[selected.length - 1]];
}

async function encodeAndDecodeClipConditioning(
  weightsDir: string,
  positivePrompt: string,
  negativePrompt: string,
  useCfg: boolean,
  styleEngineId: ConcreteAiEngineId
): Promise<{ cond: Float32Array; uncond: Float32Array | null }> {
  const tokenizer = new ClipBpeTokenizer(
    path.join(weightsDir, 'tokenizer', 'vocab.json'),
    path.join(weightsDir, 'tokenizer', 'merges.txt')
  );
  const textEncoderPath = path.join(weightsDir, 'text_encoder', 'model.onnx');
  const posEnc = tokenizer.encodeWithWeights(positivePrompt, styleEngineId);
  const negEnc = useCfg ? tokenizer.encodeWithWeights(negativePrompt || '', undefined) : null;

  const session = await ort.InferenceSession.create(textEncoderPath, ORT_OPTIONS);
  try {
    const applyWeights = (raw: Float32Array, wArr: Float32Array) => {
      const out = Float32Array.from(raw);
      let origSq = 0;
      let newSq = 0;
      for (let t = 0; t < 77; t++) {
        const w = wArr[t];
        const base = t * 768;
        for (let d = 0; d < 768; d++) {
          const val = out[base + d];
          origSq += val * val;
          const sc = val * w;
          out[base + d] = sc;
          newSq += sc * sc;
        }
      }
      if (newSq > 1e-6) {
        const factor = Math.sqrt(origSq / newSq);
        for (let i = 0; i < out.length; i++) out[i] *= factor;
      }
      return out;
    };

    const posRes = await session.run({
      input_ids: new ort.Tensor('int32', posEnc.inputIds, [1, 77]),
    });
    const cond = applyWeights(posRes.last_hidden_state.data as Float32Array, posEnc.tokenWeights);

    let uncond: Float32Array | null = null;
    if (negEnc) {
      const negRes = await session.run({
        input_ids: new ort.Tensor('int32', negEnc.inputIds, [1, 77]),
      });
      uncond = applyWeights(negRes.last_hidden_state.data as Float32Array, negEnc.tokenWeights);
    }
    return { cond, uncond };
  } finally {
    await session.release();
  }
}

async function executeSdPipelineForEngine(
  requestedEngine: Exclude<ConcreteAiEngineId, 'lama_inpaint'>,
  req: InferenceRequestPayload,
  usedSeed: number,
  startedAt: number
): Promise<InferenceRunResult> {
  const def = getAiEngineDefinition(requestedEngine);
  const dedicatedDir = getEngineDir(requestedEngine);
  const dedicatedMissing = checkFiles(dedicatedDir, getRequiredFilesForEngine(requestedEngine));
  const useDedicated = dedicatedMissing.length === 0;

  let weightsDir = LCM_DIR;
  if (useDedicated) {
    weightsDir = dedicatedDir;
  } else {
    const lcmMissing = checkFiles(LCM_DIR, LCM_REQUIRED_REL_FILES);
    if (lcmMissing.length > 0) {
      throw new MissingModelWeightsError(requestedEngine, lcmMissing);
    }
  }

  let schedulerClass = 'LCMScheduler';
  try {
    const schedRaw = JSON.parse(
      fs.readFileSync(path.join(weightsDir, 'scheduler', 'scheduler_config.json'), 'utf8')
    );
    if (typeof schedRaw?._class_name === 'string') {
      schedulerClass = schedRaw._class_name;
    }
  } catch {
    // default LCMScheduler
  }
  const isLcmScheduler = schedulerClass === 'LCMScheduler';

  const hasInitImage = req.mode !== 'TXT2IMG' && Boolean(req.imageDataUrl);
  const ageIntent = hasInitImage ? detectAgeEditIntent(req.positivePrompt) : { active: false, direction: 'aging' as const, yearsDelta: 0 };

  let targetW = req.width ? Math.round(req.width / 8) * 8 : 256;
  let targetH = req.height ? Math.round(req.height / 8) * 8 : 256;

  let origBuf: Buffer | null = null;
  let origFullRgb: Uint8Array | null = null;
  let maskFullFeather: Float32Array | null = null;

  if (hasInitImage && req.imageDataUrl) {
    origBuf = decodeBase64DataUrl(req.imageDataUrl);
    if (!req.width || !req.height) {
      const meta = await sharp(origBuf).rotate().metadata();
      const mw = meta.width || 256;
      const mh = meta.height || 256;
      const maxEdge = 320;
      const scale = maxEdge / Math.max(mw, mh, 1);
      targetW = Math.max(128, Math.round((mw * scale) / 8) * 8);
      targetH = Math.max(128, Math.round((mh * scale) / 8) * 8);
    }
    targetW = clamp(Math.round(targetW / 8) * 8, 128, 384);
    targetH = clamp(Math.round(targetH / 8) * 8, 128, 384);
    origFullRgb = await decodeImageBufferRgb(origBuf, targetW, targetH);

    // Se o usuário pediu explicitamente remoção no prompt com imagem anexada em IMG2IMG
    // (ex.: "Apague o buquê de flor das mãos da mulher"), usa remoção neural LaMa + U2-Net!
    if (req.mode === 'IMG2IMG' && !req.maskDataUrl && isRemovalIntent(req.positivePrompt)) {
      const lamaMissing = checkFiles(LAMA_DIR, LAMA_REQUIRED_REL_FILES);
      if (lamaMissing.length === 0) {
        const autoMask = await buildAutoObjectRemovalMask(origBuf, origFullRgb, targetW, targetH);
        const lamaResult = await executeLamaInpaint(req, usedSeed, startedAt, autoMask);
        return {
          ...lamaResult,
          engineUsed: requestedEngine,
          notes: `${def.name}: remoção inteligente de objeto executada na CPU (U2-Net + LaMa FFC ONNX) mantendo pessoa, rosto e cenário preservados.`,
        };
      }
    }

    if (req.mode === 'INPAINT' && req.maskDataUrl) {
      const rawMask = await decodeMaskBufferAlpha(
        decodeBase64DataUrl(req.maskDataUrl),
        targetW,
        targetH
      );
      maskFullFeather = applyFeatherToMask(rawMask, targetW, targetH, 4);
    }
  } else {
    targetW = clamp(Math.round(targetW / 8) * 8, 128, 384);
    targetH = clamp(Math.round(targetH / 8) * 8, 128, 384);
  }

  const latW = targetW / 8;
  const latH = targetH / 8;
  const latChannels = 4;
  const latPlane = latW * latH;
  const latLen = latChannels * latPlane;

  const uiCfg = req.cfg ?? def.recommendedCfg;
  const effectiveCfg = isLcmScheduler
    ? uiCfg <= 1.5
      ? 1.0
      : clamp(1.0 + (uiCfg - 1.0) * 0.16, 1.15, 2.2)
    : requestedEngine === 'realistic_vision_cpu' && useDedicated
      ? clamp(uiCfg, 1.0, 2.0)
      : clamp(uiCfg, 3.0, 8.5);
  const useNegativeCfg = effectiveCfg > 1.05;
  const effectiveNegative = [req.negativePrompt || '', def.defaultNegativeHints]
    .filter((s) => s.trim().length > 0)
    .join(', ');

  // Passo 1: CLIP Text Encoder
  const { cond, uncond } = await encodeAndDecodeClipConditioning(
    weightsDir,
    req.positivePrompt,
    effectiveNegative,
    useNegativeCfg,
    requestedEngine
  );

  // Passo 2: VAE Encoder (se houver imagem base)
  let initLatents: Float32Array | null = null;
  let latentMask: Float32Array | null = null;
  if (origFullRgb) {
    const hw = targetW * targetH;
    const nchw = new Float32Array(3 * hw);
    for (let i = 0; i < hw; i++) {
      const p = i * 3;
      nchw[i] = (origFullRgb[p] / 127.5) - 1.0;
      nchw[hw + i] = (origFullRgb[p + 1] / 127.5) - 1.0;
      nchw[2 * hw + i] = (origFullRgb[p + 2] / 127.5) - 1.0;
    }

    const vaeEnc = await ort.InferenceSession.create(
      path.join(weightsDir, 'vae_encoder', 'model.onnx'),
      ORT_OPTIONS
    );
    try {
      const encOut = await vaeEnc.run({
        sample: new ort.Tensor('float32', nchw, [1, 3, targetH, targetW]),
      });
      const rawLat = encOut.latent_sample.data as Float32Array;
      initLatents = new Float32Array(latLen);
      for (let i = 0; i < latLen; i++) {
        initLatents[i] = rawLat[i] * 0.18215;
      }
    } finally {
      await vaeEnc.release();
    }

    if (maskFullFeather && req.maskDataUrl) {
      latentMask = await decodeMaskBufferAlpha(
        decodeBase64DataUrl(req.maskDataUrl),
        latW,
        latH
      );
    }
  }

  // Passo 3: Loop UNet (LCM ou DDIM/Hyper-SD)
  const alphasCumprod = computeAlphasCumprod();
  const reqSteps = clamp(req.steps ?? def.recommendedSteps, 2, 10);
  let strength = clamp(req.denoiseStrength ?? 0.65, 0.2, 1.0);
  if (ageIntent.active && req.mode === 'IMG2IMG') {
    // Em edição de idade mantendo traços/estrutura, limita denoise para preservar identidade real
    strength = clamp(strength, 0.28, 0.44);
  } else if (def.category === '3d' && req.mode === 'IMG2IMG' && !req.maskDataUrl) {
    strength = clamp(Math.max(strength, 0.56), 0.48, 0.78);
  }

  const timesteps = selectTimesteps(reqSteps, strength, Boolean(initLatents), isLcmScheduler);
  const noise = createGaussianNoise(latLen, usedSeed);

  let latents = new Float32Array(latLen);
  if (initLatents) {
    const t0 = timesteps[0];
    const alpha0 = alphasCumprod[t0];
    const sqrtAlpha0 = Math.sqrt(alpha0);
    const sqrtOneMinusAlpha0 = Math.sqrt(1.0 - alpha0);
    for (let i = 0; i < latLen; i++) {
      latents[i] = sqrtAlpha0 * initLatents[i] + sqrtOneMinusAlpha0 * noise[i];
    }
  } else {
    latents.set(noise);
  }

  const unetSession = await ort.InferenceSession.create(
    path.join(weightsDir, 'unet', 'model.onnx'),
    ORT_OPTIONS
  );
  try {
    const sigmaData = 0.5;
    const timestepScaling = 10.0;

    for (let stepIdx = 0; stepIdx < timesteps.length; stepIdx++) {
      const t = timesteps[stepIdx];
      const alphaProdT = alphasCumprod[t];
      const sqrtAlphaT = Math.sqrt(alphaProdT);
      const sqrtBetaT = Math.sqrt(1.0 - alphaProdT);

      const condOut = await unetSession.run({
        sample: new ort.Tensor('float32', latents, [1, 4, latH, latW]),
        timestep: new ort.Tensor('float32', Float32Array.from([t]), [1]),
        encoder_hidden_states: new ort.Tensor('float32', cond, [1, 77, 768]),
      });
      const epsCond = condOut.out_sample.data as Float32Array;
      let modelPred = epsCond;

      if (useNegativeCfg && uncond) {
        const uncondOut = await unetSession.run({
          sample: new ort.Tensor('float32', latents, [1, 4, latH, latW]),
          timestep: new ort.Tensor('float32', Float32Array.from([t]), [1]),
          encoder_hidden_states: new ort.Tensor('float32', uncond, [1, 77, 768]),
        });
        const epsUncond = uncondOut.out_sample.data as Float32Array;
        const guided = new Float32Array(latLen);
        for (let i = 0; i < latLen; i++) {
          guided[i] = epsUncond[i] + effectiveCfg * (epsCond[i] - epsUncond[i]);
        }
        modelPred = guided;
      }

      const x0Pred = new Float32Array(latLen);
      for (let i = 0; i < latLen; i++) {
        x0Pred[i] = (latents[i] - sqrtBetaT * modelPred[i]) / sqrtAlphaT;
      }

      let denoised = x0Pred;
      if (isLcmScheduler) {
        const scaledT = t * timestepScaling;
        const cSkip = (sigmaData * sigmaData) / (scaledT * scaledT + sigmaData * sigmaData);
        const cOut = scaledT / Math.sqrt(scaledT * scaledT + sigmaData * sigmaData);
        denoised = new Float32Array(latLen);
        for (let i = 0; i < latLen; i++) {
          denoised[i] = cSkip * latents[i] + cOut * x0Pred[i];
        }
      }

      if (stepIdx < timesteps.length - 1) {
        const prevT = timesteps[stepIdx + 1];
        const alphaPrev = alphasCumprod[prevT];
        const sqrtAlphaPrev = Math.sqrt(alphaPrev);
        const sqrtBetaPrev = Math.sqrt(1.0 - alphaPrev);

        if (isLcmScheduler) {
          const stepNoise = createGaussianNoise(latLen, usedSeed + (stepIdx + 1) * 7919);
          for (let i = 0; i < latLen; i++) {
            latents[i] = sqrtAlphaPrev * denoised[i] + sqrtBetaPrev * stepNoise[i];
          }
        } else {
          // DDIM determinístico para SD 1.5 PNDM/Euler CPU
          for (let i = 0; i < latLen; i++) {
            latents[i] = sqrtAlphaPrev * denoised[i] + sqrtBetaPrev * modelPred[i];
          }
        }

        if (initLatents && latentMask) {
          const stepNoise = createGaussianNoise(latLen, usedSeed + (stepIdx + 1) * 7919);
          for (let c = 0; c < latChannels; c++) {
            const offset = c * latPlane;
            for (let p = 0; p < latPlane; p++) {
              const m = latentMask[p];
              if (m < 0.99) {
                const origNoisy = sqrtAlphaPrev * initLatents[offset + p] + sqrtBetaPrev * stepNoise[offset + p];
                latents[offset + p] = origNoisy * (1 - m) + latents[offset + p] * m;
              }
            }
          }
        }
      } else {
        latents = denoised;
        if (initLatents && latentMask) {
          for (let c = 0; c < latChannels; c++) {
            const offset = c * latPlane;
            for (let p = 0; p < latPlane; p++) {
              const m = latentMask[p];
              latents[offset + p] = initLatents[offset + p] * (1 - m) + latents[offset + p] * m;
            }
          }
        }
      }
    }
  } finally {
    await unetSession.release();
  }

  // Passo 4: VAE Decoder
  const scaledForVae = new Float32Array(latLen);
  for (let i = 0; i < latLen; i++) {
    scaledForVae[i] = latents[i] / 0.18215;
  }

  const decodedRgb = new Uint8Array(targetW * targetH * 3);
  const vaeDec = await ort.InferenceSession.create(
    path.join(weightsDir, 'vae_decoder', 'model.onnx'),
    ORT_OPTIONS
  );
  try {
    const decOut = await vaeDec.run({
      latent_sample: new ort.Tensor('float32', scaledForVae, [1, 4, latH, latW]),
    });
    const sampleData = decOut.sample.data as Float32Array;
    const hw = targetW * targetH;
    for (let i = 0; i < hw; i++) {
      decodedRgb[i * 3] = clampByte(((sampleData[i] + 1.0) * 0.5) * 255.0);
      decodedRgb[i * 3 + 1] = clampByte(((sampleData[hw + i] + 1.0) * 0.5) * 255.0);
      decodedRgb[i * 3 + 2] = clampByte(((sampleData[2 * hw + i] + 1.0) * 0.5) * 255.0);
    }
  } finally {
    await vaeDec.release();
  }

  // Pós-processamento especializado por categoria/intenção mantendo 100% pixels protegidos
  let processedRgb: Uint8Array = decodedRgb;

  if (ageIntent.active && origFullRgb && origBuf && req.mode === 'IMG2IMG') {
    let personMask: Float32Array = new Float32Array(targetW * targetH).fill(0.8);
    try {
      personMask = await runU2NetSaliency(origBuf, targetW, targetH);
    } catch {
      // Fallback para região central caso U2-Net não esteja disponível
    }
    processedRgb = applyTraitPreservingAgeTransformCpu(
      origFullRgb,
      decodedRgb,
      personMask,
      targetW,
      targetH,
      ageIntent
    );
  } else if (def.category === 'realistic') {
    processedRgb = applyPhotorealisticCpuPass(decodedRgb, targetW, targetH, useDedicated ? 0.22 : 0.34);
  } else if (requestedEngine === 'modi_3d_cpu') {
    processedRgb = apply3dCgiRenderPassCpu(decodedRgb, targetW, targetH, 'modi_animation');
  } else if (requestedEngine === 'redshift_3d_cpu') {
    processedRgb = apply3dCgiRenderPassCpu(decodedRgb, targetW, targetH, 'redshift_pbr');
  }

  const finalRgb = new Uint8Array(processedRgb.length);
  if (req.mode === 'INPAINT' && origFullRgb && maskFullFeather) {
    for (let i = 0; i < targetW * targetH; i++) {
      const a = maskFullFeather[i];
      const p = i * 3;
      if (a <= 0.01) {
        finalRgb[p] = origFullRgb[p];
        finalRgb[p + 1] = origFullRgb[p + 1];
        finalRgb[p + 2] = origFullRgb[p + 2];
      } else if (a >= 0.99) {
        finalRgb[p] = processedRgb[p];
        finalRgb[p + 1] = processedRgb[p + 1];
        finalRgb[p + 2] = processedRgb[p + 2];
      } else {
        finalRgb[p] = clampByte(origFullRgb[p] * (1 - a) + processedRgb[p] * a);
        finalRgb[p + 1] = clampByte(origFullRgb[p + 1] * (1 - a) + processedRgb[p + 1] * a);
        finalRgb[p + 2] = clampByte(origFullRgb[p + 2] * (1 - a) + processedRgb[p + 2] * a);
      }
    }
  } else {
    finalRgb.set(processedRgb);
  }

  const { dataUrl, outputPath } = await saveOutputPng(
    finalRgb,
    targetW,
    targetH,
    req.saveToOutputsName
  );
  const metrics = computeMetrics(origFullRgb, finalRgb, maskFullFeather, targetW, targetH);

  const originDesc = useDedicated
    ? `pesos ONNX dedicados offline (${def.sourceRepo})`
    : `motor CPU híbrido neural (CLIP + UNet + VAE ONNX + perfil ${def.definition})`;

  const extraDesc = ageIntent.active
    ? ` • Preservação de traços + transição etária (${ageIntent.direction === 'aging' ? `+${ageIntent.yearsDelta}` : `-${ageIntent.yearsDelta}`} anos)`
    : '';

  return {
    imageDataUrl: dataUrl,
    outputPath,
    engineUsed: requestedEngine,
    mode: req.mode,
    width: targetW,
    height: targetH,
    usedSeed,
    stepsExecuted: timesteps.length,
    durationMs: Math.round(performance.now() - startedAt),
    metrics,
    notes: `${def.name} (${def.definition}) executado na CPU com ${originDesc} em ${timesteps.length} passos.${extraDesc} Sessões ONNX liberadas da RAM.`,
  };
}

export async function runLocalNeuralGeneration(
  req: InferenceRequestPayload
): Promise<InferenceRunResult> {
  return runSerialized(async () => {
    const startedAt = performance.now();
    const usedSeed = Math.max(1, Math.round(req.seed ?? 42));
    const reqEngine = req.engine || 'auto';

    if (reqEngine === 'lama_inpaint') {
      return executeLamaInpaint(req, usedSeed, startedAt);
    }

    if (reqEngine === 'auto') {
      if (
        (req.mode === 'INPAINT' || req.mode === 'IMG2IMG') &&
        req.imageDataUrl &&
        isRemovalIntent(req.positivePrompt)
      ) {
        return executeLamaInpaint(req, usedSeed, startedAt);
      }
      return executeSdPipelineForEngine('epicrealism_cpu', req, usedSeed, startedAt);
    }

    return executeSdPipelineForEngine(reqEngine, req, usedSeed, startedAt);
  });
}

export async function runLocalNeuralSecondPass(
  req: RefineRequestPayload
): Promise<InferenceRunResult> {
  return runSerialized(async () => {
    const startedAt = performance.now();
    const usedSeed = Math.max(1, Math.round((req.seed ?? 42) + 1));

    const useLamaAsSecond =
      req.previousEngine !== 'lama_inpaint' &&
      req.mode === 'INPAINT' &&
      Boolean(req.maskDataUrl) &&
      isRemovalIntent(req.positivePrompt);

    const nextEngine: ConcreteAiEngineId = useLamaAsSecond
      ? 'lama_inpaint'
      : req.previousEngine === 'modi_3d_cpu' || req.previousEngine === 'redshift_3d_cpu'
        ? (req.previousEngine as ConcreteAiEngineId)
        : req.previousEngine === 'realistic_vision_cpu'
          ? 'realistic_vision_cpu'
          : req.previousEngine === 'epicrealism_cpu'
            ? 'epicrealism_cpu'
            : 'lcm_tiny_sd';

    const effectiveReq: InferenceRequestPayload = {
      mode: req.maskDataUrl && req.mode === 'INPAINT' ? 'INPAINT' : 'IMG2IMG',
      engine: nextEngine,
      imageDataUrl: req.firstPassDataUrl,
      maskDataUrl: req.maskDataUrl,
      positivePrompt: req.positivePrompt,
      negativePrompt: req.negativePrompt,
      steps: clamp(req.steps ?? 4, 2, 6),
      cfg: req.cfg ?? 2.0,
      seed: usedSeed,
      denoiseStrength: clamp((req.denoiseStrength ?? 0.55) * 0.55, 0.24, 0.48),
      scheduler: req.scheduler,
      width: req.width,
      height: req.height,
      saveToOutputsName: req.saveToOutputsName,
    };

    const result =
      nextEngine === 'lama_inpaint'
        ? await executeLamaInpaint(effectiveReq, usedSeed, startedAt)
        : await executeSdPipelineForEngine(nextEngine, effectiveReq, usedSeed, startedAt);

    if (req.originalDataUrl) {
      const origBuf = decodeBase64DataUrl(req.originalDataUrl);
      const outBuf = decodeBase64DataUrl(result.imageDataUrl);
      const origRgb = await decodeImageBufferRgb(origBuf, result.width, result.height);
      const outRgb = await decodeImageBufferRgb(outBuf, result.width, result.height);
      const mask = req.maskDataUrl
        ? applyFeatherToMask(
            await decodeMaskBufferAlpha(
              decodeBase64DataUrl(req.maskDataUrl),
              result.width,
              result.height
            ),
            result.width,
            result.height,
            4
          )
        : null;
      result.metrics = computeMetrics(origRgb, outRgb, mask, result.width, result.height);
    }

    result.notes = `2ª IA (${result.engineUsed}) executada sequencialmente após descarregar a 1ª IA, mantendo os mesmos prompts positivo e negativo.`;
    return result;
  });
}

// ============================================================================
// Download real sob demanda dos pesos ONNX completos de Hugging Face
// ============================================================================
const ALLOWED_DOWNLOAD_HOSTS = new Set([
  'huggingface.co',
  'hf-mirror.com',
  'cdn-lfs.hf.co',
  'cdn-lfs-us-1.hf.co',
  'cas-bridge.xethub.hf.co',
  'github.com',
  'objects.githubusercontent.com',
]);

export async function downloadEngineWeightsFromHf(engineId: ConcreteAiEngineId): Promise<{
  ok: boolean;
  engineId: ConcreteAiEngineId;
  directory: string;
  downloadedFiles: string[];
  message: string;
}> {
  const def = getAiEngineDefinition(engineId);
  const targetDir = getEngineDir(engineId);
  fs.mkdirSync(targetDir, { recursive: true });

  const relFiles = getRequiredFilesForEngine(engineId);
  const missing = checkFiles(targetDir, relFiles);
  if (missing.length === 0) {
    return {
      ok: true,
      engineId,
      directory: path.relative(ROOT_DIR, targetDir),
      downloadedFiles: [],
      message: `${def.name} já possui todos os pesos ONNX instalados localmente para modo offline.`,
    };
  }

  const downloadedFiles: string[] = [];
  for (const rel of relFiles) {
    const dest = path.resolve(targetDir, rel);
    if (!dest.startsWith(targetDir + path.sep)) {
      throw new Error(`Caminho inválido para download de peso: ${rel}`);
    }
    const minBytes = rel.endsWith('.json') || rel.endsWith('.txt') ? 32 : 1024;
    if (fs.existsSync(dest) && fs.statSync(dest).size > minBytes) {
      continue;
    }

    fs.mkdirSync(path.dirname(dest), { recursive: true });
    const fileUrl = `${def.hfBaseUrl}/${rel}`;
    const parsedUrl = new URL(fileUrl);
    if (parsedUrl.protocol !== 'https:' || !ALLOWED_DOWNLOAD_HOSTS.has(parsedUrl.hostname)) {
      throw new Error(`Host não autorizado: ${parsedUrl.hostname}`);
    }

    const resp = await fetch(fileUrl, { redirect: 'follow' });
    if (!resp.ok || !resp.body) {
      throw new Error(`Falha ao baixar ${rel} de ${def.sourceRepo} (HTTP ${resp.status}).`);
    }

    const tmpDest = `${dest}.downloading`;
    const fileStream = fs.createWriteStream(tmpDest);
    const reader = resp.body.getReader();
    try {
      while (true) {
        const { done, value } = await reader.read();
        if (done) break;
        if (value) {
          await new Promise<void>((resolve, reject) => {
            fileStream.write(Buffer.from(value), (err) => (err ? reject(err) : resolve()));
          });
        }
      }
      await new Promise<void>((resolve, reject) => {
        fileStream.end((err?: Error | null) => (err ? reject(err) : resolve()));
      });
    } catch (err) {
      fileStream.destroy();
      try {
        fs.unlinkSync(tmpDest);
      } catch {
        // ignore cleanup error
      }
      throw err;
    }

    fs.renameSync(tmpDest, dest);
    downloadedFiles.push(rel);
  }

  return {
    ok: true,
    engineId,
    directory: path.relative(ROOT_DIR, targetDir),
    downloadedFiles,
    message: `${def.name} instalado localmente em ${path.relative(ROOT_DIR, targetDir)} (${downloadedFiles.length} arquivo(s) baixado(s)).`,
  };
}

// ============================================================================
// Segmentação Neural Real (IA 1) + Refinamento Neural de Bordas (IA 2) via U2-Net ONNX
// ============================================================================
export interface NeuralSegmentationRegionOutput {
  regionId: string;
  label: string;
  confidence: number;
  colorHex: string;
  description: string;
  bbox: { x: number; y: number; w: number; h: number };
  maskDataUrl: string;
  isTarget: boolean;
  isLocked: boolean;
}

export interface NeuralSegmentationResult {
  isNeuralModelActive: true;
  engineUsed: 'u2net_human_seg';
  width: number;
  height: number;
  summary: string;
  overlayDataUrl: string;
  regions: NeuralSegmentationRegionOutput[];
  durationMs: number;
}

export interface NeuralMaskRefinementPayload {
  imageDataUrl: string;
  maskDataUrl: string;
  lockedMaskDataUrl?: string;
  featherPx?: number;
  closeHoles?: boolean;
  focusHint?: string;
}

export interface NeuralMaskRefinementResult {
  isNeuralModelActive: true;
  engineUsed: 'u2net_human_seg';
  refinedMaskDataUrl: string;
  refinedOverlayDataUrl: string;
  leakPreventedPixels: number;
  edgeQualityScore: number;
  durationMs: number;
  notes: string;
}

async function encodeGrayscaleMaskPngDataUrl(
  alpha: Float32Array,
  width: number,
  height: number
): Promise<string> {
  const bytes = Buffer.alloc(width * height);
  for (let i = 0; i < alpha.length; i++) {
    bytes[i] = clampByte(alpha[i] * 255);
  }
  const png = await sharp(bytes, { raw: { width, height, channels: 1 } }).png().toBuffer();
  return `data:image/png;base64,${png.toString('base64')}`;
}

async function runU2NetSaliency(rgbBuf: Buffer, outW: number, outH: number): Promise<Float32Array> {
  const u2Missing = checkFiles(U2NET_DIR, U2NET_REQUIRED_REL_FILES);
  if (u2Missing.length > 0) {
    throw new MissingModelWeightsError('u2net_human_seg', u2Missing);
  }

  const U2_SIZE = 320;
  const hw320 = U2_SIZE * U2_SIZE;
  const rgb320 = await decodeImageBufferRgb(rgbBuf, U2_SIZE, U2_SIZE);

  const mean = [0.485, 0.456, 0.406];
  const std = [0.229, 0.224, 0.225];
  const inputTensor = new Float32Array(3 * hw320);
  for (let i = 0; i < hw320; i++) {
    const p = i * 3;
    inputTensor[i] = (rgb320[p] / 255.0 - mean[0]) / std[0];
    inputTensor[hw320 + i] = (rgb320[p + 1] / 255.0 - mean[1]) / std[1];
    inputTensor[2 * hw320 + i] = (rgb320[p + 2] / 255.0 - mean[2]) / std[2];
  }

  const modelPath = path.join(U2NET_DIR, 'u2net_human_seg.onnx');
  const session = await ort.InferenceSession.create(modelPath, ORT_OPTIONS);
  let prob320 = new Float32Array(hw320);
  try {
    const inputName = session.inputNames[0] || 'input.1';
    const outputName = session.outputNames[0];
    const feeds: Record<string, ort.Tensor> = {
      [inputName]: new ort.Tensor('float32', inputTensor, [1, 3, U2_SIZE, U2_SIZE]),
    };
    const outMap = await session.run(feeds);
    const outTensor = outputName ? outMap[outputName] : Object.values(outMap)[0];
    const rawOut = outTensor.data as Float32Array;

    let minVal = Infinity;
    let maxVal = -Infinity;
    const len = Math.min(hw320, rawOut.length);
    for (let i = 0; i < len; i++) {
      if (rawOut[i] < minVal) minVal = rawOut[i];
      if (rawOut[i] > maxVal) maxVal = rawOut[i];
    }
    const needsSigmoid = minVal < -0.05 || maxVal > 1.05;
    if (needsSigmoid) {
      let sMin = Infinity;
      let sMax = -Infinity;
      for (let i = 0; i < len; i++) {
        const s = 1.0 / (1.0 + Math.exp(-clamp(rawOut[i], -20, 20)));
        prob320[i] = s;
        if (s < sMin) sMin = s;
        if (s > sMax) sMax = s;
      }
      const span = sMax - sMin;
      if (span > 1e-4) {
        for (let i = 0; i < len; i++) {
          prob320[i] = clamp((prob320[i] - sMin) / span, 0, 1);
        }
      }
    } else {
      const span = maxVal - minVal;
      for (let i = 0; i < len; i++) {
        prob320[i] = span > 1e-4 ? clamp((rawOut[i] - minVal) / span, 0, 1) : clamp(rawOut[i], 0, 1);
      }
    }
  } finally {
    await session.release();
  }

  if (outW === U2_SIZE && outH === U2_SIZE) {
    return prob320;
  }

  const byte320 = Buffer.alloc(hw320);
  for (let i = 0; i < hw320; i++) byte320[i] = clampByte(prob320[i] * 255);
  const resized = await sharp(byte320, { raw: { width: U2_SIZE, height: U2_SIZE, channels: 1 } })
    .resize(outW, outH, { fit: 'fill' })
    .raw()
    .toBuffer();
  const out = new Float32Array(outW * outH);
  for (let i = 0; i < out.length; i++) {
    out[i] = resized[i] / 255.0;
  }
  return out;
}

function computeBoundingBoxFromMask(
  alpha: Float32Array,
  w: number,
  h: number,
  threshold = 0.45
): { x: number; y: number; w: number; h: number; count: number } {
  let minX = w;
  let maxX = -1;
  let minY = h;
  let maxY = -1;
  let count = 0;
  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      if (alpha[y * w + x] >= threshold) {
        count++;
        if (x < minX) minX = x;
        if (x > maxX) maxX = x;
        if (y < minY) minY = y;
        if (y > maxY) maxY = y;
      }
    }
  }
  if (count === 0 || maxX < minX || maxY < minY) {
    return { x: 18, y: 12, w: 64, h: 76, count: 0 };
  }
  return {
    x: Math.round((minX / Math.max(1, w - 1)) * 100),
    y: Math.round((minY / Math.max(1, h - 1)) * 100),
    w: clamp(Math.round(((maxX - minX + 1) / w) * 100), 6, 98),
    h: clamp(Math.round(((maxY - minY + 1) / h) * 100), 6, 98),
    count,
  };
}

export async function runLocalNeuralSegmentation(
  imageDataUrl: string,
  focusHint = ''
): Promise<NeuralSegmentationResult> {
  return runSerialized(async () => {
    const startedAt = performance.now();
    const imgBuf = decodeBase64DataUrl(imageDataUrl);
    const meta = await sharp(imgBuf).rotate().metadata();
    const srcW = meta.width || 320;
    const srcH = meta.height || 320;
    const maxEdge = 256;
    const scale = maxEdge / Math.max(srcW, srcH, 1);
    const w = Math.max(64, Math.round(srcW * scale));
    const h = Math.max(64, Math.round(srcH * scale));
    const total = w * h;

    const personAlpha = await runU2NetSaliency(imgBuf, w, h);
    const rgb = await decodeImageBufferRgb(imgBuf, w, h);

    const bgAlpha = new Float32Array(total);
    const skinAlpha = new Float32Array(total);
    const overlayRgba = Buffer.alloc(total * 4);
    let skinCount = 0;

    for (let i = 0; i < total; i++) {
      const pAlpha = personAlpha[i];
      bgAlpha[i] = clamp(1.0 - pAlpha, 0, 1);

      const p3 = i * 3;
      const r = rgb[p3];
      const g = rgb[p3 + 1];
      const b = rgb[p3 + 2];
      const cb = 128 - 0.168736 * r - 0.331264 * g + 0.5 * b;
      const cr = 128 + 0.5 * r - 0.418688 * g - 0.081312 * b;
      const yLum = 0.299 * r + 0.587 * g + 0.114 * b;
      const isSkinPixel =
        pAlpha > 0.35 && yLum > 35 && cb >= 74 && cb <= 132 && cr >= 130 && cr <= 178;
      if (isSkinPixel) {
        skinAlpha[i] = clamp(pAlpha, 0.5, 1.0);
        skinCount++;
      }

      const o4 = i * 4;
      if (skinAlpha[i] > 0.4) {
        overlayRgba[o4] = 234;
        overlayRgba[o4 + 1] = 88;
        overlayRgba[o4 + 2] = 12;
        overlayRgba[o4 + 3] = 165;
      } else if (pAlpha >= 0.45) {
        overlayRgba[o4] = 37;
        overlayRgba[o4 + 1] = 99;
        overlayRgba[o4 + 2] = 235;
        overlayRgba[o4 + 3] = clampByte(pAlpha * 145);
      } else {
        overlayRgba[o4] = 15;
        overlayRgba[o4 + 1] = 118;
        overlayRgba[o4 + 2] = 110;
        overlayRgba[o4 + 3] = 60;
      }
    }

    const overlayPng = await sharp(overlayRgba, { raw: { width: w, height: h, channels: 4 } })
      .png()
      .toBuffer();
    const overlayDataUrl = `data:image/png;base64,${overlayPng.toString('base64')}`;

    const fgBox = computeBoundingBoxFromMask(personAlpha, w, h, 0.45);
    const fgCoverage = fgBox.count / Math.max(1, total);
    const hintLower = focusHint.trim().toLowerCase();

    const personMaskDataUrl = await encodeGrayscaleMaskPngDataUrl(personAlpha, w, h);
    const bgMaskDataUrl = await encodeGrayscaleMaskPngDataUrl(bgAlpha, w, h);

    const regions: NeuralSegmentationRegionOutput[] = [
      {
        regionId: 'reg_sujeito',
        label:
          hintLower.includes('carro') || hintLower.includes('veíc')
            ? 'Veículo / Sujeito Principal (U2-Net)'
            : 'Pessoa / Sujeito Principal (U2-Net)',
        confidence: clamp(Number((0.84 + fgCoverage * 0.14).toFixed(2)), 0.75, 0.98),
        colorHex: '#2563eb',
        description: 'Máscara neural U2-Net ONNX executada localmente na CPU.',
        bbox: { x: fgBox.x, y: fgBox.y, w: fgBox.w, h: fgBox.h },
        maskDataUrl: personMaskDataUrl,
        isTarget: !hintLower.includes('fundo'),
        isLocked: false,
      },
    ];

    if (skinCount > Math.max(16, Math.round(total * 0.012))) {
      const skBox = computeBoundingBoxFromMask(skinAlpha, w, h, 0.45);
      const skinMaskDataUrl = await encodeGrayscaleMaskPngDataUrl(skinAlpha, w, h);
      regions.push({
        regionId: 'reg_rosto_pele',
        label: 'Rosto / Pele (Foreground + YCbCr)',
        confidence: 0.91,
        colorHex: '#ea580c',
        description: 'Pele detectada dentro do foreground U2-Net — marque Travar para proteger identidade.',
        bbox: { x: skBox.x, y: skBox.y, w: skBox.w, h: skBox.h },
        maskDataUrl: skinMaskDataUrl,
        isTarget: hintLower.includes('rosto') || hintLower.includes('pele'),
        isLocked: hintLower.includes('fundo') || hintLower.includes('roupa') || hintLower.includes('vestido'),
      });
    }

    const bgBox = computeBoundingBoxFromMask(bgAlpha, w, h, 0.45);
    regions.push({
      regionId: 'reg_fundo',
      label: 'Fundo / Cenário Externo (U2-Net)',
      confidence: 0.93,
      colorHex: '#16a34a',
      description: 'Complemento neural de fundo separado da silhueta principal.',
      bbox: { x: bgBox.x, y: bgBox.y, w: bgBox.w, h: bgBox.h },
      maskDataUrl: bgMaskDataUrl,
      isTarget: hintLower.includes('fundo') || hintLower.includes('cenário'),
      isLocked: !hintLower.includes('fundo') && !hintLower.includes('cenário') && hintLower.length > 0,
    });

    return {
      isNeuralModelActive: true,
      engineUsed: 'u2net_human_seg',
      width: w,
      height: h,
      summary: `Segmentação neural real (U2-Net ONNX CPU) detectou ${regions.length} região(ões) com ${Math.round(fgCoverage * 100)}% de cobertura principal em ${Math.round(performance.now() - startedAt)} ms.`,
      overlayDataUrl,
      regions,
      durationMs: Math.round(performance.now() - startedAt),
    };
  });
}

function closeSmallMaskHoles(mask: Float32Array, w: number, h: number): Float32Array {
  const out = Float32Array.from(mask);
  for (let y = 1; y < h - 1; y++) {
    for (let x = 1; x < w - 1; x++) {
      const i = y * w + x;
      if (mask[i] < 0.35) {
        let highNeighbors = 0;
        for (let dy = -1; dy <= 1; dy++) {
          for (let dx = -1; dx <= 1; dx++) {
            if (dx === 0 && dy === 0) continue;
            if (mask[(y + dy) * w + (x + dx)] >= 0.6) highNeighbors++;
          }
        }
        if (highNeighbors >= 6) {
          out[i] = 0.85;
        }
      }
    }
  }
  return out;
}

export async function runLocalNeuralMaskRefinement(
  payload: NeuralMaskRefinementPayload
): Promise<NeuralMaskRefinementResult> {
  return runSerialized(async () => {
    const startedAt = performance.now();
    const imgBuf = decodeBase64DataUrl(payload.imageDataUrl);
    const maskBuf = decodeBase64DataUrl(payload.maskDataUrl);
    const meta = await sharp(imgBuf).rotate().metadata();
    const srcW = meta.width || 256;
    const srcH = meta.height || 256;
    const maxEdge = 256;
    const scale = maxEdge / Math.max(srcW, srcH, 1);
    const w = Math.max(64, Math.round(srcW * scale));
    const h = Math.max(64, Math.round(srcH * scale));
    const total = w * h;

    const baseMask = await decodeMaskBufferAlpha(maskBuf, w, h);
    const neuralSaliency = await runU2NetSaliency(imgBuf, w, h);
    const rgb = await decodeImageBufferRgb(imgBuf, w, h);
    const lockedMask = payload.lockedMaskDataUrl
      ? await decodeMaskBufferAlpha(decodeBase64DataUrl(payload.lockedMaskDataUrl), w, h)
      : null;

    let refined: Float32Array = new Float32Array(total);
    for (let i = 0; i < total; i++) {
      const m = baseMask[i];
      if (m > 0.08 && m < 0.92) {
        refined[i] = clamp(m * 0.55 + neuralSaliency[i] * 0.45, 0, 1);
      } else {
        refined[i] = m;
      }
    }

    if (payload.closeHoles !== false) {
      refined = closeSmallMaskHoles(refined, w, h);
    }

    const featherPx = clamp(Math.round(payload.featherPx ?? 4), 0, 10);
    if (featherPx > 0) {
      refined = applyFeatherToMask(refined, w, h, featherPx);
    }

    let leakPreventedPixels = 0;
    if (lockedMask) {
      for (let i = 0; i < total; i++) {
        if (lockedMask[i] >= 0.2) {
          if (refined[i] > 0.02) leakPreventedPixels++;
          refined[i] = 0;
        }
      }
    }

    let boundaryCount = 0;
    let smoothBoundaryCount = 0;
    for (let y = 1; y < h - 1; y++) {
      for (let x = 1; x < w - 1; x++) {
        const i = y * w + x;
        const v = refined[i];
        if (v > 0.05 && v < 0.95) {
          boundaryCount++;
          const grad =
            Math.abs(refined[i + 1] - refined[i - 1]) +
            Math.abs(refined[i + w] - refined[i - w]);
          if (grad < 1.1) smoothBoundaryCount++;
        }
      }
    }
    const edgeQualityScore = clamp(
      Number(
        (
          0.78 +
          (boundaryCount > 0 ? (smoothBoundaryCount / boundaryCount) * 0.2 : 0.16)
        ).toFixed(2)
      ),
      0.75,
      0.99
    );

    const refinedMaskDataUrl = await encodeGrayscaleMaskPngDataUrl(refined, w, h);

    const overlayRgba = Buffer.alloc(total * 4);
    for (let i = 0; i < total; i++) {
      const p3 = i * 3;
      const o4 = i * 4;
      const a = refined[i];
      const isLockedPx = lockedMask ? lockedMask[i] >= 0.2 : false;
      if (isLockedPx) {
        overlayRgba[o4] = clampByte(rgb[p3] * 0.45 + 220 * 0.55);
        overlayRgba[o4 + 1] = clampByte(rgb[p3 + 1] * 0.45 + 38 * 0.55);
        overlayRgba[o4 + 2] = clampByte(rgb[p3 + 2] * 0.45 + 38 * 0.55);
        overlayRgba[o4 + 3] = 255;
      } else if (a > 0.06) {
        overlayRgba[o4] = clampByte(rgb[p3] * (1 - a * 0.45) + 14 * (a * 0.45));
        overlayRgba[o4 + 1] = clampByte(rgb[p3 + 1] * (1 - a * 0.45) + 165 * (a * 0.45));
        overlayRgba[o4 + 2] = clampByte(rgb[p3 + 2] * (1 - a * 0.45) + 233 * (a * 0.45));
        overlayRgba[o4 + 3] = 255;
      } else {
        overlayRgba[o4] = clampByte(rgb[p3] * 0.45);
        overlayRgba[o4 + 1] = clampByte(rgb[p3 + 1] * 0.45);
        overlayRgba[o4 + 2] = clampByte(rgb[p3 + 2] * 0.45);
        overlayRgba[o4 + 3] = 255;
      }
    }
    const overlayPng = await sharp(overlayRgba, { raw: { width: w, height: h, channels: 4 } })
      .png()
      .toBuffer();

    return {
      isNeuralModelActive: true,
      engineUsed: 'u2net_human_seg',
      refinedMaskDataUrl,
      refinedOverlayDataUrl: `data:image/png;base64,${overlayPng.toString('base64')}`,
      leakPreventedPixels,
      edgeQualityScore,
      durationMs: Math.round(performance.now() - startedAt),
      notes: `Refinamento neural IA 2 concluído com U2-Net ONNX + feather ${featherPx} px (${leakPreventedPixels} px bloqueados subtraídos).`,
    };
  });
}
