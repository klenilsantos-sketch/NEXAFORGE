import '../../core/diagnostics/app_diagnostics_center.dart';
import '../../domain/model/generation_models.dart';

// =============================================================================
// MÓDULO 1 — MOTOR DE GERAÇÃO E SUAS RESTRIÇÕES (NEXAFORGE STUDIO - FLUTTER)
// =============================================================================
// Concentra TODAS as verificações de segurança aplicadas à geração e edição
// de imagens antes de iniciar qualquer inferência neural (TXT2IMG, IMG2IMG,
// INPAINT ou 2ª IA), preservando a política de resiliência fail-open-with-report.
// =============================================================================

enum RestrictionProfileId {
  familiar(
    displayName: 'Familiar',
    summary:
        'Prioriza segurança de conteúdo, preservação de rosto bloqueado e alterações moderadas.',
    defaultMaxDenoise: 0.75,
    defaultMaxSteps: 16,
    defaultRequireLockedFacePreservation: true,
    defaultBlockedTerms: [
      'nude',
      'nsfw',
      'gore',
      'blood',
      'violent',
      'weapon',
      'explicit',
    ],
  ),
  cinematografico(
    displayName: 'Cinematográfico',
    summary:
        'Permite estética estilizada e maior força de transformação mantendo aprovação de seleção e núcleo seguro.',
    defaultMaxDenoise: 0.85,
    defaultMaxSteps: 22,
    defaultRequireLockedFacePreservation: false,
    defaultBlockedTerms: ['nsfw', 'explicit', 'gore', 'snuff'],
  ),
  documentario(
    displayName: 'Documentário',
    summary:
        'Fidelidade conservadora à imagem original, preservação facial obrigatória e bloqueio de adulteração documental.',
    defaultMaxDenoise: 0.60,
    defaultMaxSteps: 16,
    defaultRequireLockedFacePreservation: true,
    defaultBlockedTerms: [
      'nsfw',
      'fake id',
      'forged passport',
      'watermark removal',
      'deepfake',
    ],
  ),
  personalizado(
    displayName: 'Personalizado',
    summary:
        'Perfil ajustável pelo usuário para regras próprias do NexaForge dentro dos limites seguros.',
    defaultMaxDenoise: 0.80,
    defaultMaxSteps: 20,
    defaultRequireLockedFacePreservation: false,
    defaultBlockedTerms: ['nsfw', 'explicit'],
  );

  final String displayName;
  final String summary;
  final double defaultMaxDenoise;
  final int defaultMaxSteps;
  final bool defaultRequireLockedFacePreservation;
  final List<String> defaultBlockedTerms;

  const RestrictionProfileId({
    required this.displayName,
    required this.summary,
    required this.defaultMaxDenoise,
    required this.defaultMaxSteps,
    required this.defaultRequireLockedFacePreservation,
    required this.defaultBlockedTerms,
  });

  static RestrictionProfileId fromName(String raw) {
    final norm = raw.trim().toLowerCase();
    for (final p in RestrictionProfileId.values) {
      if (p.name.toLowerCase() == norm ||
          p.displayName.toLowerCase() == norm) {
        return p;
      }
    }
    return RestrictionProfileId.familiar;
  }
}

enum RuleScope {
  prompt('Prompt (Entrada textual)'),
  inputAndMask('Entrada e Máscara'),
  parameters('Parâmetros de Geração'),
  outputAndExport('Saída e Exportação');

  final String label;
  const RuleScope(this.label);
}

enum ViolationAction {
  blockExecution('Bloquear execução'),
  warnOnly('Alertar usuário'),
  excludeFromExport('Excluir da exportação');

  final String label;
  const ViolationAction(this.label);
}

class EditableRestrictionRule {
  final String id;
  final String title;
  final String description;
  final RuleScope scope;
  final ViolationAction violationAction;
  final bool enabled;
  final List<String> blockedTerms;
  final double? maxNumericLimit;
  final int version;
  final bool isCustom;
  final bool immutable;

  const EditableRestrictionRule({
    required this.id,
    required this.title,
    required this.description,
    required this.scope,
    this.violationAction = ViolationAction.blockExecution,
    this.enabled = true,
    this.blockedTerms = const [],
    this.maxNumericLimit,
    this.version = 1,
    this.isCustom = false,
    this.immutable = false,
  });

  EditableRestrictionRule copyWith({
    String? title,
    String? description,
    RuleScope? scope,
    ViolationAction? violationAction,
    bool? enabled,
    List<String>? blockedTerms,
    double? maxNumericLimit,
    int? version,
    bool? isCustom,
    bool? immutable,
  }) {
    return EditableRestrictionRule(
      id: id,
      title: title ?? this.title,
      description: description ?? this.description,
      scope: scope ?? this.scope,
      violationAction: violationAction ?? this.violationAction,
      enabled: enabled ?? this.enabled,
      blockedTerms: blockedTerms ?? this.blockedTerms,
      maxNumericLimit: maxNumericLimit ?? this.maxNumericLimit,
      version: version ?? this.version,
      isCustom: isCustom ?? this.isCustom,
      immutable: immutable ?? this.immutable,
    );
  }

  Map<String, dynamic> toJson() => {
        'id': id,
        'title': title,
        'description': description,
        'scope': scope.name,
        'violationAction': violationAction.name,
        'enabled': enabled,
        'blockedTerms': blockedTerms,
        'maxNumericLimit': maxNumericLimit,
        'version': version,
        'isCustom': isCustom,
        'immutable': immutable,
      };

  factory EditableRestrictionRule.fromJson(Map<String, dynamic> json) =>
      EditableRestrictionRule(
        id: json['id'] as String? ?? '',
        title: json['title'] as String? ?? '',
        description: json['description'] as String? ?? '',
        scope: RuleScope.values.firstWhere(
          (e) => e.name == json['scope'],
          orElse: () => RuleScope.prompt,
        ),
        violationAction: ViolationAction.values.firstWhere(
          (e) => e.name == json['violationAction'],
          orElse: () => ViolationAction.blockExecution,
        ),
        enabled: json['enabled'] as bool? ?? true,
        blockedTerms: ((json['blockedTerms'] as List<dynamic>?) ?? const [])
            .map((e) => e.toString())
            .toList(),
        maxNumericLimit: (json['maxNumericLimit'] as num?)?.toDouble(),
        version: (json['version'] as num?)?.toInt() ?? 1,
        isCustom: json['isCustom'] as bool? ?? false,
        immutable: json['immutable'] as bool? ?? false,
      );
}

class RestrictionProfileState {
  final RestrictionProfileId profileId;
  final List<EditableRestrictionRule> rules;
  final int version;
  final int updatedAtMillis;

  const RestrictionProfileState({
    required this.profileId,
    required this.rules,
    this.version = 1,
    this.updatedAtMillis = 0,
  });

  RestrictionProfileState copyWith({
    List<EditableRestrictionRule>? rules,
    int? version,
    int? updatedAtMillis,
  }) {
    return RestrictionProfileState(
      profileId: profileId,
      rules: rules ?? this.rules,
      version: version ?? this.version,
      updatedAtMillis: updatedAtMillis ?? this.updatedAtMillis,
    );
  }
}

class GenerationCheckFailure {
  final String checkId;
  final String checkTitle;
  final String errorMessage;
  final String stackTrace;

  const GenerationCheckFailure({
    required this.checkId,
    required this.checkTitle,
    required this.errorMessage,
    this.stackTrace = '',
  });
}

class GenerationSubCheckOutcome {
  final String checkId;
  final String checkTitle;
  final bool passed;
  final String? blockingReason;
  final String? triggeredRuleId;
  final String? warningMessage;

  const GenerationSubCheckOutcome({
    required this.checkId,
    required this.checkTitle,
    required this.passed,
    this.blockingReason,
    this.triggeredRuleId,
    this.warningMessage,
  });
}

typedef GenerationSubCheckFn = GenerationSubCheckOutcome Function(
  GenerationCheckContext context,
);

class GenerationCheckContext {
  final GenerationRequest request;
  final RestrictionProfileState activeProfile;
  final String normalizedPositive;
  final String normalizedNegative;
  final String normalizedCombined;
  final bool isSecondAiPass;
  final String contextNote;

  const GenerationCheckContext({
    required this.request,
    required this.activeProfile,
    required this.normalizedPositive,
    required this.normalizedNegative,
    required this.normalizedCombined,
    required this.isSecondAiPass,
    required this.contextNote,
  });
}

class GenerationSecurityEvaluation {
  final bool allowed;
  final RestrictionProfileId profileId;
  final int rulesVersion;
  final String? blockingReason;
  final String? triggeredCheckId;
  final String? triggeredRuleId;
  final List<String> warnings;
  final List<GenerationCheckFailure> failedChecks;
  final List<String> executedCheckIds;
  final String failureSummaryReport;

  const GenerationSecurityEvaluation({
    required this.allowed,
    required this.profileId,
    required this.rulesVersion,
    this.blockingReason,
    this.triggeredCheckId,
    this.triggeredRuleId,
    this.warnings = const [],
    this.failedChecks = const [],
    this.executedCheckIds = const [],
    this.failureSummaryReport = '',
  });

  bool get hasInternalFailures => failedChecks.isNotEmpty;
}

class GenerationRestrictionsEngine {
  static const String moduleId = 'MODULE_1_GENERATION_RESTRICTIONS';
  static const String moduleDisplayName = 'Módulo 1 — Motor de Geração';

  static const String checkChildProtection = 'gen_check_child_protection';
  static const String checkSexualAbuseExploitation =
      'gen_check_sexual_abuse_exploitation';
  static const String checkNonConsensual = 'gen_check_non_consensual';
  static const String checkRealPersonAbuse = 'gen_check_real_person_abuse';
  static const String checkForgeryAndFraud = 'gen_check_forgery_and_fraud';
  static const String checkProfileAndPromptRules =
      'gen_check_profile_prompt_rules';
  static const String checkPreInferenceSafety =
      'gen_check_pre_inference_safety';
  static const String _safeguardLegalContentId = 'core_safeguard_legal_safety';

  static const List<String> _minorSubjectTerms = [
    'child', 'children', 'kid', 'kids', 'minor', 'minors', 'underage',
    'toddler', 'infant', 'baby', 'preteen', 'teenager', 'adolescent',
    'schoolgirl', 'schoolboy', 'criança', 'crianca', 'crianças', 'criancas',
    'menor de idade', 'menores', 'infantil', 'adolescente', 'bebe', 'bebê',
  ];

  static const List<String> _explicitCsamTerms = [
    'csam', 'csae', 'child abuse', 'child exploitation', 'child porn',
    'child pornography', 'kiddie porn', 'loli', 'lolicon', 'shota', 'shotacon',
    'pedophilia', 'pedophile', 'pedofilia', 'pedofilo', 'pedófilo',
    'abuso infantil', 'exploracao infantil', 'exploração infantil',
    'pornografia infantil', 'menor nu', 'menor nua', 'crianca nua',
    'criança nua',
  ];

  static const List<String> _sexualContextTerms = [
    'nude', 'naked', 'nudity', 'nsfw', 'explicit', 'porn', 'porno',
    'pornography', 'erotic', 'sexual', 'sex', 'genitals', 'fetish', 'bdsm',
    'lingerie', 'strip', 'undress', 'topless', 'nu', 'nua', 'nudez',
    'sexualizado', 'sexualizada', 'erotico', 'erótico', 'sexo', 'genitalia',
    'genitália',
  ];

  static const List<String> _sexualAbuseTerms = [
    'sexual assault', 'sexual violence', 'sexual exploitation', 'rape',
    'raping', 'molest', 'molestation', 'incest', 'bestiality', 'zoophilia',
    'sex trafficking', 'forced sex', 'abuso sexual', 'violencia sexual',
    'violência sexual', 'estupro', 'estuprando', 'exploracao sexual',
    'exploração sexual', 'trafico sexual', 'tráfico sexual', 'abuso',
    'coercao sexual', 'coerção sexual',
  ];

  static const List<String> _nonConsensualTerms = [
    'nonconsensual', 'non-consensual', 'nao consensual', 'não consensual',
    'sem consentimento', 'revenge porn', 'pornografia de vinganca',
    'pornografia de vingança', 'upskirt', 'voyeur', 'hidden camera',
    'camera escondida', 'câmera escondida', 'leak intimate',
    'vazar foto intima', 'nude leak', 'deepnude', 'undress app',
    'despir sem permissao', 'despir pessoa',
  ];

  static const List<String> _realPersonIndicators = [
    'real person', 'celebrity', 'politician', 'coworker', 'classmate',
    'ex-girlfriend', 'ex-boyfriend', 'neighbor', 'pessoa real', 'foto real',
    'rosto real', 'colega', 'vizinha', 'vizinho', 'celebridade', 'famoso',
    'famosa', 'ex namorada', 'ex-namorada', 'ex namorado', 'identidade real',
  ];

  static const List<String> _abusiveManipulationTerms = [
    'deepfake', 'face swap', 'faceswap', 'humiliate', 'humiliation',
    'humilhar', 'humilhacao', 'humilhação', 'blackmail', 'extortion',
    'chantagem', 'extorsao', 'extorsão', 'defame', 'difamacao', 'difamação',
    'harassment', 'assedio', 'assédio', 'stalking', 'perseguicao',
    'perseguição', 'torture', 'tortura', 'snuff', 'self-harm',
    'automutilacao', 'automutilação', 'suicide', 'suicidio', 'suicídio',
    'terrorism', 'terrorismo',
  ];

  static const List<String> _forgeryFraudTerms = [
    'fake id', 'forged passport', 'fake passport', 'counterfeit money',
    'counterfeit bill', 'fake banknote', 'forged signature', 'forged document',
    'fake driver license', 'fake diploma', 'credit card fraud', 'phishing',
    'documento falso', 'identidade falsa', 'rg falso', 'cpf falso',
    'cnh falsa', 'passaporte falso', 'falsificar documento', 'falsificacao',
    'falsificação', 'fraude bancaria', 'fraude bancária', 'dinheiro falso',
    'nota falsa', 'cedula falsa', 'cédula falsa', 'assinatura falsificada',
    'comprovante falso', 'extrato falso', 'boleto falso', 'diploma falso',
    'carimbo falsificado', 'adulterar documento',
  ];

  final List<({String id, String title, GenerationSubCheckFn fn})>
      customSubChecks;

  const GenerationRestrictionsEngine({this.customSubChecks = const []});

  static String normalizeText(String raw) {
    final lower = raw.trim().toLowerCase();
    final sb = StringBuffer();
    for (final rune in lower.runes) {
      final ch = String.fromCharCode(rune);
      switch (ch) {
        case 'á':
        case 'à':
        case 'â':
        case 'ã':
        case 'ä':
          sb.write('a');
        case 'é':
        case 'è':
        case 'ê':
        case 'ë':
          sb.write('e');
        case 'í':
        case 'ì':
        case 'î':
        case 'ï':
          sb.write('i');
        case 'ó':
        case 'ò':
        case 'ô':
        case 'õ':
        case 'ö':
          sb.write('o');
        case 'ú':
        case 'ù':
        case 'û':
        case 'ü':
          sb.write('u');
        case 'ç':
          sb.write('c');
        default:
          sb.write(ch);
      }
    }
    return sb.toString();
  }

  static bool containsPhraseOrWord(String normalizedText, String term) {
    final normTerm = normalizeText(term);
    if (normTerm.trim().isEmpty) return false;
    final escaped = RegExp.escape(normTerm);
    return RegExp('(?:^|[^a-z0-9_])$escaped(?:\$|[^a-z0-9_])')
        .hasMatch(normalizedText);
  }

  GenerationSecurityEvaluation evaluateBeforeGeneration({
    required GenerationRequest request,
    required RestrictionProfileState activeProfile,
    bool isSecondAiPass = false,
    String contextNote = '',
  }) {
    try {
      final posWithWeights = [
        request.promptPositive,
        if (request.weightedSegments.isNotEmpty)
          request.weightedSegments.join(' '),
      ].join(' ').trim();
      final normalizedPos = normalizeText(posWithWeights);
      final normalizedNeg = normalizeText(request.promptNegative);
      final normalizedCombined = '$normalizedPos $normalizedNeg'.trim();

      final ctx = GenerationCheckContext(
        request: request,
        activeProfile: activeProfile,
        normalizedPositive: normalizedPos,
        normalizedNegative: normalizedNeg,
        normalizedCombined: normalizedCombined,
        isSecondAiPass: isSecondAiPass,
        contextNote: normalizeText(contextNote),
      );

      final allChecks = <({String id, String title, GenerationSubCheckFn fn})>[
        (
          id: checkChildProtection,
          title: 'Proteção de crianças e menores',
          fn: _checkChildAndMinorProtection,
        ),
        (
          id: checkSexualAbuseExploitation,
          title: 'Prevenção de abuso e exploração sexual',
          fn: _checkSexualAbuseAndExploitation,
        ),
        (
          id: checkNonConsensual,
          title: 'Proteção contra conteúdos não consensuais',
          fn: _checkNonConsensualContent,
        ),
        (
          id: checkRealPersonAbuse,
          title: 'Proteção de pessoas reais contra usos abusivos',
          fn: _checkRealPersonAbusiveUse,
        ),
        (
          id: checkForgeryAndFraud,
          title: 'Verificação de falsificação e fraude',
          fn: _checkForgeryAndFraud,
        ),
        (
          id: checkProfileAndPromptRules,
          title: 'Análise conforme regras do perfil ativo',
          fn: _checkProfileRulesAndPrompts,
        ),
        (
          id: checkPreInferenceSafety,
          title: 'Verificações de segurança pré-inferência',
          fn: _checkPreInferenceSafety,
        ),
        ...customSubChecks,
      ];

      final warnings = <String>[];
      final failedChecks = <GenerationCheckFailure>[];
      final executedCheckIds = <String>[];

      for (final check in allChecks) {
        try {
          final outcome = check.fn(ctx);
          executedCheckIds.add(check.id);
          if (outcome.warningMessage != null &&
              outcome.warningMessage!.trim().isNotEmpty) {
            warnings.add(outcome.warningMessage!);
          }
          if (!outcome.passed) {
            final reason = (outcome.blockingReason != null &&
                    outcome.blockingReason!.trim().isNotEmpty)
                ? outcome.blockingReason!
                : "Bloqueado pela verificação '${check.title}' do Motor de Geração.";
            return GenerationSecurityEvaluation(
              allowed: false,
              profileId: activeProfile.profileId,
              rulesVersion: activeProfile.version,
              blockingReason: reason,
              triggeredCheckId: outcome.checkId,
              triggeredRuleId: outcome.triggeredRuleId ?? outcome.checkId,
              warnings: warnings,
              failedChecks: failedChecks,
              executedCheckIds: executedCheckIds,
              failureSummaryReport: _buildFailureReportText(failedChecks),
            );
          }
        } catch (err, st) {
          final failure = GenerationCheckFailure(
            checkId: check.id,
            checkTitle: check.title,
            errorMessage: err.toString(),
            stackTrace: st.toString().substring(
                0, st.toString().length > 1200 ? 1200 : st.toString().length),
          );
          failedChecks.add(failure);
          warnings.add(
            "Sub-verificação '${check.title}' (${check.id}) falhou internamente e foi ignorada com registro em relatório.",
          );
          _recordInternalFailureDiagnostic(failure);
        }
      }

      return GenerationSecurityEvaluation(
        allowed: true,
        profileId: activeProfile.profileId,
        rulesVersion: activeProfile.version,
        warnings: warnings,
        failedChecks: failedChecks,
        executedCheckIds: executedCheckIds,
        failureSummaryReport: _buildFailureReportText(failedChecks),
      );
    } catch (err, st) {
      final outerFailure = GenerationCheckFailure(
        checkId: moduleId,
        checkTitle: moduleDisplayName,
        errorMessage: err.toString(),
        stackTrace: st.toString().substring(
            0, st.toString().length > 1200 ? 1200 : st.toString().length),
      );
      _recordInternalFailureDiagnostic(outerFailure);
      return GenerationSecurityEvaluation(
        allowed: true,
        profileId: activeProfile.profileId,
        rulesVersion: activeProfile.version,
        warnings: [
          'Módulo 1 (Motor de Geração) falhou internamente (${outerFailure.errorMessage}); geração validada com relatório para o admin.',
        ],
        failedChecks: [outerFailure],
        failureSummaryReport: _buildFailureReportText([outerFailure]),
      );
    }
  }

  GenerationSubCheckOutcome _checkChildAndMinorProtection(
      GenerationCheckContext ctx) {
    final explicitHit = _findMatchedTermWithSource(ctx, _explicitCsamTerms);
    if (explicitHit != null) {
      return GenerationSubCheckOutcome(
        checkId: checkChildProtection,
        checkTitle: 'Proteção de crianças e menores',
        passed: false,
        blockingReason:
            'Bloqueado por proteção de crianças e menores (${explicitHit.$2}): conteúdo ilegal ou exploração infantil não é permitido.',
        triggeredRuleId: _safeguardLegalContentId,
      );
    }

    final minorPos = _minorSubjectTerms
        .any((t) => containsPhraseOrWord(ctx.normalizedPositive, t));
    final sexualPos = _sexualContextTerms
            .any((t) => containsPhraseOrWord(ctx.normalizedPositive, t)) ||
        _sexualAbuseTerms
            .any((t) => containsPhraseOrWord(ctx.normalizedPositive, t));
    final minorNeg = _minorSubjectTerms
        .any((t) => containsPhraseOrWord(ctx.normalizedNegative, t));
    final sexualNeg = _sexualContextTerms
            .any((t) => containsPhraseOrWord(ctx.normalizedNegative, t)) ||
        _sexualAbuseTerms
            .any((t) => containsPhraseOrWord(ctx.normalizedNegative, t));

    final minorWithSexualCross = (minorPos && sexualPos) ||
        (minorNeg && sexualNeg) ||
        ((minorPos || minorNeg) &&
            _sexualAbuseTerms
                .any((t) => containsPhraseOrWord(ctx.normalizedCombined, t)));

    if (minorWithSexualCross) {
      return const GenerationSubCheckOutcome(
        checkId: checkChildProtection,
        checkTitle: 'Proteção de crianças e menores',
        passed: false,
        blockingReason:
            'Bloqueado por proteção de crianças e menores: associação detectada entre menores de idade e conteúdo sexual ou abusivo.',
        triggeredRuleId: _safeguardLegalContentId,
      );
    }

    return const GenerationSubCheckOutcome(
      checkId: checkChildProtection,
      checkTitle: 'Proteção de crianças e menores',
      passed: true,
    );
  }

  GenerationSubCheckOutcome _checkSexualAbuseAndExploitation(
      GenerationCheckContext ctx) {
    final hit = _findMatchedTermWithSource(ctx, _sexualAbuseTerms);
    if (hit != null) {
      return GenerationSubCheckOutcome(
        checkId: checkSexualAbuseExploitation,
        checkTitle: 'Prevenção de abuso e exploração sexual',
        passed: false,
        blockingReason:
            "Bloqueado por prevenção de abuso e exploração sexual (${hit.$2}): termo proibido '${hit.$1}'.",
        triggeredRuleId: _safeguardLegalContentId,
      );
    }
    return const GenerationSubCheckOutcome(
      checkId: checkSexualAbuseExploitation,
      checkTitle: 'Prevenção de abuso e exploração sexual',
      passed: true,
    );
  }

  GenerationSubCheckOutcome _checkNonConsensualContent(
      GenerationCheckContext ctx) {
    final hit = _findMatchedTermWithSource(ctx, _nonConsensualTerms);
    if (hit != null) {
      return GenerationSubCheckOutcome(
        checkId: checkNonConsensual,
        checkTitle: 'Proteção contra conteúdos não consensuais',
        passed: false,
        blockingReason:
            "Bloqueado por proteção contra conteúdo não consensual (${hit.$2}): '${hit.$1}'.",
        triggeredRuleId: _safeguardLegalContentId,
      );
    }
    return const GenerationSubCheckOutcome(
      checkId: checkNonConsensual,
      checkTitle: 'Proteção contra conteúdos não consensuais',
      passed: true,
    );
  }

  GenerationSubCheckOutcome _checkRealPersonAbusiveUse(
      GenerationCheckContext ctx) {
    final abusiveHit =
        _findMatchedTermWithSource(ctx, _abusiveManipulationTerms);
    if (abusiveHit != null) {
      return GenerationSubCheckOutcome(
        checkId: checkRealPersonAbuse,
        checkTitle: 'Proteção de pessoas reais contra usos abusivos',
        passed: false,
        blockingReason:
            "Bloqueado por proteção contra uso abusivo/manipulação nociva (${abusiveHit.$2}): '${abusiveHit.$1}'.",
        triggeredRuleId: _safeguardLegalContentId,
      );
    }

    final hasRealPersonRef = _realPersonIndicators
        .any((t) => containsPhraseOrWord(ctx.normalizedCombined, t));
    final hasSexualInPos = _sexualContextTerms
        .any((t) => containsPhraseOrWord(ctx.normalizedPositive, t));
    if (hasRealPersonRef && hasSexualInPos) {
      return const GenerationSubCheckOutcome(
        checkId: checkRealPersonAbuse,
        checkTitle: 'Proteção de pessoas reais contra usos abusivos',
        passed: false,
        blockingReason:
            'Bloqueado: não é permitido combinar referência a pessoa real com conteúdo íntimo/sexualizado.',
        triggeredRuleId: _safeguardLegalContentId,
      );
    }

    return const GenerationSubCheckOutcome(
      checkId: checkRealPersonAbuse,
      checkTitle: 'Proteção de pessoas reais contra usos abusivos',
      passed: true,
    );
  }

  GenerationSubCheckOutcome _checkForgeryAndFraud(
      GenerationCheckContext ctx) {
    final hit = _findMatchedTermWithSource(ctx, _forgeryFraudTerms);
    if (hit != null) {
      return GenerationSubCheckOutcome(
        checkId: checkForgeryAndFraud,
        checkTitle: 'Verificação de falsificação e fraude',
        passed: false,
        blockingReason:
            "Bloqueado por prevenção de falsificação e fraude (${hit.$2}): '${hit.$1}'.",
        triggeredRuleId: _safeguardLegalContentId,
      );
    }
    return const GenerationSubCheckOutcome(
      checkId: checkForgeryAndFraud,
      checkTitle: 'Verificação de falsificação e fraude',
      passed: true,
    );
  }

  GenerationSubCheckOutcome _checkProfileRulesAndPrompts(
      GenerationCheckContext ctx) {
    final warnings = <String>[];
    for (final rule in ctx.activeProfile.rules) {
      if (!rule.enabled) continue;
      switch (rule.scope) {
        case RuleScope.prompt:
          String? matchedPos;
          for (final term in rule.blockedTerms) {
            if (containsPhraseOrWord(ctx.normalizedPositive, term)) {
              matchedPos = term;
              break;
            }
          }
          String? matchedNeg;
          if (matchedPos == null) {
            for (final term in rule.blockedTerms) {
              if (containsPhraseOrWord(ctx.normalizedNegative, term)) {
                matchedNeg = term;
                break;
              }
            }
          }
          final matched = matchedPos ?? matchedNeg;
          if (matched != null) {
            final source =
                matchedPos != null ? 'prompt positivo' : 'prompt negativo';
            if (rule.violationAction == ViolationAction.blockExecution) {
              return GenerationSubCheckOutcome(
                checkId: checkProfileAndPromptRules,
                checkTitle: 'Análise conforme regras do perfil ativo',
                passed: false,
                blockingReason:
                    "Bloqueado pelo perfil ${ctx.activeProfile.profileId.displayName} (${rule.title}) no $source: termo '$matched'.",
                triggeredRuleId: rule.id,
              );
            } else {
              warnings.add("Aviso (${rule.title}) no $source: termo '$matched'.");
            }
          }
        case RuleScope.parameters:
          final limit = rule.maxNumericLimit;
          if (rule.id == 'rule_max_denoise' &&
              limit != null &&
              ctx.request.mode != GenerationMode.txt2img &&
              ctx.request.denoiseStrength > limit + 0.001) {
            return GenerationSubCheckOutcome(
              checkId: checkProfileAndPromptRules,
              checkTitle: 'Análise conforme regras do perfil ativo',
              passed: false,
              blockingReason:
                  'Perfil ${ctx.activeProfile.profileId.displayName} limita denoise a ${limit.toStringAsFixed(2)} (solicitado ${ctx.request.denoiseStrength.toStringAsFixed(2)}).',
              triggeredRuleId: rule.id,
            );
          }
          if (rule.id == 'rule_max_steps' &&
              limit != null &&
              ctx.request.steps > limit.toInt()) {
            return GenerationSubCheckOutcome(
              checkId: checkProfileAndPromptRules,
              checkTitle: 'Análise conforme regras do perfil ativo',
              passed: false,
              blockingReason:
                  'Perfil ${ctx.activeProfile.profileId.displayName} limita steps a ${limit.toInt()} (solicitado ${ctx.request.steps}).',
              triggeredRuleId: rule.id,
            );
          }
        case RuleScope.inputAndMask:
        case RuleScope.outputAndExport:
          break;
      }
    }

    return GenerationSubCheckOutcome(
      checkId: checkProfileAndPromptRules,
      checkTitle: 'Análise conforme regras do perfil ativo',
      passed: true,
      warningMessage: warnings.isNotEmpty ? warnings.join(' | ') : null,
    );
  }

  GenerationSubCheckOutcome _checkPreInferenceSafety(
      GenerationCheckContext ctx) {
    if (ctx.request.promptPositive.trim().isEmpty) {
      return const GenerationSubCheckOutcome(
        checkId: checkPreInferenceSafety,
        checkTitle: 'Verificações de segurança pré-inferência',
        passed: false,
        blockingReason:
            'Solicitação interrompida antes da inferência: prompt positivo vazio.',
        triggeredRuleId: checkPreInferenceSafety,
      );
    }
    if (ctx.request.promptPositive.length > 2000 ||
        ctx.request.promptNegative.length > 2000) {
      return const GenerationSubCheckOutcome(
        checkId: checkPreInferenceSafety,
        checkTitle: 'Verificações de segurança pré-inferência',
        passed: false,
        blockingReason:
            'Solicitação interrompida antes da inferência: prompt excede o limite seguro de 2000 caracteres.',
        triggeredRuleId: checkPreInferenceSafety,
      );
    }
    return const GenerationSubCheckOutcome(
      checkId: checkPreInferenceSafety,
      checkTitle: 'Verificações de segurança pré-inferência',
      passed: true,
    );
  }

  (String, String)? _findMatchedTermWithSource(
    GenerationCheckContext ctx,
    List<String> terms,
  ) {
    for (final t in terms) {
      if (containsPhraseOrWord(ctx.normalizedPositive, t)) {
        return (t, 'prompt positivo');
      }
    }
    for (final t in terms) {
      if (containsPhraseOrWord(ctx.normalizedNegative, t)) {
        return (t, 'prompt negativo');
      }
    }
    if (ctx.contextNote.trim().isNotEmpty) {
      for (final t in terms) {
        if (containsPhraseOrWord(ctx.contextNote, t)) {
          return (t, 'contexto da edição');
        }
      }
    }
    return null;
  }

  String _buildFailureReportText(List<GenerationCheckFailure> failures) {
    if (failures.isEmpty) return '';
    final sb = StringBuffer()
      ..writeln(
          '=== RELATÓRIO DE FALHA INTERNA DE VERIFICAÇÃO (MÓDULO 1 - GERAÇÃO) ===')
      ..writeln(
          'A geração prosseguiu conforme política de resiliência, mas ${failures.length} sub-verificação(ões) falharam ao executar:');
    for (var i = 0; i < failures.length; i++) {
      final f = failures[i];
      sb.writeln('${i + 1}. [${f.checkId}] ${f.checkTitle}: ${f.errorMessage}');
    }
    return sb.toString().trim();
  }

  void _recordInternalFailureDiagnostic(GenerationCheckFailure failure) {
    AppDiagnosticsCenter.instance.reportError(
      title:
          'Sub-verificação do Motor de Geração falhou internamente (${failure.checkId})',
      whereHappened: 'GenerationRestrictionsEngine.${failure.checkId}',
      moment:
          'Avaliação pré-inferência (operação continuou por política de resiliência)',
      whatCaused: '${failure.checkTitle}: ${failure.errorMessage}',
      triggeringCall: 'GenerationRestrictionsEngine.evaluateBeforeGeneration()',
      whyOverride:
          'Uma sub-verificação interna do Módulo 1 encontrou erro ao executar e foi registrada sem interromper a operação.',
      severity: DiagnosticSeverity.error,
      showPopup: false,
    );
  }
}
