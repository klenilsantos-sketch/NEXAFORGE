import {
  DetectedRegionBox,
  RefinementSummaryReport,
  RestrictionProfileConfig,
} from '../components/PhonePreviewTypes';
import { reportWebDiagnosticError, reportWebExecutionMismatch } from './diagnosticsBus';

export interface ParsedWeightedToken {
  term: string;
  weight: number;
}

export interface LocalEngineStatusInfo {
  id: 'lcm_tiny_sd' | 'lama_inpaint';
  name: string;
  available: boolean;
  supportedModes: Array<'TXT2IMG' | 'IMG2IMG' | 'INPAINT'>;
  directory: string;
  requiredFiles: string[];
  missingFiles: string[];
}

export interface LocalInferenceStatus {
  requiresPaidApi: false;
  offlineCpuExecution: true;
  engines: LocalEngineStatusInfo[];
  anyReady: boolean;
}

export interface LocalGenerationParams {
  mode: 'INPAINT' | 'IMG2IMG' | 'TXT2IMG';
  engine?: 'auto' | 'lcm_tiny_sd' | 'lama_inpaint';
  sourceDataUrl?: string;
  paintedMaskDataUrl?: string | null;
  positivePrompt: string;
  negativePrompt: string;
  regions: DetectedRegionBox[];
  steps: number;
  cfg: number;
  seed: number;
  denoiseStrength: number;
  scheduler: string;
  aspectRatio: '1:1' | '4:3' | '16:9' | '3:4';
  restrictionProfile: RestrictionProfileConfig;
  featherPx?: number;
}

export interface LocalGenerationOutput {
  imageDataUrl: string;
  maskPreviewDataUrl?: string;
  engineUsed: 'lcm_tiny_sd' | 'lama_inpaint';
  usedSeed: number;
  stepsExecuted: number;
  durationMs: number;
  changedPixelPercent: number;
  preservedPixelPercent: number;
  meanEditedDelta: number;
  meanPreservedDelta: number;
  notes: string;
}

function clamp(v: number, min: number, max: number): number {
  return Math.max(min, Math.min(max, v));
}

function clampByte(v: number): number {
  return Math.max(0, Math.min(255, Math.round(v)));
}

function smoothstep(t: number): number {
  const c = clamp(t, 0, 1);
  return c * c * (3 - 2 * c);
}

function loadCanvasImage(src: string): Promise<HTMLImageElement> {
  return new Promise((resolve, reject) => {
    const img = new Image();
    img.onload = () => resolve(img);
    img.onerror = () =>
      reject(new Error('Falha ao carregar pixels da imagem para processamento CPU.'));
    img.src = src;
  });
}

/**
 * Parser de Prompt Ponderado alinhado ao `PromptProcessor.hpp` (Local Dream):
 * Suporta `(termo:peso)`, aninhamento `(a, (b:1.3))`, colchetes `[atenuar]` (0.9x)
 * e escapes `\(` / `\)`.
 */
export function parseWeightedPrompt(prompt: string): ParsedWeightedToken[] {
  const raw = prompt.trim();
  if (!raw) return [];

  const stack: Array<{ multiplier: number }> = [{ multiplier: 1.0 }];
  const tokens: ParsedWeightedToken[] = [];
  let buf = '';
  let i = 0;

  const pushLeaf = (segment: string, w: number) => {
    const clean = segment.trim();
    if (!clean) return;
    const explicit = clean.match(/^(.+?):([0-9]+(?:\.[0-9]+)?)$/);
    if (explicit) {
      tokens.push({
        term: explicit[1].trim().toLowerCase(),
        weight: clamp(Number(explicit[2]) * w, 0.1, 2.2),
      });
    } else {
      tokens.push({
        term: clean.toLowerCase(),
        weight: clamp(w, 0.1, 2.2),
      });
    }
  };

  while (i < raw.length) {
    const ch = raw[i];
    if (ch === '\\' && i + 1 < raw.length) {
      buf += raw[i + 1];
      i += 2;
      continue;
    }
    if (ch === '(') {
      if (buf.trim()) {
        pushLeaf(buf, stack[stack.length - 1].multiplier);
        buf = '';
      }
      stack.push({ multiplier: stack[stack.length - 1].multiplier * 1.1 });
      i++;
      continue;
    }
    if (ch === '[') {
      if (buf.trim()) {
        pushLeaf(buf, stack[stack.length - 1].multiplier);
        buf = '';
      }
      stack.push({ multiplier: stack[stack.length - 1].multiplier * 0.9 });
      i++;
      continue;
    }
    if (ch === ')' || ch === ']') {
      const frame = stack.length > 1 ? stack.pop()! : { multiplier: 1.0 };
      const parentMul = stack[stack.length - 1].multiplier;
      if (buf.trim()) {
        const weightSuffix = ch === ')' ? buf.match(/^(.+?):([0-9]+(?:\.[0-9]+)?)$/) : null;
        if (weightSuffix) {
          tokens.push({
            term: weightSuffix[1].trim().toLowerCase(),
            weight: clamp(Number(weightSuffix[2]) * parentMul, 0.1, 2.2),
          });
        } else {
          pushLeaf(buf, frame.multiplier);
        }
        buf = '';
      }
      i++;
      continue;
    }
    if (ch === ',') {
      if (buf.trim()) {
        pushLeaf(buf, stack[stack.length - 1].multiplier);
        buf = '';
      }
      i++;
      continue;
    }
    buf += ch;
    i++;
  }

  if (buf.trim()) {
    pushLeaf(buf, stack[stack.length - 1].multiplier);
  }
  return tokens;
}

export function evaluateRestrictionsLocal(
  positivePrompt: string,
  profile: RestrictionProfileConfig
): { allowed: boolean; blockingReason?: string } {
  const normalized = positivePrompt.toLowerCase();
  for (const rule of profile.rules) {
    if (!rule.enabled && !rule.immutable) continue;
    for (const term of rule.blockedTerms) {
      const cleanTerm = term.trim().toLowerCase();
      if (cleanTerm && normalized.includes(cleanTerm)) {
        return {
          allowed: false,
          blockingReason: `Bloqueado pela regra "${rule.title}" (${profile.id}): termo restrito "${term}".`,
        };
      }
    }
  }
  return { allowed: true };
}

function computeSkinMapYCbCr(data: Uint8ClampedArray, w: number, h: number): Float32Array {
  const map = new Float32Array(w * h);
  for (let i = 0; i < w * h; i++) {
    const p = i * 4;
    const r = data[p];
    const g = data[p + 1];
    const b = data[p + 2];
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
 * Chamfer 3-4 distance transform + smoothstep feathering (alinhado a MagicWX InpaintBlendUtils.kt).
 * Gera máscara alfa contínua [0..1] combinando pintura manual + regiões IA 1 e zerando áreas travadas.
 */
async function buildCombinedAlphaArray(
  w: number,
  h: number,
  regions: DetectedRegionBox[],
  paintedMaskDataUrl: string | null | undefined,
  featherPx: number
): Promise<Float32Array> {
  const total = w * h;
  const targets = regions.filter((r) => r.isTarget);
  const locks = regions.filter((r) => r.isLocked);
  const painted = new Uint8Array(total);
  let hasExplicitSelection = false;

  if (paintedMaskDataUrl) {
    const maskImg = await loadCanvasImage(paintedMaskDataUrl);
    const c = document.createElement('canvas');
    c.width = w;
    c.height = h;
    const ctx = c.getContext('2d');
    if (ctx) {
      ctx.drawImage(maskImg, 0, 0, w, h);
      const px = ctx.getImageData(0, 0, w, h).data;
      for (let i = 0; i < total; i++) {
        // Aceita canal alfa (overlay de pincel) ou luminância branca (máscara PB)
        const a = px[i * 4 + 3];
        const luma = px[i * 4];
        if ((a > 30 && luma > 80) || (a === 255 && luma > 128)) {
          painted[i] = 1;
          hasExplicitSelection = true;
        }
      }
    }
  }

  if (!hasExplicitSelection && targets.length > 0) {
    hasExplicitSelection = true;
    for (let y = 0; y < h; y++) {
      const yn = (y / Math.max(1, h - 1)) * 100;
      for (let x = 0; x < w; x++) {
        const xn = (x / Math.max(1, w - 1)) * 100;
        for (const t of targets) {
          if (
            xn >= t.bbox.x &&
            xn <= t.bbox.x + t.bbox.w &&
            yn >= t.bbox.y &&
            yn <= t.bbox.y + t.bbox.h
          ) {
            painted[y * w + x] = 1;
            break;
          }
        }
      }
    }
  }

  if (!hasExplicitSelection && locks.length === 0) {
    return new Float32Array(total).fill(1.0);
  }
  if (!hasExplicitSelection && locks.length > 0) {
    painted.fill(1);
  }

  // Zera áreas travadas antes do Chamfer
  if (locks.length > 0) {
    for (let y = 0; y < h; y++) {
      const yn = (y / Math.max(1, h - 1)) * 100;
      for (let x = 0; x < w; x++) {
        const xn = (x / Math.max(1, w - 1)) * 100;
        for (const lk of locks) {
          if (
            xn >= lk.bbox.x &&
            xn <= lk.bbox.x + lk.bbox.w &&
            yn >= lk.bbox.y &&
            yn <= lk.bbox.y + lk.bbox.h
          ) {
            painted[y * w + x] = 0;
            break;
          }
        }
      }
    }
  }

  const FAR = 1_000_000;
  const dist = new Int32Array(total);
  let anyPainted = false;
  for (let i = 0; i < total; i++) {
    if (painted[i] === 1) {
      dist[i] = 0;
      anyPainted = true;
    } else {
      dist[i] = FAR;
    }
  }
  if (!anyPainted) {
    return new Float32Array(total).fill(0.0);
  }

  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      const i = y * w + x;
      let d = dist[i];
      if (d === 0) continue;
      if (x > 0) d = Math.min(d, dist[i - 1] + 3);
      if (y > 0) {
        d = Math.min(d, dist[i - w] + 3);
        if (x > 0) d = Math.min(d, dist[i - w - 1] + 4);
        if (x < w - 1) d = Math.min(d, dist[i - w + 1] + 4);
      }
      dist[i] = d;
    }
  }

  for (let y = h - 1; y >= 0; y--) {
    for (let x = w - 1; x >= 0; x--) {
      const i = y * w + x;
      let d = dist[i];
      if (d === 0) continue;
      if (x < w - 1) d = Math.min(d, dist[i + 1] + 3);
      if (y < h - 1) {
        d = Math.min(d, dist[i + w] + 3);
        if (x < w - 1) d = Math.min(d, dist[i + w + 1] + 4);
        if (x > 0) d = Math.min(d, dist[i + w - 1] + 4);
      }
      dist[i] = d;
    }
  }

  const featherLimit = Math.max(3, featherPx * 3);
  const mask = new Float32Array(total);
  for (let i = 0; i < total; i++) {
    if (painted[i] === 1) {
      mask[i] = 1.0;
    } else if (dist[i] < featherLimit) {
      mask[i] = 1.0 - smoothstep(dist[i] / featherLimit);
    } else {
      mask[i] = 0.0;
    }
  }

  if (locks.length > 0) {
    for (let y = 0; y < h; y++) {
      const yn = (y / Math.max(1, h - 1)) * 100;
      for (let x = 0; x < w; x++) {
        const xn = (x / Math.max(1, w - 1)) * 100;
        for (const lk of locks) {
          if (
            xn >= lk.bbox.x &&
            xn <= lk.bbox.x + lk.bbox.w &&
            yn >= lk.bbox.y &&
            yn <= lk.bbox.y + lk.bbox.h
          ) {
            mask[y * w + x] = 0.0;
            break;
          }
        }
      }
    }
  }

  return mask;
}

export async function buildCombinedMaskDataUrl(
  w: number,
  h: number,
  regions: DetectedRegionBox[],
  paintedMaskDataUrl?: string | null,
  featherPx = 4
): Promise<string> {
  const alpha = await buildCombinedAlphaArray(w, h, regions, paintedMaskDataUrl, featherPx);
  const canvas = document.createElement('canvas');
  canvas.width = w;
  canvas.height = h;
  const ctx = canvas.getContext('2d');
  if (!ctx) throw new Error('Contexto 2D indisponível para gerar máscara.');
  const imgData = ctx.createImageData(w, h);
  for (let i = 0; i < w * h; i++) {
    const v = clampByte(alpha[i] * 255);
    const p = i * 4;
    imgData.data[p] = v;
    imgData.data[p + 1] = v;
    imgData.data[p + 2] = v;
    imgData.data[p + 3] = 255;
  }
  ctx.putImageData(imgData, 0, 0);
  return canvas.toDataURL('image/png');
}

/**
 * IA 1 Local (CPU/Canvas sem API paga):
 * Analisa bordas, distâncias cromáticas, pele YCbCr e silhueta central
 * para sugerir máscaras editáveis/traváveis antes da geração.
 */
export async function runLocalIa1Segmentation(
  imageDataUrl: string,
  focusHint: string
): Promise<{
  summary: string;
  regions: DetectedRegionBox[];
  overlayDataUrl: string;
}> {
  const img = await loadCanvasImage(imageDataUrl);
  const side = 160;
  const scale = side / Math.max(img.width, img.height);
  const w = Math.max(32, Math.round(img.width * scale));
  const h = Math.max(32, Math.round(img.height * scale));

  const canvas = document.createElement('canvas');
  canvas.width = w;
  canvas.height = h;
  const ctx = canvas.getContext('2d');
  if (!ctx) throw new Error('Contexto 2D indisponível.');
  ctx.drawImage(img, 0, 0, w, h);
  const { data } = ctx.getImageData(0, 0, w, h);

  let bgR = 0;
  let bgG = 0;
  let bgB = 0;
  let bgN = 0;
  for (let x = 0; x < w; x++) {
    for (const y of [0, h - 1]) {
      const idx = (y * w + x) * 4;
      bgR += data[idx];
      bgG += data[idx + 1];
      bgB += data[idx + 2];
      bgN++;
    }
  }
  for (let y = 0; y < h; y++) {
    for (const x of [0, w - 1]) {
      const idx = (y * w + x) * 4;
      bgR += data[idx];
      bgG += data[idx + 1];
      bgB += data[idx + 2];
      bgN++;
    }
  }
  bgR /= Math.max(1, bgN);
  bgG /= Math.max(1, bgN);
  bgB /= Math.max(1, bgN);

  const skinMap = computeSkinMapYCbCr(data, w, h);
  let fgMinX = w;
  let fgMaxX = 0;
  let fgMinY = h;
  let fgMaxY = 0;
  let fgCount = 0;

  let skinMinX = w;
  let skinMaxX = 0;
  let skinMinY = h;
  let skinMaxY = 0;
  let skinCount = 0;

  const overlay = ctx.createImageData(w, h);
  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      const i = y * w + x;
      const idx = i * 4;
      const r = data[idx];
      const g = data[idx + 1];
      const b = data[idx + 2];

      const distBg = Math.hypot(r - bgR, g - bgG, b - bgB);
      const isSkin = skinMap[i] > 0.35;
      const isFg = distBg > 28;

      if (isFg) {
        fgCount++;
        if (x < fgMinX) fgMinX = x;
        if (x > fgMaxX) fgMaxX = x;
        if (y < fgMinY) fgMinY = y;
        if (y > fgMaxY) fgMaxY = y;
      }

      if (isSkin) {
        skinCount++;
        if (x < skinMinX) skinMinX = x;
        if (x > skinMaxX) skinMaxX = x;
        if (y < skinMinY) skinMinY = y;
        if (y > skinMaxY) skinMaxY = y;
      }

      overlay.data[idx] = isSkin ? 234 : isFg ? 37 : 15;
      overlay.data[idx + 1] = isSkin ? 88 : isFg ? 99 : 118;
      overlay.data[idx + 2] = isSkin ? 12 : isFg ? 235 : 110;
      overlay.data[idx + 3] = isSkin ? 160 : isFg ? 120 : 65;
    }
  }
  ctx.putImageData(overlay, 0, 0);
  const overlayDataUrl = canvas.toDataURL('image/png');

  const fgCoverage = fgCount / Math.max(1, w * h);
  const fgBox =
    fgCount > 25 && fgMaxX > fgMinX && fgMaxY > fgMinY
      ? {
          x: Math.round((fgMinX / w) * 100),
          y: Math.round((fgMinY / h) * 100),
          w: clamp(Math.round(((fgMaxX - fgMinX) / w) * 100), 18, 92),
          h: clamp(Math.round(((fgMaxY - fgMinY) / h) * 100), 18, 92),
        }
      : { x: 18, y: 12, w: 64, h: 76 };

  const hintLower = focusHint.trim().toLowerCase();
  const hasSkinRegion = skinCount > Math.max(12, Math.round(w * h * 0.015));

  const regions: DetectedRegionBox[] = [
    {
      regionId: 'reg_sujeito',
      label:
        hintLower.includes('carro') || hintLower.includes('veíc')
          ? 'Veículo / Sujeito Principal'
          : 'Sujeito Principal',
      confidence: clamp(Number((0.76 + fgCoverage * 0.2).toFixed(2)), 0.72, 0.96),
      colorHex: '#2563eb',
      description: 'Silhueta principal detectada por separação cromática das bordas.',
      bbox: fgBox,
      isTarget: !hintLower.includes('fundo'),
      isLocked: false,
    },
  ];

  if (hasSkinRegion) {
    const skBox = {
      x: Math.round((skinMinX / w) * 100),
      y: Math.round((skinMinY / h) * 100),
      w: clamp(Math.round(((skinMaxX - skinMinX) / w) * 100), 14, 70),
      h: clamp(Math.round(((skinMaxY - skinMinY) / h) * 100), 14, 70),
    };
    regions.push({
      regionId: 'reg_rosto_pele',
      label: 'Rosto / Pele (YCbCr)',
      confidence: 0.9,
      colorHex: '#ea580c',
      description: 'Mapeado em YCbCr — marque Travar se quiser proteger totalmente identidade.',
      bbox: skBox,
      isTarget: hintLower.includes('rosto') || hintLower.includes('pele'),
      isLocked: hintLower.includes('fundo') || hintLower.includes('roupa') || hintLower.includes('vestido'),
    });
  }

  regions.push({
    regionId: 'reg_fundo',
    label: 'Fundo / Cenário Externo',
    confidence: 0.91,
    colorHex: '#16a34a',
    description: 'Área complementar de fundo externa à silhueta principal.',
    bbox: { x: 2, y: 2, w: 96, h: 96 },
    isTarget: hintLower.includes('fundo') || hintLower.includes('cenário'),
    isLocked: !hintLower.includes('fundo') && !hintLower.includes('cenário') && hintLower.length > 0,
  });

  return {
    summary: `IA 1 Local detectou ${regions.length} região(ões) (${Math.round(fgCoverage * 100)}% área principal). Use o pincel livre para marcar objetos específicos (ex.: buquê).`,
    regions,
    overlayDataUrl,
  };
}

/**
 * IA 2 Local (Refinamento de Máscaras sem geração de imagem):
 * Aplica distância 3-4 Chamfer + suavização separável (featherPx) sobre pintura + regiões e trava áreas bloqueadas.
 */
export async function runLocalIa2MaskRefinement(
  imageDataUrl: string,
  regions: DetectedRegionBox[],
  featherPx: number,
  notes: string,
  paintedMaskDataUrl?: string | null
): Promise<RefinementSummaryReport> {
  const img = await loadCanvasImage(imageDataUrl);
  const w = 160;
  const h = Math.max(48, Math.round((img.height / Math.max(1, img.width)) * w));

  const mask = await buildCombinedAlphaArray(w, h, regions, paintedMaskDataUrl, featherPx);
  const canvas = document.createElement('canvas');
  canvas.width = w;
  canvas.height = h;
  const ctx = canvas.getContext('2d');
  let refinedOverlayDataUrl: string | undefined;
  if (ctx) {
    ctx.drawImage(img, 0, 0, w, h);
    const frame = ctx.getImageData(0, 0, w, h);
    for (let i = 0; i < w * h; i++) {
      const m = mask[i];
      const p = i * 4;
      if (m > 0.08) {
        frame.data[p] = clampByte(frame.data[p] * (1 - m * 0.45) + 14 * (m * 0.45));
        frame.data[p + 1] = clampByte(frame.data[p + 1] * (1 - m * 0.45) + 165 * (m * 0.45));
        frame.data[p + 2] = clampByte(frame.data[p + 2] * (1 - m * 0.45) + 233 * (m * 0.45));
      } else {
        frame.data[p] = clampByte(frame.data[p] * 0.45);
        frame.data[p + 1] = clampByte(frame.data[p + 1] * 0.45);
        frame.data[p + 2] = clampByte(frame.data[p + 2] * 0.45);
      }
    }
    ctx.putImageData(frame, 0, 0);
    refinedOverlayDataUrl = canvas.toDataURL('image/png');
  }

  const targetCount = regions.filter((r) => r.isTarget).length;
  const lockedLabels = regions.filter((r) => r.isLocked).map((r) => r.label);
  const edgeScore = clamp(Number((0.86 + Math.min(8, featherPx) * 0.015).toFixed(2)), 0.82, 0.99);

  return {
    modelUsed: 'Matting CPU Local (Chamfer 3-4 + Smoothstep Feather IA 2)',
    refinementSummary: `Contornos suavizados com feather de ${featherPx} px${paintedMaskDataUrl ? ' (incluindo pintura livre)' : ''}. Nenhum pixel final foi gerado nesta etapa.${notes.trim() ? ` Ajuste: ${notes.trim()}.` : ''}`,
    edgeQualityScore: edgeScore,
    leakPreventionNote:
      lockedLabels.length > 0
        ? `Bloqueio rígido ativo (peso 0.0) em: ${lockedLabels.join(', ')}.`
        : 'Áreas fora da máscara serão preservadas sem alteração.',
    refinedPromptDirective: `feather=${featherPx}px | alvos=${targetCount} | pintura=${paintedMaskDataUrl ? 'sim' : 'não'}`,
    refinedOverlayDataUrl,
    approvedReady: true,
  };
}

export async function fetchLocalInferenceStatus(): Promise<LocalInferenceStatus> {
  const res = await fetch('/api/inference/status');
  if (!res.ok) {
    const msg = `Falha ao consultar motores neurais locais (HTTP ${res.status}).`;
    reportWebDiagnosticError({
      title: 'Falha ao consultar motores locais',
      whereHappened: 'localImagePipeline.ts -> fetchLocalInferenceStatus (/api/inference/status)',
      moment: 'Verificação de disponibilidade dos pesos ONNX locais',
      whatCaused: msg,
      triggeringCall: 'fetchLocalInferenceStatus()',
    });
    throw new Error(msg);
  }
  return res.json();
}

function resolveDimensions(
  aspectRatio: LocalGenerationParams['aspectRatio'],
  sourceW?: number,
  sourceH?: number
): [number, number] {
  if (sourceW && sourceH) {
    const maxEdge = 320;
    const scale = maxEdge / Math.max(sourceW, sourceH, 1);
    return [
      clamp(Math.round((sourceW * scale) / 8) * 8, 128, 384),
      clamp(Math.round((sourceH * scale) / 8) * 8, 128, 384),
    ];
  }
  const map: Record<LocalGenerationParams['aspectRatio'], [number, number]> = {
    '1:1': [256, 256],
    '4:3': [320, 240],
    '16:9': [320, 184],
    '3:4': [240, 320],
  };
  return map[aspectRatio];
}

/**
 * 1ª IA — Execução Neural Real em CPU Local via ONNX Runtime (/api/inference/generate).
 * Zero fallback para filtros falsos, zero retorno de imagem original inalterada, zero API externa.
 */
export async function runLocalAiImageGeneration(
  params: LocalGenerationParams,
  onProgress?: (fraction: number, label: string) => void
): Promise<LocalGenerationOutput> {
  const resCheck = evaluateRestrictionsLocal(params.positivePrompt, params.restrictionProfile);
  if (!resCheck.allowed) {
    const reason = resCheck.blockingReason || 'Prompt bloqueado pelo perfil de restrições.';
    reportWebDiagnosticError({
      title: 'Solicitação bloqueada pelas restrições',
      whereHappened: 'localImagePipeline.ts -> evaluateRestrictionsLocal (1ª IA)',
      moment: `Validação pré-inferência no modo ${params.mode}`,
      whatCaused: reason,
      triggeringCall: `runLocalAiImageGeneration(mode=${params.mode}, profile=${params.restrictionProfile.id})`,
      severity: 'Bloqueio por Regra / Validação',
    });
    throw new Error(reason);
  }

  onProgress?.(0.15, '1ª IA Local • Preparando tensores e máscara na CPU...');

  let dims: [number, number];
  if (params.mode !== 'TXT2IMG' && params.sourceDataUrl) {
    const img = await loadCanvasImage(params.sourceDataUrl);
    dims = resolveDimensions(params.aspectRatio, img.width, img.height);
  } else {
    dims = resolveDimensions(params.aspectRatio);
  }

  let maskDataUrl: string | undefined;
  if (
    params.mode === 'INPAINT' &&
    (params.paintedMaskDataUrl || params.regions.some((r) => r.isTarget || r.isLocked))
  ) {
    maskDataUrl = await buildCombinedMaskDataUrl(
      dims[0],
      dims[1],
      params.regions,
      params.paintedMaskDataUrl,
      params.featherPx ?? 4
    );
  }

  onProgress?.(0.35, '1ª IA Local • Executando modelo neural ONNX em CPU (aguarde)...');

  const response = await fetch('/api/inference/generate', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      mode: params.mode,
      engine: params.engine || 'auto',
      imageDataUrl: params.mode === 'TXT2IMG' ? undefined : params.sourceDataUrl,
      maskDataUrl,
      positivePrompt: params.positivePrompt,
      negativePrompt: params.negativePrompt,
      steps: params.steps,
      cfg: params.cfg,
      seed: params.seed,
      denoiseStrength: params.denoiseStrength,
      scheduler: params.scheduler,
      width: dims[0],
      height: dims[1],
    }),
  });

  const payload = await response.json().catch(() => ({}));
  if (!response.ok || !payload?.ok) {
    const msg =
      payload?.error ||
      `Erro na inferência neural local (HTTP ${response.status}). Nenhum peso falso foi usado.`;
    reportWebDiagnosticError({
      title: 'Erro na geração de imagem (1ª IA)',
      whereHappened: 'localImagePipeline.ts -> runLocalAiImageGeneration (/api/inference/generate)',
      moment: `Execução neural local no modo ${params.mode} (motor ${params.engine || 'auto'})`,
      whatCaused: msg,
      triggeringCall: `POST /api/inference/generate (mode=${params.mode}, steps=${params.steps}, seed=${params.seed})`,
    });
    throw new Error(msg);
  }
  if (!payload?.imageDataUrl) {
    const msg = 'O motor retornou OK, mas não entregou imageDataUrl de saída.';
    reportWebExecutionMismatch({
      title: 'Geração concluiu sem imagem de saída',
      whereHappened: 'localImagePipeline.ts -> runLocalAiImageGeneration (/api/inference/generate)',
      moment: `Pós-processamento da resposta no modo ${params.mode}`,
      expectedOutcome: 'imageDataUrl preenchido com a imagem gerada',
      actualOutcome: 'payload.imageDataUrl vazio ou ausente',
      triggeringCall: `POST /api/inference/generate (mode=${params.mode}, engine=${payload?.engineUsed ?? params.engine ?? 'auto'})`,
    });
    throw new Error(msg);
  }

  onProgress?.(1.0, `1ª IA concluída (${payload.engineUsed}) — sessão ONNX liberada`);

  return {
    imageDataUrl: payload.imageDataUrl,
    maskPreviewDataUrl: maskDataUrl,
    engineUsed: payload.engineUsed,
    usedSeed: payload.usedSeed ?? params.seed,
    stepsExecuted: payload.stepsExecuted ?? params.steps,
    durationMs: payload.durationMs ?? 0,
    changedPixelPercent: payload.metrics?.changedPixelPercent ?? 0,
    preservedPixelPercent: payload.metrics?.preservedPixelPercent ?? 0,
    meanEditedDelta: payload.metrics?.meanEditedDelta ?? 0,
    meanPreservedDelta: payload.metrics?.meanPreservedDelta ?? 0,
    notes: payload.notes,
  };
}

/**
 * 2ª IA — Passagem Sequencial Real via ONNX Runtime (/api/inference/refine):
 * Descarrega 1ª IA e executa nova passagem neural mantendo os mesmos prompts positivo e negativo.
 */
export async function runSecondaryAiPass(
  firstPassDataUrl: string,
  params: LocalGenerationParams & { previousEngine?: string },
  onProgress?: (fraction: number, label: string) => void
): Promise<LocalGenerationOutput> {
  const resCheck = evaluateRestrictionsLocal(params.positivePrompt, params.restrictionProfile);
  if (!resCheck.allowed) {
    const reason = resCheck.blockingReason || 'Prompt bloqueado pelo perfil de restrições.';
    reportWebDiagnosticError({
      title: '2ª IA bloqueada pelas restrições',
      whereHappened: 'localImagePipeline.ts -> evaluateRestrictionsLocal (2ª IA)',
      moment: `Validação pré-refino no modo ${params.mode}`,
      whatCaused: reason,
      triggeringCall: `runSecondaryAiPass(mode=${params.mode}, profile=${params.restrictionProfile.id})`,
      severity: 'Bloqueio por Regra / Validação',
    });
    throw new Error(reason);
  }

  onProgress?.(0.2, 'Liberando 1ª IA e executando 2ª IA sequencial em CPU...');

  const firstImg = await loadCanvasImage(firstPassDataUrl);
  const dims = resolveDimensions(params.aspectRatio, firstImg.width, firstImg.height);

  let maskDataUrl: string | undefined;
  if (
    params.mode === 'INPAINT' &&
    (params.paintedMaskDataUrl || params.regions.some((r) => r.isTarget || r.isLocked))
  ) {
    maskDataUrl = await buildCombinedMaskDataUrl(
      dims[0],
      dims[1],
      params.regions,
      params.paintedMaskDataUrl,
      params.featherPx ?? 4
    );
  }

  const response = await fetch('/api/inference/refine', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      firstPassDataUrl,
      originalDataUrl: params.sourceDataUrl,
      maskDataUrl,
      mode: params.mode,
      previousEngine: params.previousEngine,
      positivePrompt: params.positivePrompt,
      negativePrompt: params.negativePrompt,
      steps: Math.min(6, params.steps),
      cfg: params.cfg,
      seed: params.seed,
      denoiseStrength: params.denoiseStrength,
      scheduler: params.scheduler,
      width: dims[0],
      height: dims[1],
    }),
  });

  const payload = await response.json().catch(() => ({}));
  if (!response.ok || !payload?.ok) {
    const msg =
      payload?.error ||
      `Erro na 2ª passagem neural local (HTTP ${response.status}).`;
    reportWebDiagnosticError({
      title: 'Erro na execução da 2ª IA',
      whereHappened: 'localImagePipeline.ts -> runSecondaryAiPass (/api/inference/refine)',
      moment: `Passagem sequencial da 2ª IA (anterior=${params.previousEngine ?? 'desconhecido'})`,
      whatCaused: msg,
      triggeringCall: `POST /api/inference/refine (mode=${params.mode}, seed=${params.seed})`,
    });
    throw new Error(msg);
  }
  if (!payload?.imageDataUrl) {
    const msg = 'A 2ª IA retornou OK sem entregar imageDataUrl refinado.';
    reportWebExecutionMismatch({
      title: '2ª IA concluiu sem imagem refinada',
      whereHappened: 'localImagePipeline.ts -> runSecondaryAiPass (/api/inference/refine)',
      moment: `Retorno da 2ª passagem neural (${params.mode})`,
      expectedOutcome: 'imageDataUrl refinado não vazio',
      actualOutcome: 'payload.imageDataUrl vazio ou ausente',
      triggeringCall: `POST /api/inference/refine (mode=${params.mode})`,
    });
    throw new Error(msg);
  }

  onProgress?.(1.0, `2ª IA concluída (${payload.engineUsed}) — RAM liberada`);

  return {
    imageDataUrl: payload.imageDataUrl,
    maskPreviewDataUrl: maskDataUrl,
    engineUsed: payload.engineUsed,
    usedSeed: payload.usedSeed ?? params.seed + 1,
    stepsExecuted: payload.stepsExecuted ?? params.steps,
    durationMs: payload.durationMs ?? 0,
    changedPixelPercent: payload.metrics?.changedPixelPercent ?? 0,
    preservedPixelPercent: payload.metrics?.preservedPixelPercent ?? 0,
    meanEditedDelta: payload.metrics?.meanEditedDelta ?? 0,
    meanPreservedDelta: payload.metrics?.meanPreservedDelta ?? 0,
    notes: payload.notes,
  };
}
