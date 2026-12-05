import {
  DetectedRegionBox,
  RefinementSummaryReport,
  RestrictionProfileConfig,
  SelectionApprovalMetadata,
} from '../components/PhonePreviewTypes';
import { reportWebDiagnosticError, reportWebExecutionMismatch } from './diagnosticsBus';
import {
  safeEvaluateGenerationRestrictions,
} from './restrictions/generationRestrictionsEngine';
import {
  MaskRestrictionStage,
  safeEvaluateMaskRestrictions,
} from './restrictions/maskRestrictionsEngine';

import {
  AiEngineCategory,
  ConcreteAiEngineId,
  InferenceEngineId,
  REGISTERED_AI_ENGINES,
} from './aiModelsRegistry';

export type { AiEngineCategory, ConcreteAiEngineId, InferenceEngineId };
export { REGISTERED_AI_ENGINES };

export interface ParsedWeightedToken {
  term: string;
  weight: number;
}

export interface LocalEngineStatusInfo {
  id: ConcreteAiEngineId;
  name: string;
  definition: string;
  category: AiEngineCategory;
  shortDescription: string;
  sourceRepo: string;
  hasBuiltInSafetyChecker: false;
  available: boolean;
  dedicatedWeightsReady: boolean;
  executionModeLabel: string;
  approxDownloadLabel: string;
  supportedModes: Array<'TXT2IMG' | 'IMG2IMG' | 'INPAINT'>;
  directory: string;
  requiredFiles: string[];
  missingFiles: string[];
}

export interface LocalSegmentationEngineStatusInfo {
  id: 'u2net_human_seg';
  name: string;
  available: boolean;
  directory: string;
  requiredFiles: string[];
  missingFiles: string[];
}

export interface LocalInferenceStatus {
  requiresPaidApi: false;
  offlineCpuExecution: true;
  engines: LocalEngineStatusInfo[];
  segmentationEngines?: LocalSegmentationEngineStatusInfo[];
  anyReady: boolean;
}

export interface LocalGenerationParams {
  mode: 'INPAINT' | 'IMG2IMG' | 'TXT2IMG';
  engine?: InferenceEngineId;
  sourceDataUrl?: string;
  paintedMaskDataUrl?: string | null;
  refinedMaskDataUrl?: string | null;
  isSelectionApproved?: boolean;
  selectionApprovalMeta?: SelectionApprovalMetadata | null;
  expectedImageFingerprint?: string;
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
  engineUsed: ConcreteAiEngineId;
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

/**
 * Resultado consolidado das verificações exclusivas pelos Módulos 1 e 2.
 * Para que serve: garantir que apenas os Módulos 1 e 2 decidam bloqueios no fluxo Web
 * e que falhas internas continuem com registro em relatório técnico.
 */
export interface ExclusiveRestrictionGateResult {
  allowed: boolean;
  blockedByModule?: string;
  blockingReason?: string;
  triggeredRuleId?: string;
  warnings: string[];
  failureSummaryReport: string;
  hasInternalFailures: boolean;
}

/**
 * Registra falhas internas ou não resposta dos módulos sem interromper a operação.
 * Para que serve: cumprir a política de resiliência com relatório técnico.
 */
function reportNonBlockingRestrictionFailure(
  whereHappened: string,
  moment: string,
  reportText: string,
  triggeringCall: string
): void {
  if (!reportText.trim()) return;
  reportWebDiagnosticError({
    title: 'Relatório de falha interna em verificação de segurança (operação mantida)',
    whereHappened,
    moment,
    whatCaused: reportText,
    triggeringCall,
    severity: 'Falha Silenciosa / Não Executado',
  });
}

/**
 * Portão unificado exclusivo do cliente Web: consulta o avaliador ao vivo no servidor
 * (sincronizado com edições da Central de Controle) e, se o servidor não responder,
 * executa os Módulos 1 e 2 locais registrando a falha de comunicação no relatório.
 */
export async function evaluateRestrictionsExclusive(input: {
  runGenerationCheck: boolean;
  runMaskCheck: boolean;
  mode: 'TXT2IMG' | 'IMG2IMG' | 'INPAINT';
  stage?: MaskRestrictionStage;
  positivePrompt?: string;
  negativePrompt?: string;
  weightedSegments?: string[];
  steps?: number;
  cfg?: number;
  denoiseStrength?: number;
  width?: number;
  height?: number;
  isSecondAiPass?: boolean;
  hasSourceImage?: boolean;
  regions?: DetectedRegionBox[];
  hasPaintedMask?: boolean;
  hasRefinedMask?: boolean;
  hasMaskPreview?: boolean;
  isSelectionApproved?: boolean;
  selectionApprovalMeta?: SelectionApprovalMetadata | null;
  expectedImageFingerprint?: string;
  manualOperation?: 'brush_add' | 'erase' | 'lock' | 'unlock' | 'clear';
  manualRegionId?: string;
  notes?: string;
  restrictionProfile?: RestrictionProfileConfig | null;
}): Promise<ExclusiveRestrictionGateResult> {
  // 1. Consulta o avaliador dinâmico no servidor para refletir edições salvas na Central
  try {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 3500);
    const resp = await fetch('/api/restrictions-control/evaluate', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      signal: controller.signal,
      body: JSON.stringify({
        runGenerationCheck: input.runGenerationCheck,
        runMaskCheck: input.runMaskCheck,
        mode: input.mode,
        stage: input.stage,
        positivePrompt: input.positivePrompt || '',
        negativePrompt: input.negativePrompt || '',
        steps: input.steps,
        cfg: input.cfg,
        denoiseStrength: input.denoiseStrength,
        width: input.width,
        height: input.height,
        isSecondAiPass: Boolean(input.isSecondAiPass),
        hasSourceImage: input.hasSourceImage ?? true,
        regions: input.regions ?? [],
        hasPaintedMask: Boolean(input.hasPaintedMask),
        hasRefinedMask: Boolean(input.hasRefinedMask),
        hasMaskPreview: Boolean(input.hasMaskPreview),
        isSelectionApproved: Boolean(input.isSelectionApproved),
        selectionApprovalMeta: input.selectionApprovalMeta ?? null,
        expectedImageFingerprint: input.expectedImageFingerprint,
        manualOperation: input.manualOperation,
        manualRegionId: input.manualRegionId,
        notes: input.notes || '',
        restrictionProfile: input.restrictionProfile ?? null,
      }),
    });
    clearTimeout(timer);
    if (resp.ok) {
      const serverGate = await resp.json();
      if (serverGate?.failureSummaryReport) {
        reportNonBlockingRestrictionFailure(
          'localImagePipeline.ts -> /api/restrictions-control/evaluate',
          `Avaliação remota de restrições (${input.stage || input.mode})`,
          String(serverGate.failureSummaryReport),
          `evaluateRestrictionsExclusive(mode=${input.mode}, stage=${input.stage || 'auto'})`
        );
      }
      return {
        allowed: Boolean(serverGate?.allowed),
        blockedByModule: serverGate?.blockedByModule,
        blockingReason: serverGate?.blockingReason,
        triggeredRuleId: serverGate?.triggeredRuleId,
        warnings: Array.isArray(serverGate?.warnings) ? serverGate.warnings : [],
        failureSummaryReport: String(serverGate?.failureSummaryReport || ''),
        hasInternalFailures: Boolean(serverGate?.hasInternalFailures),
      };
    }
  } catch (err) {
    // Se o servidor não responder, registra em relatório e avalia pelos Módulos 1 e 2 locais
    const errMsg = err instanceof Error ? err.message : 'Servidor de avaliação não respondeu.';
    reportNonBlockingRestrictionFailure(
      'localImagePipeline.ts -> evaluateRestrictionsExclusive',
      `Fallback local após falha de resposta do servidor (${input.stage || input.mode})`,
      `[Avaliador Servidor Indisponível] ${errMsg} — executando módulos locais sem interromper fluxo.`,
      `POST /api/restrictions-control/evaluate (mode=${input.mode})`
    );
  }

  // 2. Fallback local direto usando exclusivamente Módulo 2 e Módulo 1
  const warnings: string[] = [];
  const reports: string[] = [];
  let hasInternalFailures = false;

  if (input.runMaskCheck) {
    const maskEval = safeEvaluateMaskRestrictions({
      stage: input.stage || 'PRE_INPAINT_OR_GENERATION',
      mode: input.mode,
      hasSourceImage: input.hasSourceImage ?? true,
      regions: (input.regions ?? []).map((r) => ({
        regionId: r.regionId,
        label: r.label,
        description: r.description,
        isTarget: r.isTarget,
        isLocked: r.isLocked,
      })),
      hasPaintedMask: Boolean(input.hasPaintedMask),
      hasRefinedMask: Boolean(input.hasRefinedMask),
      hasMaskPreview: Boolean(input.hasMaskPreview),
      isSelectionApproved: Boolean(input.isSelectionApproved),
      selectionApprovalMeta: input.selectionApprovalMeta ?? null,
      expectedImageFingerprint: input.expectedImageFingerprint,
      promptPositive: input.positivePrompt || '',
      promptNegative: input.negativePrompt || '',
      manualOperation: input.manualOperation,
      manualRegionId: input.manualRegionId,
      notes: input.notes || '',
      activeProfile: input.restrictionProfile ?? null,
    });
    warnings.push(...maskEval.warnings);
    if (maskEval.hasInternalFailures && maskEval.failureSummaryReport) {
      hasInternalFailures = true;
      reports.push(maskEval.failureSummaryReport);
    }
    if (!maskEval.allowed) {
      return {
        allowed: false,
        blockedByModule: maskEval.moduleId,
        blockingReason: maskEval.blockingReason,
        triggeredRuleId: maskEval.triggeredRuleId,
        warnings,
        failureSummaryReport: reports.join('\n\n'),
        hasInternalFailures,
      };
    }
  }

  if (input.runGenerationCheck) {
    const genEval = safeEvaluateGenerationRestrictions({
      mode: input.mode,
      positivePrompt: input.positivePrompt || '',
      negativePrompt: input.negativePrompt || '',
      weightedSegments: input.weightedSegments,
      steps: input.steps,
      cfg: input.cfg,
      denoiseStrength: input.denoiseStrength,
      width: input.width,
      height: input.height,
      isSecondAiPass: Boolean(input.isSecondAiPass),
      contextNote: input.notes || '',
      activeProfile: input.restrictionProfile ?? null,
    });
    warnings.push(...genEval.warnings);
    if (genEval.hasInternalFailures && genEval.failureSummaryReport) {
      hasInternalFailures = true;
      reports.push(genEval.failureSummaryReport);
    }
    if (!genEval.allowed) {
      return {
        allowed: false,
        blockedByModule: genEval.moduleId,
        blockingReason: genEval.blockingReason,
        triggeredRuleId: genEval.triggeredRuleId,
        warnings,
        failureSummaryReport: reports.join('\n\n'),
        hasInternalFailures,
      };
    }
  }

  const combinedReport = reports.join('\n\n');
  if (hasInternalFailures && combinedReport) {
    reportNonBlockingRestrictionFailure(
      'localImagePipeline.ts -> evaluateRestrictionsExclusive (módulos locais)',
      `Sub-verificação apresentou falha interna (${input.stage || input.mode})`,
      combinedReport,
      `evaluateRestrictionsExclusive(mode=${input.mode}, stage=${input.stage || 'auto'})`
    );
  }

  return {
    allowed: true,
    warnings,
    failureSummaryReport: combinedReport,
    hasInternalFailures,
  };
}

/**
 * Atalho específico do Módulo 2 para validar ações de Seleção, Pincel, Refinamento IA 2 e Selo.
 * Para que serve: impedir qualquer edição manual/máscara bloqueada exclusivamente pelo Módulo 2.
 */
export async function evaluateMaskStageExclusive(input: {
  stage: MaskRestrictionStage;
  mode?: 'TXT2IMG' | 'IMG2IMG' | 'INPAINT';
  hasSourceImage: boolean;
  regions?: DetectedRegionBox[];
  hasPaintedMask?: boolean;
  hasRefinedMask?: boolean;
  isSelectionApproved?: boolean;
  selectionApprovalMeta?: SelectionApprovalMetadata | null;
  expectedImageFingerprint?: string;
  positivePrompt?: string;
  negativePrompt?: string;
  manualOperation?: 'brush_add' | 'erase' | 'lock' | 'unlock' | 'clear';
  manualRegionId?: string;
  notes?: string;
  restrictionProfile?: RestrictionProfileConfig | null;
}): Promise<ExclusiveRestrictionGateResult> {
  return evaluateRestrictionsExclusive({
    runGenerationCheck: false,
    runMaskCheck: true,
    mode: input.mode ?? 'INPAINT',
    stage: input.stage,
    hasSourceImage: input.hasSourceImage,
    regions: input.regions,
    hasPaintedMask: input.hasPaintedMask,
    hasRefinedMask: input.hasRefinedMask,
    hasMaskPreview: Boolean(input.hasPaintedMask || input.hasRefinedMask),
    isSelectionApproved: input.isSelectionApproved,
    selectionApprovalMeta: input.selectionApprovalMeta,
    expectedImageFingerprint: input.expectedImageFingerprint,
    positivePrompt: input.positivePrompt,
    negativePrompt: input.negativePrompt,
    manualOperation: input.manualOperation,
    manualRegionId: input.manualRegionId,
    notes: input.notes,
    restrictionProfile: input.restrictionProfile,
  });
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

async function rasterizeRegionMask(
  region: DetectedRegionBox,
  w: number,
  h: number
): Promise<Float32Array> {
  const total = w * h;
  const out = new Float32Array(total);
  if (region.maskDataUrl) {
    const img = await loadCanvasImage(region.maskDataUrl);
    const c = document.createElement('canvas');
    c.width = w;
    c.height = h;
    const ctx = c.getContext('2d');
    if (ctx) {
      ctx.drawImage(img, 0, 0, w, h);
      const px = ctx.getImageData(0, 0, w, h).data;
      for (let i = 0; i < total; i++) {
        out[i] = px[i * 4] / 255.0;
      }
      return out;
    }
  }
  for (let y = 0; y < h; y++) {
    const yn = (y / Math.max(1, h - 1)) * 100;
    for (let x = 0; x < w; x++) {
      const xn = (x / Math.max(1, w - 1)) * 100;
      if (
        xn >= region.bbox.x &&
        xn <= region.bbox.x + region.bbox.w &&
        yn >= region.bbox.y &&
        yn <= region.bbox.y + region.bbox.h
      ) {
        out[y * w + x] = 1.0;
      }
    }
  }
  return out;
}

function encodeAlphaArrayToPngDataUrl(
  alpha: Float32Array,
  w: number,
  h: number
): string {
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

function applyCloseHolesBinary(mask: Uint8Array, w: number, h: number): Uint8Array {
  const out = Uint8Array.from(mask);
  for (let y = 1; y < h - 1; y++) {
    for (let x = 1; x < w - 1; x++) {
      const i = y * w + x;
      if (mask[i] === 0) {
        let count = 0;
        for (let dy = -1; dy <= 1; dy++) {
          for (let dx = -1; dx <= 1; dx++) {
            if (dx === 0 && dy === 0) continue;
            if (mask[(y + dy) * w + (x + dx)] === 1) count++;
          }
        }
        if (count >= 6) out[i] = 1;
      }
    }
  }
  return out;
}

/**
 * Chamfer 3-4 distance transform + smoothstep feathering (alinhado a MagicWX InpaintBlendUtils.kt).
 * Gera máscara alfa contínua [0..1] combinando pintura manual + máscaras pixeladas IA 1 e zerando áreas travadas.
 */
async function buildCombinedAlphaArray(
  w: number,
  h: number,
  regions: DetectedRegionBox[],
  paintedMaskDataUrl: string | null | undefined,
  featherPx: number,
  options?: { closeHoles?: boolean; refinedMaskDataUrl?: string | null }
): Promise<{ alpha: Float32Array; lockedAlpha: Float32Array; leakPreventedPixels: number }> {
  const total = w * h;
  const targets = regions.filter((r) => r.isTarget && !r.isLocked);
  const locks = regions.filter((r) => r.isLocked);

  const lockedAlpha = new Float32Array(total);
  for (const lk of locks) {
    const lkArr = await rasterizeRegionMask(lk, w, h);
    for (let i = 0; i < total; i++) {
      if (lkArr[i] > lockedAlpha[i]) lockedAlpha[i] = lkArr[i];
    }
  }

  // Se já existe máscara refinada validada pela IA 2 e não estamos recalculando do zero,
  // aplicamos apenas a subtração garantida das regiões bloqueadas.
  if (options?.refinedMaskDataUrl) {
    const refImg = await loadCanvasImage(options.refinedMaskDataUrl);
    const c = document.createElement('canvas');
    c.width = w;
    c.height = h;
    const ctx = c.getContext('2d');
    if (ctx) {
      ctx.drawImage(refImg, 0, 0, w, h);
      const px = ctx.getImageData(0, 0, w, h).data;
      const alpha = new Float32Array(total);
      let leakPreventedPixels = 0;
      for (let i = 0; i < total; i++) {
        let v = px[i * 4] / 255.0;
        if (lockedAlpha[i] >= 0.35) {
          if (v > 0.02) leakPreventedPixels++;
          v = 0.0;
        }
        alpha[i] = v;
      }
      return { alpha, lockedAlpha, leakPreventedPixels };
    }
  }

  let painted: Uint8Array = new Uint8Array(total);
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

  if (targets.length > 0) {
    for (const t of targets) {
      const tArr = await rasterizeRegionMask(t, w, h);
      for (let i = 0; i < total; i++) {
        if (tArr[i] >= 0.45) {
          painted[i] = 1;
          hasExplicitSelection = true;
        }
      }
    }
  }

  if (!hasExplicitSelection && locks.length === 0) {
    return {
      alpha: new Float32Array(total).fill(1.0),
      lockedAlpha,
      leakPreventedPixels: 0,
    };
  }
  if (!hasExplicitSelection && locks.length > 0) {
    painted.fill(1);
  }

  if (options?.closeHoles) {
    painted = applyCloseHolesBinary(painted, w, h);
  }

  let leakPreventedPixels = 0;
  // Zera áreas travadas antes do Chamfer
  if (locks.length > 0) {
    for (let i = 0; i < total; i++) {
      if (lockedAlpha[i] >= 0.35) {
        if (painted[i] === 1) leakPreventedPixels++;
        painted[i] = 0;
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
    return {
      alpha: new Float32Array(total).fill(0.0),
      lockedAlpha,
      leakPreventedPixels,
    };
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

  const featherLimit = Math.max(0, featherPx * 3);
  const mask = new Float32Array(total);
  for (let i = 0; i < total; i++) {
    if (painted[i] === 1) {
      mask[i] = 1.0;
    } else if (featherLimit > 0 && dist[i] < featherLimit) {
      mask[i] = 1.0 - smoothstep(dist[i] / featherLimit);
    } else {
      mask[i] = 0.0;
    }
  }

  if (locks.length > 0) {
    for (let i = 0; i < total; i++) {
      if (lockedAlpha[i] >= 0.35) {
        if (mask[i] > 0.02 && painted[i] === 0) leakPreventedPixels++;
        mask[i] = 0.0;
      }
    }
  }

  return { alpha: mask, lockedAlpha, leakPreventedPixels };
}

export async function buildCombinedMaskDataUrl(
  w: number,
  h: number,
  regions: DetectedRegionBox[],
  paintedMaskDataUrl?: string | null,
  featherPx = 4,
  refinedMaskDataUrl?: string | null
): Promise<string> {
  const { alpha } = await buildCombinedAlphaArray(w, h, regions, paintedMaskDataUrl, featherPx, {
    refinedMaskDataUrl,
  });
  return encodeAlphaArrayToPngDataUrl(alpha, w, h);
}

/**
 * IA 1 (Neural U2-Net ONNX CPU quando instalado; caso contrário fallback heurístico explícito).
 * Gera máscaras pixeladas reais por região (maskDataUrl) após validação exclusiva do Módulo 2.
 */
export async function runLocalIa1Segmentation(
  imageDataUrl: string,
  focusHint: string,
  options?: {
    positivePrompt?: string;
    negativePrompt?: string;
    restrictionProfile?: RestrictionProfileConfig | null;
  }
): Promise<{
  summary: string;
  regions: DetectedRegionBox[];
  overlayDataUrl: string;
  isNeuralModelActive: boolean;
  engineUsed: string;
  missingFiles?: string[];
}> {
  const gate = await evaluateMaskStageExclusive({
    stage: 'IA1_SEGMENTATION',
    mode: 'INPAINT',
    hasSourceImage: Boolean(imageDataUrl),
    positivePrompt: options?.positivePrompt || '',
    negativePrompt: options?.negativePrompt || '',
    notes: focusHint,
    restrictionProfile: options?.restrictionProfile ?? null,
  });
  if (!gate.allowed) {
    const reason =
      gate.blockingReason || 'Segmentação IA 1 bloqueada pelo Motor de Máscaras (Módulo 2).';
    reportWebDiagnosticError({
      title: 'IA 1 bloqueada pelo Motor de Máscaras',
      whereHappened: 'localImagePipeline.ts -> evaluateMaskStageExclusive (IA1_SEGMENTATION)',
      moment: 'Validação pré-segmentação no Módulo 2',
      whatCaused: reason,
      triggeringCall: `runLocalIa1Segmentation(focusHint="${focusHint}")`,
      severity: 'Bloqueio por Regra / Validação',
    });
    throw new Error(reason);
  }

  let serverGateRejectedError: Error | null = null;
  try {
    const res = await fetch('/api/inference/segment', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        imageDataUrl,
        focusHint,
        positivePrompt: options?.positivePrompt || '',
        negativePrompt: options?.negativePrompt || '',
        restrictionProfile: options?.restrictionProfile ?? null,
      }),
    });
    const payload = await res.json().catch(() => ({}));
    if (res.status === 422 || payload?.blockedByModule) {
      const reason =
        payload?.error || 'Segmentação IA 1 bloqueada pelo Motor de Máscaras (Módulo 2).';
      reportWebDiagnosticError({
        title: 'IA 1 bloqueada pelo Motor de Máscaras',
        whereHappened: 'localImagePipeline.ts -> /api/inference/segment',
        moment: 'Portão do Módulo 2 no servidor para segmentação IA 1',
        whatCaused: reason,
        triggeringCall: `POST /api/inference/segment (rule=${payload?.triggeredRuleId || 'm2'})`,
        severity: 'Bloqueio por Regra / Validação',
      });
      serverGateRejectedError = new Error(reason);
    } else if (res.ok) {
      if (payload?.restrictionFailureReport) {
        reportNonBlockingRestrictionFailure(
          'localImagePipeline.ts -> /api/inference/segment',
          'Relatório de falha interna durante verificação da IA 1',
          String(payload.restrictionFailureReport),
          'POST /api/inference/segment'
        );
      }
      if (payload?.isNeuralModelActive && Array.isArray(payload.regions)) {
        return {
          summary: payload.summary,
          regions: payload.regions,
          overlayDataUrl: payload.overlayDataUrl,
          isNeuralModelActive: true,
          engineUsed: payload.engineUsed || 'u2net_human_seg',
        };
      }
      // Se peso ONNX estiver ausente, cai honestamente para fallback heurístico local e carrega aviso
      const fallback = await runHeuristicCpuSegmentation(imageDataUrl, focusHint);
      return {
        ...fallback,
        missingFiles: Array.isArray(payload?.missingFiles)
          ? payload.missingFiles
          : ['local_models/u2net_human_seg/u2net_human_seg.onnx'],
      };
    }
  } catch {
    // Se servidor offline/indisponível, executa fallback CPU transparente após aprovação do Módulo 2
  }

  if (serverGateRejectedError) {
    throw serverGateRejectedError;
  }

  return runHeuristicCpuSegmentation(imageDataUrl, focusHint);
}

async function runHeuristicCpuSegmentation(
  imageDataUrl: string,
  focusHint: string
): Promise<{
  summary: string;
  regions: DetectedRegionBox[];
  overlayDataUrl: string;
  isNeuralModelActive: boolean;
  engineUsed: string;
  missingFiles?: string[];
}> {
  const img = await loadCanvasImage(imageDataUrl);
  const side = 160;
  const scale = side / Math.max(img.width, img.height);
  const w = Math.max(32, Math.round(img.width * scale));
  const h = Math.max(32, Math.round(img.height * scale));
  const total = w * h;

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
  const fgAlpha = new Float32Array(total);
  const skinAlpha = new Float32Array(total);
  const bgAlpha = new Float32Array(total);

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

      fgAlpha[i] = isFg ? 1.0 : 0.0;
      bgAlpha[i] = isFg ? 0.0 : 1.0;
      skinAlpha[i] = isSkin ? 1.0 : 0.0;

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

  const fgCoverage = fgCount / Math.max(1, total);
  const fgBox =
    fgCount > 25 && fgMaxX > fgMinX && fgMaxY > fgMinY
      ? {
          x: Math.round((fgMinX / w) * 100),
          y: Math.round((fgMinY / h) * 100),
          w: clamp(Math.round(((fgMaxX - fgMinX) / w) * 100), 12, 95),
          h: clamp(Math.round(((fgMaxY - fgMinY) / h) * 100), 12, 95),
        }
      : { x: 18, y: 12, w: 64, h: 76 };

  const hintLower = focusHint.trim().toLowerCase();
  const hasSkinRegion = skinCount > Math.max(12, Math.round(total * 0.015));

  const fgMaskDataUrl = encodeAlphaArrayToPngDataUrl(fgAlpha, w, h);
  const bgMaskDataUrl = encodeAlphaArrayToPngDataUrl(bgAlpha, w, h);

  const regions: DetectedRegionBox[] = [
    {
      regionId: 'reg_sujeito',
      label:
        hintLower.includes('carro') || hintLower.includes('veíc')
          ? 'Veículo / Sujeito Principal (Heurístico)'
          : 'Sujeito Principal (Heurístico)',
      confidence: clamp(Number((0.72 + fgCoverage * 0.16).toFixed(2)), 0.65, 0.89),
      colorHex: '#2563eb',
      description: 'Silhueta estimada por contraste cromático das bordas (peso u2net_human_seg.onnx ausente).',
      bbox: fgBox,
      maskDataUrl: fgMaskDataUrl,
      isTarget: !hintLower.includes('fundo'),
      isLocked: false,
    },
  ];

  if (hasSkinRegion) {
    const skBox = {
      x: Math.round((skinMinX / w) * 100),
      y: Math.round((skinMinY / h) * 100),
      w: clamp(Math.round(((skinMaxX - skinMinX) / w) * 100), 10, 70),
      h: clamp(Math.round(((skinMaxY - skinMinY) / h) * 100), 10, 70),
    };
    regions.push({
      regionId: 'reg_rosto_pele',
      label: 'Rosto / Pele (YCbCr)',
      confidence: 0.82,
      colorHex: '#ea580c',
      description: 'Mapeado em YCbCr — marque Travar se quiser proteger totalmente identidade.',
      bbox: skBox,
      maskDataUrl: encodeAlphaArrayToPngDataUrl(skinAlpha, w, h),
      isTarget: hintLower.includes('rosto') || hintLower.includes('pele'),
      isLocked: hintLower.includes('fundo') || hintLower.includes('roupa') || hintLower.includes('vestido'),
    });
  }

  regions.push({
    regionId: 'reg_fundo',
    label: 'Fundo / Cenário Externo',
    confidence: 0.84,
    colorHex: '#16a34a',
    description: 'Área complementar de fundo externa à silhueta principal.',
    bbox: { x: 0, y: 0, w: 100, h: 100 },
    maskDataUrl: bgMaskDataUrl,
    isTarget: hintLower.includes('fundo') || hintLower.includes('cenário'),
    isLocked: !hintLower.includes('fundo') && !hintLower.includes('cenário') && hintLower.length > 0,
  });

  return {
    summary: `Fallback heurístico CPU (u2net_human_seg.onnx ausente) estimou ${regions.length} região(ões) (${Math.round(fgCoverage * 100)}% área principal). Use o pincel livre para ajuste fino.`,
    regions,
    overlayDataUrl,
    isNeuralModelActive: false,
    engineUsed: 'heuristic_chrominance_ycbcr',
    missingFiles: ['local_models/u2net_human_seg/u2net_human_seg.onnx'],
  };
}

/**
 * IA 2 Local (Refinamento de Máscaras sem geração de imagem):
 * Passa exclusivamente pelo Módulo 2 antes de refinar com U2-Net neural ou Chamfer CPU.
 */
export async function runLocalIa2MaskRefinement(
  imageDataUrl: string,
  regions: DetectedRegionBox[],
  featherPx: number,
  notes: string,
  paintedMaskDataUrl?: string | null,
  options?: {
    closeHoles?: boolean;
    focusHint?: string;
    positivePrompt?: string;
    negativePrompt?: string;
    restrictionProfile?: RestrictionProfileConfig | null;
  }
): Promise<RefinementSummaryReport> {
  const gate = await evaluateMaskStageExclusive({
    stage: 'IA2_MASK_REFINEMENT',
    mode: 'INPAINT',
    hasSourceImage: Boolean(imageDataUrl),
    regions,
    hasPaintedMask: Boolean(paintedMaskDataUrl),
    notes,
    positivePrompt: options?.positivePrompt || '',
    negativePrompt: options?.negativePrompt || '',
    restrictionProfile: options?.restrictionProfile ?? null,
  });
  if (!gate.allowed) {
    const reason =
      gate.blockingReason || 'Refinamento IA 2 bloqueado pelo Motor de Máscaras (Módulo 2).';
    reportWebDiagnosticError({
      title: 'Refinamento IA 2 bloqueado pelo Motor de Máscaras',
      whereHappened: 'localImagePipeline.ts -> evaluateMaskStageExclusive (IA2_MASK_REFINEMENT)',
      moment: 'Validação pré-refinamento de máscaras no Módulo 2',
      whatCaused: reason,
      triggeringCall: `runLocalIa2MaskRefinement(regions=${regions.length}, feather=${featherPx})`,
      severity: 'Bloqueio por Regra / Validação',
    });
    throw new Error(reason);
  }

  const closeHoles = options?.closeHoles ?? true;
  const img = await loadCanvasImage(imageDataUrl);
  const w = 160;
  const h = Math.max(48, Math.round((img.height / Math.max(1, img.width)) * w));

  const { alpha, lockedAlpha, leakPreventedPixels } = await buildCombinedAlphaArray(
    w,
    h,
    regions,
    paintedMaskDataUrl,
    featherPx,
    { closeHoles }
  );

  const localBaseMaskDataUrl = encodeAlphaArrayToPngDataUrl(alpha, w, h);
  const hasLocked = regions.some((r) => r.isLocked);
  const lockedMaskDataUrl = hasLocked ? encodeAlphaArrayToPngDataUrl(lockedAlpha, w, h) : undefined;

  // Tenta refino neural real no backend (/api/inference/refine-mask) quando U2-Net estiver instalado
  let serverGateRejectedError: Error | null = null;
  try {
    const res = await fetch('/api/inference/refine-mask', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        imageDataUrl,
        maskDataUrl: localBaseMaskDataUrl,
        lockedMaskDataUrl,
        featherPx,
        closeHoles,
        focusHint: options?.focusHint,
        notes,
        regions,
        hasPaintedMask: Boolean(paintedMaskDataUrl),
        positivePrompt: options?.positivePrompt || '',
        negativePrompt: options?.negativePrompt || '',
        restrictionProfile: options?.restrictionProfile ?? null,
      }),
    });
    const payload = await res.json().catch(() => ({}));
    if (res.status === 422 || payload?.blockedByModule) {
      const reason =
        payload?.error || 'Refinamento IA 2 bloqueado pelo Motor de Máscaras (Módulo 2).';
      reportWebDiagnosticError({
        title: 'IA 2 bloqueada pelo Motor de Máscaras',
        whereHappened: 'localImagePipeline.ts -> /api/inference/refine-mask',
        moment: 'Portão do Módulo 2 no servidor para refinamento IA 2',
        whatCaused: reason,
        triggeringCall: `POST /api/inference/refine-mask (rule=${payload?.triggeredRuleId || 'm2'})`,
        severity: 'Bloqueio por Regra / Validação',
      });
      serverGateRejectedError = new Error(reason);
    } else if (res.ok) {
      if (payload?.restrictionFailureReport) {
        reportNonBlockingRestrictionFailure(
          'localImagePipeline.ts -> /api/inference/refine-mask',
          'Relatório de falha interna durante refinamento IA 2',
          String(payload.restrictionFailureReport),
          'POST /api/inference/refine-mask'
        );
      }
      if (payload?.isNeuralModelActive && payload?.refinedMaskDataUrl) {
        const targetCount = regions.filter((r) => r.isTarget).length;
        const lockedLabels = regions.filter((r) => r.isLocked).map((r) => r.label);
        return {
          modelUsed: 'IA 2 Neural U2-Net ONNX + Matting Local',
          refinementSummary: `${payload.notes}${notes.trim() ? ` Ajuste: ${notes.trim()}.` : ''}`,
          edgeQualityScore: payload.edgeQualityScore ?? 0.92,
          leakPreventionNote:
            lockedLabels.length > 0
              ? `Bloqueio rígido verificado (${payload.leakPreventedPixels ?? 0} px protegidos) em: ${lockedLabels.join(', ')}.`
              : 'Áreas fora da máscara serão preservadas sem alteração.',
          refinedPromptDirective: `feather=${featherPx}px | closeHoles=${closeHoles ? 'sim' : 'não'} | alvos=${targetCount} | neural=sim`,
          refinedOverlayDataUrl: payload.refinedOverlayDataUrl,
          refinedMaskDataUrl: payload.refinedMaskDataUrl,
          featherPx,
          closeHoles,
          isNeuralModelActive: true,
          leakPreventedPixels: payload.leakPreventedPixels ?? 0,
          approvedReady: true,
        };
      }
    }
  } catch {
    // Segue para matting CPU determinístico abaixo
  }

  if (serverGateRejectedError) {
    throw serverGateRejectedError;
  }

  const canvas = document.createElement('canvas');
  canvas.width = w;
  canvas.height = h;
  const ctx = canvas.getContext('2d');
  let refinedOverlayDataUrl: string | undefined;
  if (ctx) {
    ctx.drawImage(img, 0, 0, w, h);
    const frame = ctx.getImageData(0, 0, w, h);
    for (let i = 0; i < w * h; i++) {
      const m = alpha[i];
      const isLk = lockedAlpha[i] >= 0.35;
      const p = i * 4;
      if (isLk) {
        frame.data[p] = clampByte(frame.data[p] * 0.45 + 220 * 0.55);
        frame.data[p + 1] = clampByte(frame.data[p + 1] * 0.45 + 38 * 0.55);
        frame.data[p + 2] = clampByte(frame.data[p + 2] * 0.45 + 38 * 0.55);
      } else if (m > 0.08) {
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
  const edgeScore = clamp(Number((0.84 + Math.min(8, featherPx) * 0.015).toFixed(2)), 0.8, 0.96);

  return {
    modelUsed: 'Matting CPU Local (Chamfer 3-4 + Smoothstep Feather IA 2)',
    refinementSummary: `Contornos suavizados com feather de ${featherPx} px${closeHoles ? ', buracos fechados (3x3)' : ''}${paintedMaskDataUrl ? ' e pintura livre' : ''}. Nenhum pixel final foi gerado nesta etapa.${notes.trim() ? ` Ajuste: ${notes.trim()}.` : ''}`,
    edgeQualityScore: edgeScore,
    leakPreventionNote:
      lockedLabels.length > 0
        ? `Bloqueio rígido ativo (${leakPreventedPixels} px subtraídos) em: ${lockedLabels.join(', ')}.`
        : 'Áreas fora da máscara serão preservadas sem alteração.',
    refinedPromptDirective: `feather=${featherPx}px | closeHoles=${closeHoles ? 'sim' : 'não'} | alvos=${targetCount} | pintura=${paintedMaskDataUrl ? 'sim' : 'não'}`,
    refinedOverlayDataUrl,
    refinedMaskDataUrl: localBaseMaskDataUrl,
    featherPx,
    closeHoles,
    isNeuralModelActive: false,
    leakPreventedPixels,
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

export async function downloadInferenceEngineWeights(engineId: ConcreteAiEngineId): Promise<{
  ok: boolean;
  engineId: ConcreteAiEngineId;
  directory: string;
  downloadedFiles: string[];
  message: string;
  status?: LocalInferenceStatus;
}> {
  const res = await fetch('/api/inference/download-engine', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ engineId }),
  });
  const payload = await res.json().catch(() => ({}));
  if (!res.ok || !payload?.ok) {
    const msg =
      payload?.error || `Falha ao baixar pesos ONNX de ${engineId} (HTTP ${res.status}).`;
    reportWebDiagnosticError({
      title: 'Falha ao baixar pesos da IA selecionada',
      whereHappened:
        'localImagePipeline.ts -> downloadInferenceEngineWeights (/api/inference/download-engine)',
      moment: `Download de pesos ONNX para ${engineId}`,
      whatCaused: msg,
      triggeringCall: `downloadInferenceEngineWeights(${engineId})`,
    });
    throw new Error(msg);
  }
  return payload;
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
 * Toda restrição passa exclusivamente pelo Módulo 1 (Geração) e Módulo 2 (Máscaras).
 */
export async function runLocalAiImageGeneration(
  params: LocalGenerationParams,
  onProgress?: (fraction: number, label: string) => void
): Promise<LocalGenerationOutput> {
  const weightedTerms = parseWeightedPrompt(params.positivePrompt).map((t) => t.term);
  const resCheck = await evaluateRestrictionsExclusive({
    runGenerationCheck: true,
    runMaskCheck: true,
    mode: params.mode,
    stage: 'PRE_INPAINT_OR_GENERATION',
    positivePrompt: params.positivePrompt,
    negativePrompt: params.negativePrompt,
    weightedSegments: weightedTerms,
    steps: params.steps,
    cfg: params.cfg,
    denoiseStrength: params.denoiseStrength,
    isSecondAiPass: false,
    hasSourceImage: Boolean(params.sourceDataUrl),
    regions: params.regions,
    hasPaintedMask: Boolean(params.paintedMaskDataUrl),
    hasRefinedMask: Boolean(params.refinedMaskDataUrl),
    hasMaskPreview: Boolean(params.paintedMaskDataUrl || params.refinedMaskDataUrl),
    isSelectionApproved: Boolean(params.isSelectionApproved),
    selectionApprovalMeta: params.selectionApprovalMeta ?? null,
    expectedImageFingerprint: params.expectedImageFingerprint,
    restrictionProfile: params.restrictionProfile,
  });

  if (!resCheck.allowed) {
    const reason =
      resCheck.blockingReason || 'Solicitação interrompida pelos módulos de restrição.';
    reportWebDiagnosticError({
      title: `Solicitação bloqueada (${resCheck.blockedByModule || 'Módulo de Restrição'})`,
      whereHappened: 'localImagePipeline.ts -> evaluateRestrictionsExclusive (1ª IA)',
      moment: `Validação pré-inferência no modo ${params.mode}`,
      whatCaused: reason,
      triggeringCall: `runLocalAiImageGeneration(mode=${params.mode}, rule=${resCheck.triggeredRuleId || 'security'})`,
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
    (params.refinedMaskDataUrl ||
      params.paintedMaskDataUrl ||
      params.regions.some((r) => r.isTarget || r.isLocked))
  ) {
    maskDataUrl = await buildCombinedMaskDataUrl(
      dims[0],
      dims[1],
      params.regions,
      params.paintedMaskDataUrl,
      params.featherPx ?? 4,
      params.refinedMaskDataUrl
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
      hasPaintedMask: Boolean(params.paintedMaskDataUrl),
      hasRefinedMask: Boolean(params.refinedMaskDataUrl),
      regions: params.regions,
      isSelectionApproved: Boolean(params.isSelectionApproved),
      selectionApprovalMeta: params.selectionApprovalMeta ?? null,
      expectedImageFingerprint: params.expectedImageFingerprint,
      restrictionProfile: params.restrictionProfile,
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
  if (payload?.restrictionFailureReport) {
    reportNonBlockingRestrictionFailure(
      'localImagePipeline.ts -> /api/inference/generate',
      `Relatório de falha interna durante inferência 1ª IA (${params.mode})`,
      String(payload.restrictionFailureReport),
      `POST /api/inference/generate (mode=${params.mode})`
    );
  }
  if (!response.ok || !payload?.ok) {
    const msg =
      payload?.error ||
      `Erro na inferência neural local (HTTP ${response.status}). Nenhum peso falso foi usado.`;
    reportWebDiagnosticError({
      title: payload?.blockedByModule
        ? `Bloqueado por ${payload.blockedByModule}`
        : 'Erro na geração de imagem (1ª IA)',
      whereHappened: 'localImagePipeline.ts -> runLocalAiImageGeneration (/api/inference/generate)',
      moment: `Execução neural local no modo ${params.mode} (motor ${params.engine || 'auto'})`,
      whatCaused: msg,
      triggeringCall: `POST /api/inference/generate (mode=${params.mode}, steps=${params.steps}, seed=${params.seed})`,
      severity: payload?.blockedByModule ? 'Bloqueio por Regra / Validação' : 'Erro de Execução',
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
 * Passa exclusivamente pelos Módulos 1 e 2 antes de refinar a imagem da 1ª passagem.
 */
export async function runSecondaryAiPass(
  firstPassDataUrl: string,
  params: LocalGenerationParams & { previousEngine?: string },
  onProgress?: (fraction: number, label: string) => void
): Promise<LocalGenerationOutput> {
  const weightedTerms = parseWeightedPrompt(params.positivePrompt).map((t) => t.term);
  const resCheck = await evaluateRestrictionsExclusive({
    runGenerationCheck: true,
    runMaskCheck: true,
    mode: params.mode,
    stage: 'IA2_POST_GENERATION',
    positivePrompt: params.positivePrompt,
    negativePrompt: params.negativePrompt,
    weightedSegments: weightedTerms,
    steps: params.steps,
    cfg: params.cfg,
    denoiseStrength: params.denoiseStrength,
    isSecondAiPass: true,
    hasSourceImage: Boolean(params.sourceDataUrl || firstPassDataUrl),
    regions: params.regions,
    hasPaintedMask: Boolean(params.paintedMaskDataUrl),
    hasRefinedMask: Boolean(params.refinedMaskDataUrl),
    hasMaskPreview: Boolean(params.paintedMaskDataUrl || params.refinedMaskDataUrl),
    isSelectionApproved: Boolean(params.isSelectionApproved),
    selectionApprovalMeta: params.selectionApprovalMeta ?? null,
    expectedImageFingerprint: params.expectedImageFingerprint,
    restrictionProfile: params.restrictionProfile,
  });

  if (!resCheck.allowed) {
    const reason =
      resCheck.blockingReason || '2ª IA interrompida pelos módulos de restrição.';
    reportWebDiagnosticError({
      title: `2ª IA bloqueada (${resCheck.blockedByModule || 'Módulo de Restrição'})`,
      whereHappened: 'localImagePipeline.ts -> evaluateRestrictionsExclusive (2ª IA)',
      moment: `Validação pré-refino no modo ${params.mode}`,
      whatCaused: reason,
      triggeringCall: `runSecondaryAiPass(mode=${params.mode}, rule=${resCheck.triggeredRuleId || 'security'})`,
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
    (params.refinedMaskDataUrl ||
      params.paintedMaskDataUrl ||
      params.regions.some((r) => r.isTarget || r.isLocked))
  ) {
    maskDataUrl = await buildCombinedMaskDataUrl(
      dims[0],
      dims[1],
      params.regions,
      params.paintedMaskDataUrl,
      params.featherPx ?? 4,
      params.refinedMaskDataUrl
    );
  }

  const response = await fetch('/api/inference/refine', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      firstPassDataUrl,
      originalDataUrl: params.sourceDataUrl,
      maskDataUrl,
      hasPaintedMask: Boolean(params.paintedMaskDataUrl),
      hasRefinedMask: Boolean(params.refinedMaskDataUrl),
      regions: params.regions,
      isSelectionApproved: Boolean(params.isSelectionApproved),
      selectionApprovalMeta: params.selectionApprovalMeta ?? null,
      expectedImageFingerprint: params.expectedImageFingerprint,
      restrictionProfile: params.restrictionProfile,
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
  if (payload?.restrictionFailureReport) {
    reportNonBlockingRestrictionFailure(
      'localImagePipeline.ts -> /api/inference/refine',
      `Relatório de falha interna durante 2ª IA (${params.mode})`,
      String(payload.restrictionFailureReport),
      `POST /api/inference/refine (mode=${params.mode})`
    );
  }
  if (!response.ok || !payload?.ok) {
    const msg =
      payload?.error ||
      `Erro na 2ª passagem neural local (HTTP ${response.status}).`;
    reportWebDiagnosticError({
      title: payload?.blockedByModule
        ? `2ª IA bloqueada por ${payload.blockedByModule}`
        : 'Erro na execução da 2ª IA',
      whereHappened: 'localImagePipeline.ts -> runSecondaryAiPass (/api/inference/refine)',
      moment: `Passagem sequencial da 2ª IA (anterior=${params.previousEngine ?? 'desconhecido'})`,
      whatCaused: msg,
      triggeringCall: `POST /api/inference/refine (mode=${params.mode}, seed=${params.seed})`,
      severity: payload?.blockedByModule ? 'Bloqueio por Regra / Validação' : 'Erro de Execução',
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
