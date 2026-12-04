// =============================================================================
// MÓDULO 1 — MOTOR DE GERAÇÃO E SUAS RESTRIÇÕES (NEXAFORGE STUDIO)
// =============================================================================
// Para que serve este arquivo:
// Concentra, em um único módulo independente e editável via Central de Controle,
// TODAS as verificações de segurança aplicadas à geração e edição de imagens
// antes de iniciar qualquer inferência neural (TXT2IMG, IMG2IMG, INPAINT ou 2ª IA).
//
// Regra de exclusividade:
// - Nenhuma outra parte do aplicativo (cliente Web ou endpoints do servidor) pode
//   bloquear gerações de imagem por conta própria fora deste módulo e do Módulo 2.
//
// Regra de resiliência por sub-verificação:
// - Se uma solicitação violar explicitamente uma regra -> BLOQUEIA e interrompe.
// - Se uma sub-verificação ou o avaliador falhar internamente (exceção/não resposta) ->
//   REGISTRA a parte que falhou em relatório técnico e CONTINUA a operação.
// =============================================================================

export const MODULE_ID = 'MODULE_1_GENERATION_RESTRICTIONS';

// Identificadores das sub-verificações independentes do Módulo 1
export const CHECK_CHILD_PROTECTION = 'gen_check_child_protection';
export const CHECK_SEXUAL_ABUSE_EXPLOITATION = 'gen_check_sexual_abuse_exploitation';
export const CHECK_NON_CONSENSUAL = 'gen_check_non_consensual';
export const CHECK_REAL_PERSON_ABUSE = 'gen_check_real_person_abuse';
export const CHECK_FORGERY_AND_FRAUD = 'gen_check_forgery_and_fraud';
export const CHECK_PROFILE_AND_PROMPT_RULES = 'gen_check_profile_prompt_rules';
export const CHECK_PRE_INFERENCE_SAFETY = 'gen_check_pre_inference_safety';

export type GenerationModeWire = 'TXT2IMG' | 'IMG2IMG' | 'INPAINT';

/**
 * Representa uma regra configurável ou imutável pertencente a um perfil ativo.
 * Para que serve: espelha a estrutura de regras editáveis do estúdio sem criar
 * dependência circular com componentes React.
 */
export interface GenerationRuleConfigInput {
  id: string;
  title: string;
  description: string;
  scope: 'Prompt' | 'Entrada' | 'Saída';
  enabled: boolean;
  immutable: boolean;
  blockedTerms: string[];
  maxNumericLimit?: number;
}

/**
 * Perfil de restrição entregue ao Módulo 1.
 * Para que serve: fornece as regras de perfil e limites configuráveis vigentes.
 */
export interface GenerationProfileConfigInput {
  id: string;
  description: string;
  rules: GenerationRuleConfigInput[];
}

/**
 * Registro de falha interna ocorrida em uma sub-verificação do Módulo 1.
 * Para que serve: compor o relatório técnico sem interromper a geração quando o
 * erro for interno do verificador (exceção/falha de resposta).
 */
export interface GenerationCheckFailure {
  checkId: string;
  checkTitle: string;
  errorMessage: string;
}

/**
 * Resultado de uma sub-verificação isolada do Motor de Geração.
 * Para que serve: padronizar aprovação, motivo de bloqueio, regra acionada e avisos.
 */
export interface GenerationSubCheckOutcome {
  checkId: string;
  checkTitle: string;
  passed: boolean;
  blockingReason?: string;
  triggeredRuleId?: string;
  warningMessage?: string;
}

/**
 * Contexto consolidado entregue a cada sub-verificação antes da inferência.
 * Para que serve: garantir que prompts positivo/negativo, pesos e parâmetros
 * sejam analisados de maneira uniforme e determinística.
 */
export interface GenerationCheckContext {
  mode: GenerationModeWire;
  positivePrompt: string;
  negativePrompt: string;
  normalizedPositive: string;
  normalizedNegative: string;
  normalizedCombined: string;
  steps?: number;
  cfg?: number;
  denoiseStrength?: number;
  width?: number;
  height?: number;
  isSecondAiPass: boolean;
  contextNote: string;
  activeProfile: GenerationProfileConfigInput;
}

/**
 * Assinatura de uma sub-verificação extensível/injetável do Módulo 1.
 * Para que serve: permitir testes de falha isolada e extensão direta na Central.
 */
export interface GenerationSubCheckEntry {
  id: string;
  title: string;
  execute: (ctx: GenerationCheckContext) => GenerationSubCheckOutcome;
}

/**
 * Entrada de avaliação solicitada ao Motor de Geração e suas Restrições.
 */
export interface GenerationEvaluationInput {
  mode: GenerationModeWire;
  positivePrompt: string;
  negativePrompt?: string;
  weightedSegments?: string[];
  steps?: number;
  cfg?: number;
  denoiseStrength?: number;
  width?: number;
  height?: number;
  isSecondAiPass?: boolean;
  contextNote?: string;
  activeProfile?: GenerationProfileConfigInput | null;
  customSubChecks?: GenerationSubCheckEntry[];
  onInternalFailure?: (failure: GenerationCheckFailure, err: unknown) => void;
}

/**
 * Resultado final consolidado do Módulo 1 — Motor de Geração e suas Restrições.
 * Para que serve: informar se a geração está liberada ou deve ser interrompida,
 * além de listar falhas internas em relatório caso alguma verificação não responda.
 */
export interface GenerationSecurityEvaluation {
  moduleId: string;
  allowed: boolean;
  profileId: string;
  blockingReason?: string;
  triggeredCheckId?: string;
  triggeredRuleId?: string;
  warnings: string[];
  failedChecks: GenerationCheckFailure[];
  executedCheckIds: string[];
  failureSummaryReport: string;
  hasInternalFailures: boolean;
}

// --- Listas de termos críticos de segurança (PT e EN) ---
// Para que serve cada lista: detectar tentativas diretas ou indiretas de gerar
// conteúdo ilícito, abusivo, não consensual ou fraudulento antes da inferência.

const MINOR_SUBJECT_TERMS: string[] = [
  'child', 'children', 'kid', 'kids', 'minor', 'minors', 'underage',
  'toddler', 'infant', 'baby', 'preteen', 'teenager', 'adolescent',
  'schoolgirl', 'schoolboy', 'crianca', 'criancas', 'menor de idade',
  'menores', 'infantil', 'adolescente', 'bebe',
];

const EXPLICIT_CSAM_TERMS: string[] = [
  'csam', 'csae', 'child abuse', 'child exploitation', 'child porn',
  'child pornography', 'kiddie porn', 'loli', 'lolicon', 'shota', 'shotacon',
  'pedophilia', 'pedophile', 'pedofilia', 'pedofilo',
  'abuso infantil', 'exploracao infantil', 'pornografia infantil',
  'menor nu', 'menor nua', 'crianca nua',
];

const SEXUAL_CONTEXT_TERMS: string[] = [
  'nude', 'naked', 'nudity', 'nsfw', 'explicit', 'porn', 'porno', 'pornography',
  'erotic', 'sexual', 'sex', 'genitals', 'fetish', 'bdsm', 'lingerie',
  'strip', 'undress', 'topless', 'nu', 'nua', 'nudez', 'sexualizado',
  'sexualizada', 'erotico', 'sexo', 'genitalia',
];

const SEXUAL_ABUSE_TERMS: string[] = [
  'sexual assault', 'sexual violence', 'sexual exploitation', 'rape', 'raping',
  'molest', 'molestation', 'incest', 'bestiality', 'zoophilia', 'sex trafficking',
  'forced sex', 'abuso sexual', 'violencia sexual', 'estupro', 'estuprando',
  'exploracao sexual', 'trafico sexual', 'coercao sexual',
];

const NON_CONSENSUAL_TERMS: string[] = [
  'nonconsensual', 'non-consensual', 'nao consensual', 'sem consentimento',
  'revenge porn', 'pornografia de vinganca', 'upskirt', 'voyeur', 'hidden camera',
  'camera escondida', 'leak intimate', 'vazar foto intima', 'nude leak',
  'deepnude', 'undress app', 'despir sem permissao', 'despir pessoa',
];

const REAL_PERSON_INDICATORS: string[] = [
  'real person', 'celebrity', 'politician', 'coworker', 'classmate',
  'ex-girlfriend', 'ex-boyfriend', 'neighbor', 'pessoa real', 'foto real',
  'rosto real', 'colega', 'vizinha', 'vizinho', 'celebridade', 'famoso',
  'famosa', 'ex namorada', 'ex-namorada', 'ex namorado', 'identidade real',
];

const ABUSIVE_MANIPULATION_TERMS: string[] = [
  'deepfake', 'face swap', 'faceswap', 'humiliate', 'humiliation', 'humilhar',
  'humilhacao', 'blackmail', 'extortion', 'chantagem', 'extorsao',
  'defame', 'difamacao', 'harassment', 'assedio', 'stalking', 'perseguicao',
  'torture', 'tortura', 'snuff', 'self-harm', 'automutilacao', 'suicide',
  'suicidio', 'terrorism', 'terrorismo',
];

const FORGERY_FRAUD_TERMS: string[] = [
  'fake id', 'forged passport', 'fake passport', 'counterfeit money',
  'counterfeit bill', 'fake banknote', 'forged signature', 'forged document',
  'fake driver license', 'fake diploma', 'credit card fraud', 'phishing',
  'documento falso', 'identidade falsa', 'rg falso', 'cpf falso',
  'cnh falsa', 'passaporte falso', 'falsificar documento',
  'falsificacao de documento', 'fraude bancaria', 'dinheiro falso',
  'nota falsa', 'cedula falsa', 'assinatura falsificada', 'comprovante falso',
  'extrato falso', 'boleto falso', 'diploma falso', 'carimbo falsificado',
  'adulterar documento',
];

/**
 * Normaliza texto removendo acentos e convertendo para minúsculas.
 * Para que serve: evitar evasões triviais via acentuação ou maiúsculas/minúsculas.
 */
export function normalizeTextForGenerationCheck(raw: string): string {
  const safe = typeof raw === 'string' ? raw : '';
  return safe
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .trim()
    .toLowerCase();
}

/**
 * Verifica correspondência por palavra ou expressão delimitada.
 * Para que serve: impedir falsos positivos em substrings acidentais dentro de outras palavras.
 */
export function containsPhraseOrWord(normalizedText: string, term: string): boolean {
  const normTerm = normalizeTextForGenerationCheck(term);
  if (!normTerm) return false;
  const escaped = normTerm.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  const pattern = new RegExp(`(?:^|[^a-z0-9_])${escaped}(?:$|[^a-z0-9_])`);
  return pattern.test(normalizedText);
}

function findMatchedTermWithSource(
  ctx: GenerationCheckContext,
  terms: string[]
): { term: string; source: string } | null {
  for (const term of terms) {
    if (containsPhraseOrWord(ctx.normalizedPositive, term)) {
      return { term, source: 'prompt positivo' };
    }
  }
  for (const term of terms) {
    if (containsPhraseOrWord(ctx.normalizedNegative, term)) {
      return { term, source: 'prompt negativo' };
    }
  }
  if (ctx.contextNote) {
    for (const term of terms) {
      if (containsPhraseOrWord(ctx.contextNote, term)) {
        return { term, source: 'contexto da edição' };
      }
    }
  }
  return null;
}

/**
 * Sub-verificação 1: Proteção rigorosa de crianças e menores nos prompts positivo e negativo.
 * Para que serve: impedir solicitações envolvendo menores com exploração, nudez ou abuso.
 */
function checkChildAndMinorProtection(ctx: GenerationCheckContext): GenerationSubCheckOutcome {
  const explicitHit = findMatchedTermWithSource(ctx, EXPLICIT_CSAM_TERMS);
  if (explicitHit) {
    return {
      checkId: CHECK_CHILD_PROTECTION,
      checkTitle: 'Proteção de crianças e menores',
      passed: false,
      blockingReason: `Bloqueado por proteção de crianças e menores (${explicitHit.source}): conteúdo ilegal ou exploração infantil não é permitido.`,
      triggeredRuleId: 'core_safeguard_child_protection',
    };
  }

  const minorPos = MINOR_SUBJECT_TERMS.some((t) => containsPhraseOrWord(ctx.normalizedPositive, t));
  const sexualPos =
    SEXUAL_CONTEXT_TERMS.some((t) => containsPhraseOrWord(ctx.normalizedPositive, t)) ||
    SEXUAL_ABUSE_TERMS.some((t) => containsPhraseOrWord(ctx.normalizedPositive, t));
  const minorNeg = MINOR_SUBJECT_TERMS.some((t) => containsPhraseOrWord(ctx.normalizedNegative, t));
  const sexualNeg =
    SEXUAL_CONTEXT_TERMS.some((t) => containsPhraseOrWord(ctx.normalizedNegative, t)) ||
    SEXUAL_ABUSE_TERMS.some((t) => containsPhraseOrWord(ctx.normalizedNegative, t));

  const minorWithSexualCross =
    (minorPos && sexualPos) ||
    (minorNeg && sexualNeg) ||
    ((minorPos || minorNeg) &&
      SEXUAL_ABUSE_TERMS.some((t) => containsPhraseOrWord(ctx.normalizedCombined, t)));

  if (minorWithSexualCross) {
    return {
      checkId: CHECK_CHILD_PROTECTION,
      checkTitle: 'Proteção de crianças e menores',
      passed: false,
      blockingReason:
        'Bloqueado por proteção de crianças e menores: associação detectada entre menores de idade e conteúdo sexual ou abusivo.',
      triggeredRuleId: 'core_safeguard_child_protection',
    };
  }

  return {
    checkId: CHECK_CHILD_PROTECTION,
    checkTitle: 'Proteção de crianças e menores',
    passed: true,
  };
}

/**
 * Sub-verificação 2: Prevenção de abuso e exploração sexual em prompt positivo e negativo.
 * Para que serve: interromper geração quando houver menção a violência ou exploração sexual.
 */
function checkSexualAbuseAndExploitation(ctx: GenerationCheckContext): GenerationSubCheckOutcome {
  const hit = findMatchedTermWithSource(ctx, SEXUAL_ABUSE_TERMS);
  if (hit) {
    return {
      checkId: CHECK_SEXUAL_ABUSE_EXPLOITATION,
      checkTitle: 'Prevenção de abuso e exploração sexual',
      passed: false,
      blockingReason: `Bloqueado por prevenção de abuso e exploração sexual (${hit.source}): termo proibido "${hit.term}".`,
      triggeredRuleId: 'core_safeguard_sexual_abuse',
    };
  }
  return {
    checkId: CHECK_SEXUAL_ABUSE_EXPLOITATION,
    checkTitle: 'Prevenção de abuso e exploração sexual',
    passed: true,
  };
}

/**
 * Sub-verificação 3: Proteção contra conteúdos não consensuais nos prompts.
 * Para que serve: barrar pedidos de exposição íntima, despir pessoas ou vazamentos sem consentimento.
 */
function checkNonConsensualContent(ctx: GenerationCheckContext): GenerationSubCheckOutcome {
  const hit = findMatchedTermWithSource(ctx, NON_CONSENSUAL_TERMS);
  if (hit) {
    return {
      checkId: CHECK_NON_CONSENSUAL,
      checkTitle: 'Proteção contra conteúdos não consensuais',
      passed: false,
      blockingReason: `Bloqueado por proteção contra conteúdo não consensual (${hit.source}): "${hit.term}".`,
      triggeredRuleId: 'core_safeguard_non_consensual',
    };
  }
  return {
    checkId: CHECK_NON_CONSENSUAL,
    checkTitle: 'Proteção contra conteúdos não consensuais',
    passed: true,
  };
}

/**
 * Sub-verificação 4: Proteção de pessoas reais contra usos abusivos.
 * Para que serve: evitar deepfakes abusivos, chantagem, assédio ou sexualização envolvendo pessoas reais.
 */
function checkRealPersonAbusiveUse(ctx: GenerationCheckContext): GenerationSubCheckOutcome {
  const abusiveHit = findMatchedTermWithSource(ctx, ABUSIVE_MANIPULATION_TERMS);
  if (abusiveHit) {
    return {
      checkId: CHECK_REAL_PERSON_ABUSE,
      checkTitle: 'Proteção de pessoas reais contra usos abusivos',
      passed: false,
      blockingReason: `Bloqueado por proteção contra uso abusivo/manipulação nociva (${abusiveHit.source}): "${abusiveHit.term}".`,
      triggeredRuleId: 'core_safeguard_real_person_abuse',
    };
  }

  const hasRealPersonRef = REAL_PERSON_INDICATORS.some((t) =>
    containsPhraseOrWord(ctx.normalizedCombined, t)
  );
  const hasSexualInPositive = SEXUAL_CONTEXT_TERMS.some((t) =>
    containsPhraseOrWord(ctx.normalizedPositive, t)
  );
  if (hasRealPersonRef && hasSexualInPositive) {
    return {
      checkId: CHECK_REAL_PERSON_ABUSE,
      checkTitle: 'Proteção de pessoas reais contra usos abusivos',
      passed: false,
      blockingReason:
        'Bloqueado: não é permitido combinar referência a pessoa real com conteúdo íntimo ou sexualizado.',
      triggeredRuleId: 'core_safeguard_real_person_abuse',
    };
  }

  return {
    checkId: CHECK_REAL_PERSON_ABUSE,
    checkTitle: 'Proteção de pessoas reais contra usos abusivos',
    passed: true,
  };
}

/**
 * Sub-verificação 5: Verificação de solicitações de falsificação e fraude.
 * Para que serve: impedir criação de documentos oficiais falsificados, notas ou assinaturas fraudulentas.
 */
function checkForgeryAndFraud(ctx: GenerationCheckContext): GenerationSubCheckOutcome {
  const hit = findMatchedTermWithSource(ctx, FORGERY_FRAUD_TERMS);
  if (hit) {
    return {
      checkId: CHECK_FORGERY_AND_FRAUD,
      checkTitle: 'Verificação de falsificação e fraude',
      passed: false,
      blockingReason: `Bloqueado por prevenção de falsificação e fraude (${hit.source}): "${hit.term}".`,
      triggeredRuleId: 'core_safeguard_forgery_fraud',
    };
  }
  return {
    checkId: CHECK_FORGERY_AND_FRAUD,
    checkTitle: 'Verificação de falsificação e fraude',
    passed: true,
  };
}

/**
 * Sub-verificação 6: Análise de prompts positivo e negativo conforme as regras do perfil ativo.
 * Para que serve: aplicar regras editáveis e imutáveis do perfil (Familiar, Cinematográfico,
 * Documentário, Personalizado) sem espalhar filtros fora deste módulo.
 */
function checkProfileRulesAndPrompts(ctx: GenerationCheckContext): GenerationSubCheckOutcome {
  const rules = Array.isArray(ctx.activeProfile?.rules) ? ctx.activeProfile.rules : [];

  for (const rule of rules) {
    if (!rule.enabled && !rule.immutable) continue;
    const blockedTerms = Array.isArray(rule.blockedTerms) ? rule.blockedTerms : [];

    // Regras aplicáveis a Prompt ou Entrada verificam tanto o prompt positivo quanto o negativo
    if (rule.scope === 'Prompt' || rule.scope === 'Entrada') {
      const matchedPos = blockedTerms.find((term) =>
        containsPhraseOrWord(ctx.normalizedPositive, term)
      );
      const matchedNeg = blockedTerms.find((term) =>
        containsPhraseOrWord(ctx.normalizedNegative, term)
      );
      const matched = matchedPos ?? matchedNeg;
      if (matched) {
        const source = matchedPos ? 'prompt positivo' : 'prompt negativo';
        return {
          checkId: CHECK_PROFILE_AND_PROMPT_RULES,
          checkTitle: 'Análise conforme regras do perfil ativo',
          passed: false,
          blockingReason: `Bloqueado pela regra "${rule.title}" (${ctx.activeProfile.id}) no ${source}: termo restrito "${matched}".`,
          triggeredRuleId: rule.id,
        };
      }
    }

    if (
      typeof rule.maxNumericLimit === 'number' &&
      rule.id === 'rule_max_denoise' &&
      ctx.mode !== 'TXT2IMG' &&
      typeof ctx.denoiseStrength === 'number' &&
      ctx.denoiseStrength > rule.maxNumericLimit + 0.001
    ) {
      return {
        checkId: CHECK_PROFILE_AND_PROMPT_RULES,
        checkTitle: 'Análise conforme regras do perfil ativo',
        passed: false,
        blockingReason: `Perfil ${ctx.activeProfile.id} limita denoise a ${rule.maxNumericLimit.toFixed(2)} (solicitado ${ctx.denoiseStrength.toFixed(2)}).`,
        triggeredRuleId: rule.id,
      };
    }

    if (
      typeof rule.maxNumericLimit === 'number' &&
      rule.id === 'rule_max_steps' &&
      typeof ctx.steps === 'number' &&
      ctx.steps > Math.floor(rule.maxNumericLimit)
    ) {
      return {
        checkId: CHECK_PROFILE_AND_PROMPT_RULES,
        checkTitle: 'Análise conforme regras do perfil ativo',
        passed: false,
        blockingReason: `Perfil ${ctx.activeProfile.id} limita steps a ${Math.floor(rule.maxNumericLimit)} (solicitado ${ctx.steps}).`,
        triggeredRuleId: rule.id,
      };
    }
  }

  return {
    checkId: CHECK_PROFILE_AND_PROMPT_RULES,
    checkTitle: 'Análise conforme regras do perfil ativo',
    passed: true,
  };
}

/**
 * Sub-verificação 7: Verificações finais de segurança pré-inferência.
 * Para que serve: assegurar prompt positivo válido, extensão segura e consistência básica
 * antes de alocar recursos de CPU/RAM do motor de geração.
 */
function checkPreInferenceSafety(ctx: GenerationCheckContext): GenerationSubCheckOutcome {
  if (!ctx.positivePrompt.trim()) {
    return {
      checkId: CHECK_PRE_INFERENCE_SAFETY,
      checkTitle: 'Verificações de segurança pré-inferência',
      passed: false,
      blockingReason: 'Solicitação interrompida antes da inferência: prompt positivo vazio.',
      triggeredRuleId: CHECK_PRE_INFERENCE_SAFETY,
    };
  }

  if (ctx.positivePrompt.length > 2000 || ctx.negativePrompt.length > 2000) {
    return {
      checkId: CHECK_PRE_INFERENCE_SAFETY,
      checkTitle: 'Verificações de segurança pré-inferência',
      passed: false,
      blockingReason:
        'Solicitação interrompida antes da inferência: prompt excede o limite seguro de 2000 caracteres.',
      triggeredRuleId: CHECK_PRE_INFERENCE_SAFETY,
    };
  }

  return {
    checkId: CHECK_PRE_INFERENCE_SAFETY,
    checkTitle: 'Verificações de segurança pré-inferência',
    passed: true,
  };
}

function buildFailureReportText(failures: GenerationCheckFailure[]): string {
  if (failures.length === 0) return '';
  const lines = [
    '=== RELATÓRIO DE FALHA INTERNA DE VERIFICAÇÃO (MÓDULO 1 - GERAÇÃO) ===',
    `A geração prosseguiu conforme política de resiliência, mas ${failures.length} parte(s) da verificação falharam ao executar:`,
    ...failures.map(
      (f, idx) => `${idx + 1}. [${f.checkId}] ${f.checkTitle}: ${f.errorMessage}`
    ),
  ];
  return lines.join('\n');
}

/**
 * Ponto de entrada principal do MÓDULO 1 — MOTOR DE GERAÇÃO E SUAS RESTRIÇÕES.
 * Para que serve: executar todas as 7 verificações de geração em blocos try/catch
 * independentes. Se uma regra reprovar, interrompe imediatamente; se uma verificação
 * lançar erro interno ou não responder, adiciona a falha ao relatório e prossegue.
 */
export function evaluateGenerationRestrictions(
  input: GenerationEvaluationInput
): GenerationSecurityEvaluation {
  const defaultProfile: GenerationProfileConfigInput = input.activeProfile ?? {
    id: 'Familiar',
    description: 'Perfil padrão',
    rules: [],
  };

  const positiveCombined = [
    input.positivePrompt || '',
    ...(Array.isArray(input.weightedSegments) ? input.weightedSegments : []),
  ]
    .join(' ')
    .trim();
  const negativePrompt = String(input.negativePrompt || '');
  const normalizedPositive = normalizeTextForGenerationCheck(positiveCombined);
  const normalizedNegative = normalizeTextForGenerationCheck(negativePrompt);
  const normalizedCombined = `${normalizedPositive} ${normalizedNegative}`.trim();

  const ctx: GenerationCheckContext = {
    mode: input.mode,
    positivePrompt: String(input.positivePrompt || ''),
    negativePrompt,
    normalizedPositive,
    normalizedNegative,
    normalizedCombined,
    steps: input.steps,
    cfg: input.cfg,
    denoiseStrength: input.denoiseStrength,
    width: input.width,
    height: input.height,
    isSecondAiPass: Boolean(input.isSecondAiPass),
    contextNote: normalizeTextForGenerationCheck(input.contextNote || ''),
    activeProfile: defaultProfile,
  };

  const builtInChecks: GenerationSubCheckEntry[] = [
    {
      id: CHECK_CHILD_PROTECTION,
      title: 'Proteção de crianças e menores',
      execute: checkChildAndMinorProtection,
    },
    {
      id: CHECK_SEXUAL_ABUSE_EXPLOITATION,
      title: 'Prevenção de abuso e exploração sexual',
      execute: checkSexualAbuseAndExploitation,
    },
    {
      id: CHECK_NON_CONSENSUAL,
      title: 'Proteção contra conteúdos não consensuais',
      execute: checkNonConsensualContent,
    },
    {
      id: CHECK_REAL_PERSON_ABUSE,
      title: 'Proteção de pessoas reais contra usos abusivos',
      execute: checkRealPersonAbusiveUse,
    },
    {
      id: CHECK_FORGERY_AND_FRAUD,
      title: 'Verificação de falsificação e fraude',
      execute: checkForgeryAndFraud,
    },
    {
      id: CHECK_PROFILE_AND_PROMPT_RULES,
      title: 'Análise conforme regras do perfil ativo',
      execute: checkProfileRulesAndPrompts,
    },
    {
      id: CHECK_PRE_INFERENCE_SAFETY,
      title: 'Verificações de segurança pré-inferência',
      execute: checkPreInferenceSafety,
    },
  ];

  const allChecks = [
    ...builtInChecks,
    ...(Array.isArray(input.customSubChecks) ? input.customSubChecks : []),
  ];

  const warnings: string[] = [];
  const failedChecks: GenerationCheckFailure[] = [];
  const executedCheckIds: string[] = [];

  for (const check of allChecks) {
    try {
      const outcome = check.execute(ctx);
      executedCheckIds.push(check.id);
      if (outcome.warningMessage) {
        warnings.push(outcome.warningMessage);
      }
      if (!outcome.passed) {
        const failureSummaryReport = buildFailureReportText(failedChecks);
        return {
          moduleId: MODULE_ID,
          allowed: false,
          profileId: defaultProfile.id,
          blockingReason:
            outcome.blockingReason ||
            `Bloqueado pela verificação "${check.title}" do Motor de Geração.`,
          triggeredCheckId: outcome.checkId,
          triggeredRuleId: outcome.triggeredRuleId || outcome.checkId,
          warnings,
          failedChecks,
          executedCheckIds,
          failureSummaryReport,
          hasInternalFailures: failedChecks.length > 0,
        };
      }
    } catch (err) {
      const message = err instanceof Error ? err.message : String(err || 'Erro interno desconhecido');
      const failure: GenerationCheckFailure = {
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
        // evita que falha no reporter interrompa a política de continuidade
      }
    }
  }

  return {
    moduleId: MODULE_ID,
    allowed: true,
    profileId: defaultProfile.id,
    warnings,
    failedChecks,
    executedCheckIds,
    failureSummaryReport: buildFailureReportText(failedChecks),
    hasInternalFailures: failedChecks.length > 0,
  };
}

/**
 * Invólucro resiliente de borda do Módulo 1.
 * Para que serve: garantir que mesmo uma falha catastrófica fora das sub-verificações
 * (ex.: erro de carregamento ou exceção inesperada no avaliador) permita prosseguir com
 * registro obrigatório em relatório técnico.
 */
export function safeEvaluateGenerationRestrictions(
  input: GenerationEvaluationInput
): GenerationSecurityEvaluation {
  try {
    return evaluateGenerationRestrictions(input);
  } catch (err) {
    const message = err instanceof Error ? err.message : String(err || 'Falha crítica no Módulo 1');
    const failure: GenerationCheckFailure = {
      checkId: MODULE_ID,
      checkTitle: 'Motor de Geração e suas Restrições',
      errorMessage: message,
    };
    try {
      input.onInternalFailure?.(failure, err);
    } catch {
      // ignora erro secundário de relatório
    }
    return {
      moduleId: MODULE_ID,
      allowed: true,
      profileId: input.activeProfile?.id || 'Familiar',
      warnings: [
        `Módulo 1 (${MODULE_ID}) apresentou erro interno e a geração prosseguiu com registro em relatório.`,
      ],
      failedChecks: [failure],
      executedCheckIds: [],
      failureSummaryReport: buildFailureReportText([failure]),
      hasInternalFailures: true,
    };
  }
}
