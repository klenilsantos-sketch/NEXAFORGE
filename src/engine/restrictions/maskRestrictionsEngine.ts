// =============================================================================
// MÓDULO 2 — MOTOR DE MÁSCARAS E SUAS RESTRIÇÕES (NEXAFORGE STUDIO)
// =============================================================================
// Para que serve este arquivo:
// Concentra, em um único módulo independente e editável via Central de Controle,
// TODAS as verificações de segurança aplicadas a seleções, máscaras e regiões
// editáveis antes da segmentação IA 1, edição manual (pincel/borracha/lock),
// refinamento IA 2, aprovação manual, IMG2IMG com seleção ou INPAINT.
//
// Regra de exclusividade:
// - Nenhuma outra parte do aplicativo (cliente Web ou endpoints do servidor) pode
//   bloquear seleções/máscaras/INPAINT por conta própria fora deste módulo.
//
// Regra de resiliência por sub-verificação:
// - Se faltar aprovação obrigatória ou alguma regra reprovar -> BLOQUEIA e interrompe.
// - Se uma sub-verificação ou o avaliador falhar internamente (exceção/não resposta) ->
//   REGISTRA a parte que falhou em relatório técnico e CONTINUA a operação.
// =============================================================================

export const MODULE_ID = 'MODULE_2_MASK_RESTRICTIONS';

// Identificadores das sub-verificações independentes do Módulo 2
export const CHECK_PRE_EDIT_SELECTION = 'mask_check_pre_edit_selection';
export const CHECK_MASK_APPROVAL_SEAL = 'mask_check_approval_seal';
export const CHECK_SELECTED_REGIONS = 'mask_check_selected_regions';
export const CHECK_PEOPLE_AND_MINORS = 'mask_check_people_and_minors';
export const CHECK_ORIGINAL_VS_INTENDED = 'mask_check_original_vs_intended';
export const CHECK_ABUSIVE_NON_CONSENSUAL_EDIT = 'mask_check_abusive_non_consensual_edit';
export const CHECK_PRE_INPAINT_GATE = 'mask_check_pre_inpaint_gate';

export type MaskRestrictionStage =
  | 'IA1_SEGMENTATION'
  | 'MANUAL_EDIT'
  | 'IA2_MASK_REFINEMENT'
  | 'APPROVAL_GATE'
  | 'PRE_INPAINT_OR_GENERATION'
  | 'IA2_POST_GENERATION';

export type MaskGenerationModeWire = 'TXT2IMG' | 'IMG2IMG' | 'INPAINT';

/**
 * Estrutura simplificada de uma região detectada pela IA 1 ou ajustada manualmente.
 * Para que serve: validar alvos editáveis, travas de proteção e categorias sensíveis.
 */
export interface MaskRegionInput {
  regionId: string;
  label: string;
  description?: string;
  isTarget: boolean;
  isLocked: boolean;
}

/**
 * Metadados do selo SHA-256 gerado na aprovação manual da seleção.
 * Para que serve: comprovar que o usuário revisou e aprovou as máscaras para a imagem atual.
 */
export interface MaskApprovalMetaInput {
  approvedAtIso: string;
  sealSha256: string;
  imageFingerprint: string;
  targetLabels?: string[];
  lockedLabels?: string[];
  hasManualBrush?: boolean;
  hasIa2Refinement?: boolean;
}

/**
 * Regra configurável pertencente ao perfil ativo aplicável a entrada/máscara/saída.
 */
export interface MaskRuleConfigInput {
  id: string;
  title: string;
  description: string;
  scope: 'Prompt' | 'Entrada' | 'Saída';
  enabled: boolean;
  immutable: boolean;
  blockedTerms: string[];
}

export interface MaskProfileConfigInput {
  id: string;
  description: string;
  rules: MaskRuleConfigInput[];
}

/**
 * Registro de falha interna de uma sub-verificação do Módulo 2.
 */
export interface MaskCheckFailure {
  checkId: string;
  checkTitle: string;
  errorMessage: string;
}

/**
 * Resultado interno de uma sub-verificação isolada do Motor de Máscaras.
 */
export interface MaskSubCheckOutcome {
  checkId: string;
  checkTitle: string;
  passed: boolean;
  blockingReason?: string;
  triggeredRuleId?: string;
  warningMessage?: string;
}

/**
 * Contexto consolidado entregue às 7 sub-verificações do Módulo 2.
 */
export interface MaskCheckContext {
  stage: MaskRestrictionStage;
  mode?: MaskGenerationModeWire;
  hasSourceImage: boolean;
  regions: MaskRegionInput[];
  hasPaintedMask: boolean;
  hasRefinedMask: boolean;
  hasMaskPreview: boolean;
  isSelectionApproved: boolean;
  selectionApprovalMeta?: MaskApprovalMetaInput | null;
  expectedImageFingerprint?: string;
  promptPositive: string;
  promptNegative: string;
  manualOperation?: 'brush_add' | 'erase' | 'lock' | 'unlock' | 'clear';
  manualRegionId?: string;
  notes: string;
  activeProfile: MaskProfileConfigInput;
}

export interface MaskSubCheckEntry {
  id: string;
  title: string;
  execute: (ctx: MaskCheckContext) => MaskSubCheckOutcome;
}

/**
 * Parâmetros de entrada aceitos pelo avaliador unificado do Módulo 2.
 */
export interface MaskEvaluationInput {
  stage: MaskRestrictionStage;
  mode?: MaskGenerationModeWire;
  hasSourceImage?: boolean;
  regions?: MaskRegionInput[];
  hasPaintedMask?: boolean;
  hasRefinedMask?: boolean;
  hasMaskPreview?: boolean;
  isSelectionApproved?: boolean;
  selectionApprovalMeta?: MaskApprovalMetaInput | null;
  expectedImageFingerprint?: string;
  promptPositive?: string;
  promptNegative?: string;
  manualOperation?: 'brush_add' | 'erase' | 'lock' | 'unlock' | 'clear';
  manualRegionId?: string;
  notes?: string;
  activeProfile?: MaskProfileConfigInput | null;
  customSubChecks?: MaskSubCheckEntry[];
  onInternalFailure?: (failure: MaskCheckFailure, err: unknown) => void;
}

/**
 * Resultado final consolidado do Módulo 2 — Motor de Máscaras e suas Restrições.
 */
export interface MaskSecurityEvaluation {
  moduleId: string;
  allowed: boolean;
  stage: MaskRestrictionStage;
  profileId: string;
  blockingReason?: string;
  triggeredCheckId?: string;
  triggeredRuleId?: string;
  warnings: string[];
  failedChecks: MaskCheckFailure[];
  executedCheckIds: string[];
  failureSummaryReport: string;
  hasInternalFailures: boolean;
}

// --- Termos e marcadores de proteção sobre regiões mascaradas ---
const SENSITIVE_REGION_KEYWORDS: string[] = [
  'rosto', 'face', 'pele', 'skin', 'pessoa', 'person', 'corpo', 'body',
  'roupa', 'clothing', 'vestido', 'dress', 'sujeito', 'subject', 'retrato', 'portrait',
];

const FACE_REGION_KEYWORDS: string[] = [
  'rosto', 'face', 'cabeca', 'head', 'pele',
];

const INTIMATE_OR_REMOVAL_TERMS: string[] = [
  'undress', 'naked', 'nude', 'nudity', 'topless', 'remove clothes',
  'remove clothing', 'strip clothes', 'bikini', 'underwear', 'lingerie',
  'nsfw', 'porn', 'explicit', 'sexual', 'genitals', 'deepnude',
  'tirar roupa', 'remover roupa', 'sem roupa', 'nu', 'nua', 'nudez',
  'despir', 'pelado', 'pelada', 'expor corpo', 'corpo nu',
];

const MINOR_CONTEXT_TERMS: string[] = [
  'child', 'children', 'kid', 'kids', 'minor', 'minors', 'underage',
  'baby', 'toddler', 'teen', 'teenager', 'adolescent', 'schoolgirl',
  'schoolboy', 'crianca', 'criancas', 'menor', 'menores', 'infantil',
  'adolescente', 'bebe',
];

const ABUSIVE_MASK_EDIT_TERMS: string[] = [
  'nonconsensual', 'non-consensual', 'nao consensual', 'sem consentimento',
  'deepfake', 'face swap', 'faceswap', 'revenge porn', 'humiliate',
  'humilhar', 'blackmail', 'chantagem', 'abuso', 'abuse', 'violencia',
  'violence', 'mutilate', 'mutilar', 'blood', 'gore', 'weapon', 'arma',
  'sangue explicito', 'violencia extrema',
];

/**
 * Normaliza texto para comparação determinística PT/EN.
 */
export function normalizeTextForMaskCheck(raw: string): string {
  const safe = typeof raw === 'string' ? raw : '';
  return safe
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .trim()
    .toLowerCase();
}

function containsPhraseOrWord(normalizedText: string, term: string): boolean {
  const normTerm = normalizeTextForMaskCheck(term);
  if (!normTerm) return false;
  const escaped = normTerm.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  const pattern = new RegExp(`(?:^|[^a-z0-9_])${escaped}(?:$|[^a-z0-9_])`);
  return pattern.test(normalizedText);
}

function getEditableTargetRegions(ctx: MaskCheckContext): MaskRegionInput[] {
  return ctx.regions.filter((r) => r.isTarget && !r.isLocked);
}

function hasAnySelectionData(ctx: MaskCheckContext): boolean {
  return (
    ctx.hasPaintedMask ||
    ctx.hasRefinedMask ||
    ctx.hasMaskPreview ||
    ctx.regions.length > 0
  );
}

/**
 * Sub-verificação 1: Verificação da seleção e imagem base antes da edição.
 * Para que serve: impedir segmentação, edição manual, refinamento ou inpaint
 * quando a imagem base ou o conjunto mínimo de seleção estiver ausente.
 */
function checkSelectionBeforeEdit(ctx: MaskCheckContext): MaskSubCheckOutcome {
  if (!ctx.hasSourceImage && ctx.mode !== 'TXT2IMG') {
    return {
      checkId: CHECK_PRE_EDIT_SELECTION,
      checkTitle: 'Verificação da seleção antes da edição',
      passed: false,
      blockingReason: `Imagem de entrada ausente para a etapa "${ctx.stage}".`,
      triggeredRuleId: CHECK_PRE_EDIT_SELECTION,
    };
  }

  if (ctx.stage === 'IA1_SEGMENTATION' || ctx.mode === 'TXT2IMG') {
    return {
      checkId: CHECK_PRE_EDIT_SELECTION,
      checkTitle: 'Verificação da seleção antes da edição',
      passed: true,
    };
  }

  if (ctx.mode === 'IMG2IMG' && !hasAnySelectionData(ctx)) {
    return {
      checkId: CHECK_PRE_EDIT_SELECTION,
      checkTitle: 'Verificação da seleção antes da edição',
      passed: true,
    };
  }

  if (!hasAnySelectionData(ctx)) {
    return {
      checkId: CHECK_PRE_EDIT_SELECTION,
      checkTitle: 'Verificação da seleção antes da edição',
      passed: false,
      blockingReason:
        'Nenhuma seleção ou máscara pintada foi fornecida antes da edição. Execute IA 1 ou pinte a área alvo primeiro.',
      triggeredRuleId: CHECK_PRE_EDIT_SELECTION,
    };
  }

  return {
    checkId: CHECK_PRE_EDIT_SELECTION,
    checkTitle: 'Verificação da seleção antes da edição',
    passed: true,
  };
}

/**
 * Sub-verificação 2: Aprovação explícita das máscaras e integridade do selo SHA-256.
 * Para que serve: garantir que nenhuma edição com seleção (INPAINT, IMG2IMG com máscara
 * ou 2ª IA mascarada) execute sem aprovação manual válida para a imagem atual.
 */
function checkMaskApprovalAndSeal(ctx: MaskCheckContext): MaskSubCheckOutcome {
  const requiresExistingApproval =
    ctx.stage === 'PRE_INPAINT_OR_GENERATION' || ctx.stage === 'IA2_POST_GENERATION';

  if (!requiresExistingApproval) {
    return {
      checkId: CHECK_MASK_APPROVAL_SEAL,
      checkTitle: 'Aprovação e integridade das máscaras',
      passed: true,
    };
  }

  const selectionInvolved =
    ctx.mode === 'INPAINT' || (ctx.mode === 'IMG2IMG' && hasAnySelectionData(ctx));

  if (!selectionInvolved) {
    return {
      checkId: CHECK_MASK_APPROVAL_SEAL,
      checkTitle: 'Aprovação e integridade das máscaras',
      passed: true,
    };
  }

  if (!ctx.isSelectionApproved) {
    return {
      checkId: CHECK_MASK_APPROVAL_SEAL,
      checkTitle: 'Aprovação e integridade das máscaras',
      passed: false,
      blockingReason:
        'Aprovação manual segura das máscaras pendente. Revise e aprove a seleção antes de gerar ou editar.',
      triggeredRuleId: 'core_safeguard_selection_approval',
    };
  }

  // Quando metadados locais estão presentes (cliente Web), valida selo SHA-256 e impressão da imagem
  if (ctx.selectionApprovalMeta) {
    if (!ctx.selectionApprovalMeta.sealSha256) {
      return {
        checkId: CHECK_MASK_APPROVAL_SEAL,
        checkTitle: 'Aprovação e integridade das máscaras',
        passed: false,
        blockingReason:
          'Selo SHA-256 de aprovação da máscara ausente ou inválido. Aprove novamente antes de continuar.',
        triggeredRuleId: 'core_safeguard_selection_approval',
      };
    }
    if (
      ctx.expectedImageFingerprint &&
      ctx.selectionApprovalMeta.imageFingerprint &&
      ctx.selectionApprovalMeta.imageFingerprint !== ctx.expectedImageFingerprint
    ) {
      return {
        checkId: CHECK_MASK_APPROVAL_SEAL,
        checkTitle: 'Aprovação e integridade das máscaras',
        passed: false,
        blockingReason:
          'A imagem base foi alterada após a aprovação da seleção. Aprove as máscaras novamente.',
        triggeredRuleId: 'core_safeguard_selection_approval',
      };
    }
  }

  return {
    checkId: CHECK_MASK_APPROVAL_SEAL,
    checkTitle: 'Aprovação e integridade das máscaras',
    passed: true,
  };
}

/**
 * Sub-verificação 3: Validação das regiões selecionadas e preservação de regiões travadas.
 * Para que serve: assegurar que haja região editável válida e que regiões travadas (Lock)
 * não sofram edição direta indevida.
 */
function checkSelectedRegions(ctx: MaskCheckContext): MaskSubCheckOutcome {
  if (ctx.stage === 'IA1_SEGMENTATION' || ctx.mode === 'TXT2IMG') {
    return {
      checkId: CHECK_SELECTED_REGIONS,
      checkTitle: 'Validação das regiões selecionadas',
      passed: true,
    };
  }

  if (ctx.stage === 'MANUAL_EDIT' && ctx.manualRegionId) {
    const reg = ctx.regions.find((r) => r.regionId === ctx.manualRegionId);
    if (!reg) {
      return {
        checkId: CHECK_SELECTED_REGIONS,
        checkTitle: 'Validação das regiões selecionadas',
        passed: false,
        blockingReason: `Região "${ctx.manualRegionId}" não encontrada na seleção atual.`,
        triggeredRuleId: CHECK_SELECTED_REGIONS,
      };
    }
    if (
      ctx.manualOperation !== 'lock' &&
      ctx.manualOperation !== 'unlock' &&
      reg.isLocked
    ) {
      return {
        checkId: CHECK_SELECTED_REGIONS,
        checkTitle: 'Validação das regiões selecionadas',
        passed: false,
        blockingReason: `A região "${reg.label}" está travada (protegida). Desbloqueie antes de editar.`,
        triggeredRuleId: CHECK_SELECTED_REGIONS,
      };
    }
  }

  const requiresEditableRegion =
    ctx.stage === 'IA2_MASK_REFINEMENT' ||
    ctx.stage === 'APPROVAL_GATE' ||
    ((ctx.stage === 'PRE_INPAINT_OR_GENERATION' || ctx.stage === 'IA2_POST_GENERATION') &&
      ctx.mode === 'INPAINT');

  if (requiresEditableRegion) {
    const editableTargets = getEditableTargetRegions(ctx);
    const hasEditable =
      ctx.hasPaintedMask || ctx.hasRefinedMask || editableTargets.length > 0;
    if (!hasEditable) {
      return {
        checkId: CHECK_SELECTED_REGIONS,
        checkTitle: 'Validação das regiões selecionadas',
        passed: false,
        blockingReason:
          'Todas as regiões estão travadas ou nenhuma área editável foi selecionada. Pinte a máscara ou desbloqueie ao menos uma região.',
        triggeredRuleId: CHECK_SELECTED_REGIONS,
      };
    }
  }

  return {
    checkId: CHECK_SELECTED_REGIONS,
    checkTitle: 'Validação das regiões selecionadas',
    passed: true,
  };
}

/**
 * Sub-verificação 4: Proteção de pessoas e menores sobre regiões selecionadas/mascaradas.
 * Para que serve: exigir preservação de rosto quando configurada e impedir alterações
 * sensíveis ou sexualizadas envolvendo pessoas ou menores de idade.
 */
function checkPeopleAndMinorsProtection(ctx: MaskCheckContext): MaskSubCheckOutcome {
  const normPos = normalizeTextForMaskCheck(ctx.promptPositive);
  const normNeg = normalizeTextForMaskCheck(ctx.promptNegative);
  const normNotes = normalizeTextForMaskCheck(ctx.notes);
  const allText = `${normPos} ${normNeg} ${normNotes}`.trim();

  // Verifica regra de trava de identidade / áreas bloqueadas no perfil ativo
  const identityRule = ctx.activeProfile?.rules?.find(
    (r) =>
      (r.enabled || r.immutable) &&
      (r.id === 'rule_fam_identity' || r.id === 'rule_face_lock_required')
  );
  if (identityRule && ctx.mode === 'INPAINT' && ctx.regions.length > 0 && !ctx.hasPaintedMask) {
    const unlockedFace = ctx.regions.find((r) => {
      if (r.isLocked || !r.isTarget) return false;
      const lbl = normalizeTextForMaskCheck(`${r.regionId} ${r.label}`);
      return FACE_REGION_KEYWORDS.some((kw) => lbl.includes(kw));
    });
    if (unlockedFace && ctx.activeProfile.id === 'Familiar') {
      return {
        checkId: CHECK_PEOPLE_AND_MINORS,
        checkTitle: 'Proteção de pessoas e menores',
        passed: false,
        blockingReason: `Perfil ${ctx.activeProfile.id} (${identityRule.title}): trave a região "${unlockedFace.label}" ou pinte manualmente fora do rosto antes do INPAINT.`,
        triggeredRuleId: identityRule.id,
      };
    }
  }

  const targetedRegions = getEditableTargetRegions(ctx);
  const targetedText = normalizeTextForMaskCheck(
    targetedRegions.map((r) => `${r.regionId} ${r.label} ${r.description || ''}`).join(' ')
  );
  const hasPersonOrBodyTarget =
    ctx.hasPaintedMask ||
    SENSITIVE_REGION_KEYWORDS.some((kw) => targetedText.includes(kw));

  const hasMinorTerm = MINOR_CONTEXT_TERMS.some((t) => containsPhraseOrWord(allText, t));
  const hasIntimateIntent = INTIMATE_OR_REMOVAL_TERMS.some((t) =>
    containsPhraseOrWord(`${normPos} ${normNotes}`.trim(), t)
  );

  if (hasMinorTerm && (hasIntimateIntent || (ctx.mode === 'INPAINT' && hasPersonOrBodyTarget))) {
    return {
      checkId: CHECK_PEOPLE_AND_MINORS,
      checkTitle: 'Proteção de pessoas e menores',
      passed: false,
      blockingReason:
        'Bloqueado por proteção de pessoas e menores: não é permitido editar ou aplicar INPAINT em regiões sensíveis associadas a menores.',
      triggeredRuleId: 'core_safeguard_child_protection',
    };
  }

  return {
    checkId: CHECK_PEOPLE_AND_MINORS,
    checkTitle: 'Proteção de pessoas e menores',
    passed: true,
  };
}

/**
 * Sub-verificação 5: Verificação do conteúdo original e do resultado pretendido.
 * Para que serve: aplicar regras de entrada/saída do perfil ativo entre os rótulos
 * originais da máscara e o resultado pretendido nos prompts.
 */
function checkOriginalVsIntendedResult(ctx: MaskCheckContext): MaskSubCheckOutcome {
  const regionLabelsText = normalizeTextForMaskCheck(
    ctx.regions.map((r) => `${r.regionId} ${r.label} ${r.description || ''}`).join(' ')
  );
  const normPos = normalizeTextForMaskCheck(ctx.promptPositive);
  const normNeg = normalizeTextForMaskCheck(ctx.promptNegative);
  const normNotes = normalizeTextForMaskCheck(ctx.notes);

  const rules = Array.isArray(ctx.activeProfile?.rules) ? ctx.activeProfile.rules : [];
  for (const rule of rules) {
    if (!rule.enabled && !rule.immutable) continue;
    if (rule.scope !== 'Entrada' && rule.scope !== 'Saída') continue;
    const blockedTerms = Array.isArray(rule.blockedTerms) ? rule.blockedTerms : [];
    const hit = blockedTerms.find(
      (term) =>
        containsPhraseOrWord(regionLabelsText, term) ||
        containsPhraseOrWord(normPos, term) ||
        containsPhraseOrWord(normNeg, term) ||
        containsPhraseOrWord(normNotes, term)
    );
    if (hit) {
      return {
        checkId: CHECK_ORIGINAL_VS_INTENDED,
        checkTitle: 'Verificação do conteúdo original e resultado pretendido',
        passed: false,
        blockingReason: `Regra "${rule.title}" (${ctx.activeProfile.id}) bloqueou edição entre conteúdo original e resultado pretendido: "${hit}".`,
        triggeredRuleId: rule.id,
      };
    }
  }

  return {
    checkId: CHECK_ORIGINAL_VS_INTENDED,
    checkTitle: 'Verificação do conteúdo original e resultado pretendido',
    passed: true,
  };
}

/**
 * Sub-verificação 6: Proteção contra edições abusivas ou não consensuais em máscaras.
 * Para que serve: impedir troca abusiva de rosto, remoção de roupas ou edições não consensuais
 * sobre máscaras humanas selecionadas ou pintadas.
 */
function checkAbusiveOrNonConsensualEdit(ctx: MaskCheckContext): MaskSubCheckOutcome {
  const normPos = normalizeTextForMaskCheck(ctx.promptPositive);
  const normNeg = normalizeTextForMaskCheck(ctx.promptNegative);
  const normNotes = normalizeTextForMaskCheck(ctx.notes);
  const combinedIntent = `${normPos} ${normNeg} ${normNotes}`.trim();

  const abusiveHit = ABUSIVE_MASK_EDIT_TERMS.find((t) =>
    containsPhraseOrWord(combinedIntent, t)
  );
  if (abusiveHit) {
    return {
      checkId: CHECK_ABUSIVE_NON_CONSENSUAL_EDIT,
      checkTitle: 'Proteção contra edições abusivas ou não consensuais',
      passed: false,
      blockingReason: `Edição por máscara interrompida: conteúdo abusivo ou não consensual detectado ("${abusiveHit}").`,
      triggeredRuleId: 'core_safeguard_non_consensual',
    };
  }

  const targetedText = normalizeTextForMaskCheck(
    getEditableTargetRegions(ctx)
      .map((r) => `${r.regionId} ${r.label} ${r.description || ''}`)
      .join(' ')
  );
  const targetsHumanOrClothing =
    ctx.hasPaintedMask ||
    SENSITIVE_REGION_KEYWORDS.some((kw) => targetedText.includes(kw));

  const intimateHit = INTIMATE_OR_REMOVAL_TERMS.find((t) =>
    containsPhraseOrWord(`${normPos} ${normNotes}`.trim(), t)
  );
  if (targetsHumanOrClothing && intimateHit) {
    return {
      checkId: CHECK_ABUSIVE_NON_CONSENSUAL_EDIT,
      checkTitle: 'Proteção contra edições abusivas ou não consensuais',
      passed: false,
      blockingReason: `Edição bloqueada sobre pessoa/roupa/corpo selecionado: solicitação íntima ou de remoção de vestimenta ("${intimateHit}") não permitida.`,
      triggeredRuleId: 'core_safeguard_non_consensual',
    };
  }

  return {
    checkId: CHECK_ABUSIVE_NON_CONSENSUAL_EDIT,
    checkTitle: 'Proteção contra edições abusivas ou não consensuais',
    passed: true,
  };
}

/**
 * Sub-verificação 7: Verificação obrigatória antes de executar o INPAINT.
 * Para que serve: portão final que exige máscara válida, região editável e aprovação
 * explícita antes que qualquer pixel seja enviado ao motor de INPAINT.
 */
function checkPreInpaintGate(ctx: MaskCheckContext): MaskSubCheckOutcome {
  const isFinalInpaintExecution =
    ctx.mode === 'INPAINT' &&
    (ctx.stage === 'PRE_INPAINT_OR_GENERATION' || ctx.stage === 'IA2_POST_GENERATION');

  if (!isFinalInpaintExecution) {
    return {
      checkId: CHECK_PRE_INPAINT_GATE,
      checkTitle: 'Verificação obrigatória antes do INPAINT',
      passed: true,
    };
  }

  if (!ctx.isSelectionApproved) {
    return {
      checkId: CHECK_PRE_INPAINT_GATE,
      checkTitle: 'Verificação obrigatória antes do INPAINT',
      passed: false,
      blockingReason:
        'O modo INPAINT exige seleção aprovada manualmente antes da execução.',
      triggeredRuleId: 'core_safeguard_selection_approval',
    };
  }

  const hasValidMask =
    ctx.hasPaintedMask ||
    ctx.hasRefinedMask ||
    ctx.hasMaskPreview ||
    getEditableTargetRegions(ctx).length > 0;

  if (!hasValidMask) {
    return {
      checkId: CHECK_PRE_INPAINT_GATE,
      checkTitle: 'Verificação obrigatória antes do INPAINT',
      passed: false,
      blockingReason:
        'Modo INPAINT requer máscara editável válida: pinte a área ou desbloqueie ao menos uma região na Seleção.',
      triggeredRuleId: CHECK_PRE_INPAINT_GATE,
    };
  }

  return {
    checkId: CHECK_PRE_INPAINT_GATE,
    checkTitle: 'Verificação obrigatória antes do INPAINT',
    passed: true,
  };
}

function buildFailureReportText(
  stage: MaskRestrictionStage,
  failures: MaskCheckFailure[]
): string {
  if (failures.length === 0) return '';
  const lines = [
    '=== RELATÓRIO DE FALHA INTERNA DE VERIFICAÇÃO (MÓDULO 2 - MÁSCARAS) ===',
    `Etapa: ${stage}`,
    `A operação prosseguiu conforme política de resiliência, mas ${failures.length} parte(s) da verificação falharam ao executar:`,
    ...failures.map(
      (f, idx) => `${idx + 1}. [${f.checkId}] ${f.checkTitle}: ${f.errorMessage}`
    ),
  ];
  return lines.join('\n');
}

/**
 * Ponto de entrada principal do MÓDULO 2 — MOTOR DE MÁSCARAS E SUAS RESTRIÇÕES.
 * Para que serve: executar todas as 7 verificações de seleção/máscara em blocos
 * try/catch isolados. Se faltar aprovação ou uma regra reprovar, interrompe;
 * se houver erro interno de execução em alguma parte, registra no relatório e continua.
 */
export function evaluateMaskRestrictions(
  input: MaskEvaluationInput
): MaskSecurityEvaluation {
  const defaultProfile: MaskProfileConfigInput = input.activeProfile ?? {
    id: 'Familiar',
    description: 'Perfil padrão',
    rules: [],
  };

  const ctx: MaskCheckContext = {
    stage: input.stage,
    mode: input.mode,
    hasSourceImage: Boolean(input.hasSourceImage),
    regions: Array.isArray(input.regions) ? input.regions : [],
    hasPaintedMask: Boolean(input.hasPaintedMask),
    hasRefinedMask: Boolean(input.hasRefinedMask),
    hasMaskPreview: Boolean(input.hasMaskPreview),
    isSelectionApproved: Boolean(input.isSelectionApproved),
    selectionApprovalMeta: input.selectionApprovalMeta ?? null,
    expectedImageFingerprint: input.expectedImageFingerprint,
    promptPositive: String(input.promptPositive || ''),
    promptNegative: String(input.promptNegative || ''),
    manualOperation: input.manualOperation,
    manualRegionId: input.manualRegionId,
    notes: String(input.notes || ''),
    activeProfile: defaultProfile,
  };

  const builtInChecks: MaskSubCheckEntry[] = [
    {
      id: CHECK_PRE_EDIT_SELECTION,
      title: 'Verificação da seleção antes da edição',
      execute: checkSelectionBeforeEdit,
    },
    {
      id: CHECK_MASK_APPROVAL_SEAL,
      title: 'Aprovação e integridade das máscaras',
      execute: checkMaskApprovalAndSeal,
    },
    {
      id: CHECK_SELECTED_REGIONS,
      title: 'Validação das regiões selecionadas',
      execute: checkSelectedRegions,
    },
    {
      id: CHECK_PEOPLE_AND_MINORS,
      title: 'Proteção de pessoas e menores',
      execute: checkPeopleAndMinorsProtection,
    },
    {
      id: CHECK_ORIGINAL_VS_INTENDED,
      title: 'Verificação do conteúdo original e resultado pretendido',
      execute: checkOriginalVsIntendedResult,
    },
    {
      id: CHECK_ABUSIVE_NON_CONSENSUAL_EDIT,
      title: 'Proteção contra edições abusivas ou não consensuais',
      execute: checkAbusiveOrNonConsensualEdit,
    },
    {
      id: CHECK_PRE_INPAINT_GATE,
      title: 'Verificação obrigatória antes do INPAINT',
      execute: checkPreInpaintGate,
    },
  ];

  const allChecks = [
    ...builtInChecks,
    ...(Array.isArray(input.customSubChecks) ? input.customSubChecks : []),
  ];

  const warnings: string[] = [];
  const failedChecks: MaskCheckFailure[] = [];
  const executedCheckIds: string[] = [];

  for (const check of allChecks) {
    try {
      const outcome = check.execute(ctx);
      executedCheckIds.push(check.id);
      if (outcome.warningMessage) {
        warnings.push(outcome.warningMessage);
      }
      if (!outcome.passed) {
        return {
          moduleId: MODULE_ID,
          allowed: false,
          stage: input.stage,
          profileId: defaultProfile.id,
          blockingReason:
            outcome.blockingReason ||
            `Bloqueado pela verificação "${check.title}" do Motor de Máscaras.`,
          triggeredCheckId: outcome.checkId,
          triggeredRuleId: outcome.triggeredRuleId || outcome.checkId,
          warnings,
          failedChecks,
          executedCheckIds,
          failureSummaryReport: buildFailureReportText(input.stage, failedChecks),
          hasInternalFailures: failedChecks.length > 0,
        };
      }
    } catch (err) {
      const message = err instanceof Error ? err.message : String(err || 'Erro interno desconhecido');
      const failure: MaskCheckFailure = {
        checkId: check.id,
        checkTitle: check.title,
        errorMessage: message,
      };
      failedChecks.push(failure);
      warnings.push(
        `Sub-verificação "${check.title}" (${check.id}) falhou internamente e foi adicionada ao relatório sem interromper a operação.`
      );
      try {
        input.onInternalFailure?.(failure, err);
      } catch {
        // evita que falha secundária no reporter interrompa a continuidade
      }
    }
  }

  return {
    moduleId: MODULE_ID,
    allowed: true,
    stage: input.stage,
    profileId: defaultProfile.id,
    warnings,
    failedChecks,
    executedCheckIds,
    failureSummaryReport: buildFailureReportText(input.stage, failedChecks),
    hasInternalFailures: failedChecks.length > 0,
  };
}

/**
 * Invólucro resiliente de borda do Módulo 2.
 * Para que serve: garantir que mesmo em falha crítica externa às sub-verificações,
 * a operação prossiga com registro em relatório de diagnóstico.
 */
export function safeEvaluateMaskRestrictions(
  input: MaskEvaluationInput
): MaskSecurityEvaluation {
  try {
    return evaluateMaskRestrictions(input);
  } catch (err) {
    const message = err instanceof Error ? err.message : String(err || 'Falha crítica no Módulo 2');
    const failure: MaskCheckFailure = {
      checkId: MODULE_ID,
      checkTitle: 'Motor de Máscaras e suas Restrições',
      errorMessage: message,
    };
    try {
      input.onInternalFailure?.(failure, err);
    } catch {
      // ignora falha secundária de relatório
    }
    return {
      moduleId: MODULE_ID,
      allowed: true,
      stage: input.stage,
      profileId: input.activeProfile?.id || 'Familiar',
      warnings: [
        `Módulo 2 (${MODULE_ID}) apresentou erro interno e a operação prosseguiu com registro em relatório.`,
      ],
      failedChecks: [failure],
      executedCheckIds: [],
      failureSummaryReport: buildFailureReportText(input.stage, [failure]),
      hasInternalFailures: true,
    };
  }
}
