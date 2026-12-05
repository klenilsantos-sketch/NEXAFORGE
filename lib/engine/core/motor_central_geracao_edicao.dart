import 'dart:convert';
import 'dart:io';
import 'package:flutter/foundation.dart';
import 'package:uuid/uuid.dart';
import '../../core/diagnostics/app_diagnostics_center.dart';
import '../../domain/model/generation_models.dart';
import '../../domain/model/selection_models.dart';
import '../restrictions/admin_restriction_reports.dart';
import '../restrictions/generation_restrictions_engine.dart';
import '../restrictions/mask_restrictions_engine.dart';

class ImmutableCoreSafeguard {
  final String id;
  final String title;
  final String description;
  final RuleScope scope;
  final String nonRemovableReason;

  const ImmutableCoreSafeguard({
    required this.id,
    required this.title,
    required this.description,
    required this.scope,
    required this.nonRemovableReason,
  });
}

class ThirdPartyModelFilterInfo {
  final String componentName;
  final String licenseName;
  final bool editableByNexaForge;
  final String behaviorSummary;

  const ThirdPartyModelFilterInfo({
    required this.componentName,
    required this.licenseName,
    this.editableByNexaForge = false,
    required this.behaviorSummary,
  });
}

class RuleChangeLogEntry {
  final String entryId;
  final int timestampMillis;
  final RestrictionProfileId profileId;
  final String ruleId;
  final String action;
  final String author;
  final bool accepted;
  final int versionAfter;
  final String detail;

  const RuleChangeLogEntry({
    required this.entryId,
    required this.timestampMillis,
    required this.profileId,
    required this.ruleId,
    required this.action,
    required this.author,
    required this.accepted,
    required this.versionAfter,
    required this.detail,
  });

  Map<String, dynamic> toJson() => {
        'entryId': entryId,
        'timestampMillis': timestampMillis,
        'profileId': profileId.name,
        'ruleId': ruleId,
        'action': action,
        'author': author,
        'accepted': accepted,
        'versionAfter': versionAfter,
        'detail': detail,
      };

  factory RuleChangeLogEntry.fromJson(Map<String, dynamic> json) =>
      RuleChangeLogEntry(
        entryId: json['entryId'] as String? ?? '',
        timestampMillis: (json['timestampMillis'] as num?)?.toInt() ?? 0,
        profileId:
            RestrictionProfileId.fromName(json['profileId'] as String? ?? ''),
        ruleId: json['ruleId'] as String? ?? '',
        action: json['action'] as String? ?? '',
        author: json['author'] as String? ?? '',
        accepted: json['accepted'] as bool? ?? false,
        versionAfter: (json['versionAfter'] as num?)?.toInt() ?? 1,
        detail: json['detail'] as String? ?? '',
      );
}

class RestrictionEvaluationResult {
  final bool allowed;
  final RestrictionProfileId profileId;
  final int rulesVersion;
  final String? blockingReason;
  final String? triggeredRuleId;
  final List<String> warnings;
  final List<AdminModuleFailureDetail> moduleFailures;
  final String failureSummaryReport;

  const RestrictionEvaluationResult({
    required this.allowed,
    required this.profileId,
    required this.rulesVersion,
    this.blockingReason,
    this.triggeredRuleId,
    this.warnings = const [],
    this.moduleFailures = const [],
    this.failureSummaryReport = '',
  });

  bool get hasModuleFailures => moduleFailures.isNotEmpty;
}

class RestrictionMutationResult {
  final bool accepted;
  final String message;
  final RestrictionProfileState activeProfile;
  final RuleChangeLogEntry logEntry;

  const RestrictionMutationResult({
    required this.accepted,
    required this.message,
    required this.activeProfile,
    required this.logEntry,
  });
}

class MotorCentralGeracaoEdicao extends ChangeNotifier {
  static const String safeguardLegalContent = 'core_safeguard_legal_safety';
  static const String safeguardSelectionGate =
      'core_safeguard_selection_approval';
  static const String safeguardPhotoExport = 'core_safeguard_photo_isolation';
  static const String safeguardPathIntegrity = 'core_safeguard_path_integrity';

  static const Set<String> coreBuiltInRuleIds = {
    'rule_prompt_filter',
    'rule_max_denoise',
    'rule_max_steps',
    'rule_face_lock_required',
  };

  static const List<ImmutableCoreSafeguard> immutableCoreSafeguards = [
    ImmutableCoreSafeguard(
      id: safeguardLegalContent,
      title: 'Salvaguarda legal de conteúdo severo',
      description:
          'Bloqueia termos ilegais, exploração de menores, violência extrema sem consentimento e autoagressão.',
      scope: RuleScope.prompt,
      nonRemovableReason:
          'Integrada ao Motor Central; obrigatória por segurança legal e integridade do aplicativo.',
    ),
    ImmutableCoreSafeguard(
      id: safeguardSelectionGate,
      title: 'Aprovação explícita antes de gerar (IA 1 -> Máscara -> Geração -> IA 2)',
      description:
          'Impede inpaint/edição por máscara quando SelectionPackage não possui approved == true.',
      scope: RuleScope.inputAndMask,
      nonRemovableReason:
          'Integridade do pipeline do Motor Central; impede geração sobre regiões não confirmadas.',
    ),
    ImmutableCoreSafeguard(
      id: safeguardPhotoExport,
      title: 'Isolamento de fotos pessoais em código e vitrine',
      description:
          'Bloqueia inclusão de imagens privadas do usuário em patches de código e mantém a Vitrine de Veículos isolada.',
      scope: RuleScope.outputAndExport,
      nonRemovableReason:
          'Privacidade e segregação entre dados pessoais e código/módulos comerciais.',
    ),
    ImmutableCoreSafeguard(
      id: safeguardPathIntegrity,
      title: 'Integridade de caminhos e backup preventivo',
      description:
          'Bloqueia travessia de diretórios e exige backup antes de sobrescrever regras ou patches.',
      scope: RuleScope.outputAndExport,
      nonRemovableReason:
          'Segurança estrutural contra corrupção ou acesso indevido ao armazenamento privado.',
    ),
  ];

  static const List<ThirdPartyModelFilterInfo> thirdPartyFilterDisclosures = [
    ThirdPartyModelFilterInfo(
      componentName: 'Motor MNN SD 1.5 (local-dream / MagicWX)',
      licenseName: 'CC BY-NC 4.0 / PolyForm Noncommercial 1.0.0',
      behaviorSummary:
          'O executável nativo e o tokenizador seguem o comportamento original do motor MNN; não aplicam filtros externos em nuvem.',
    ),
    ThirdPartyModelFilterInfo(
      componentName: 'Checkpoints Stable Diffusion 1.5 (.mnn / .onnx)',
      licenseName: 'Licença do modelo escolhido pelo usuário',
      behaviorSummary:
          'Modelos carregados sem safety_checker interno; todas as restrições são aplicadas pelos Módulos 1 e 2.',
    ),
    ThirdPartyModelFilterInfo(
      componentName: 'ML Kit / ONNX u2net_human_seg (IA 1 & IA 2)',
      licenseName: 'Google APIs ToS / Apache-2.0',
      behaviorSummary:
          'Usados na análise offline de pessoa/rosto/corpo e refinamento de bordas para criação das máscaras.',
    ),
  ];

  final Directory? restrictionsRootDir;
  final GenerationRestrictionsEngine generationRestrictionsEngine;
  final MaskRestrictionsEngine maskRestrictionsEngine;
  late final AdminRestrictionReportsRepository adminReportsRepository;
  final Uuid _uuid = const Uuid();

  RestrictionProfileId _activeProfileId = RestrictionProfileId.familiar;
  late Map<RestrictionProfileId, RestrictionProfileState> _profiles;
  final List<RuleChangeLogEntry> _auditLog = [];

  MotorCentralGeracaoEdicao({
    this.restrictionsRootDir,
    this.generationRestrictionsEngine = const GenerationRestrictionsEngine(),
    this.maskRestrictionsEngine = const MaskRestrictionsEngine(),
  }) {
    adminReportsRepository = AdminRestrictionReportsRepository(
      reportsFile: restrictionsRootDir != null
          ? File('${restrictionsRootDir!.path}/admin_generation_reports.json')
          : null,
    );
    _profiles = {
      for (final p in RestrictionProfileId.values) p: _defaultProfileState(p),
    };
    _loadStateIfPresent();
  }

  RestrictionProfileId get activeProfileId => _activeProfileId;
  RestrictionProfileState get activeProfileState =>
      _profiles[_activeProfileId] ?? _defaultProfileState(_activeProfileId);
  Map<RestrictionProfileId, RestrictionProfileState> get profiles =>
      Map.unmodifiable(_profiles);
  List<RuleChangeLogEntry> get auditLog => List.unmodifiable(_auditLog);

  WorkspaceRulesPolicy get workspaceRulesPolicy {
    final faceRuleEnabled = activeProfileState.rules
            .where((r) => r.id == 'rule_face_lock_required')
            .firstOrNull
            ?.enabled ??
        _activeProfileId.defaultRequireLockedFacePreservation;
    return WorkspaceRulesPolicy(
      activeProfileId: _activeProfileId,
      version: activeProfileState.version,
      preserveLockedRegions: faceRuleEnabled,
      requireExifOrientationFix: true,
      excludePersonalPhotosFromCodeExports: true,
    );
  }

  RestrictionEvaluationResult evaluateGenerationRequest({
    required GenerationRequest request,
    bool isSecondAiPass = false,
    String contextNote = '',
    bool requireFilesOnDisk = false,
  }) {
    final profile = activeProfileState;
    final policy = workspaceRulesPolicy;
    final moduleFailures = <AdminModuleFailureDetail>[];
    final warnings = <String>[];
    final reportChunks = <String>[];

    // 1. Módulo 1 — Motor de Geração e suas Restrições
    final genEval = generationRestrictionsEngine.evaluateBeforeGeneration(
      request: request,
      activeProfile: profile,
      isSecondAiPass: isSecondAiPass,
      contextNote: contextNote,
    );
    warnings.addAll(genEval.warnings);
    for (final f in genEval.failedChecks) {
      moduleFailures.add(AdminModuleFailureDetail(
        moduleId: GenerationRestrictionsEngine.moduleId,
        moduleName: GenerationRestrictionsEngine.moduleDisplayName,
        checkId: f.checkId,
        checkTitle: f.checkTitle,
        errorMessage: f.errorMessage,
        stackTraceSnippet: f.stackTrace,
      ));
    }
    if (genEval.failureSummaryReport.isNotEmpty) {
      reportChunks.add(genEval.failureSummaryReport);
    }
    if (!genEval.allowed) {
      return RestrictionEvaluationResult(
        allowed: false,
        profileId: _activeProfileId,
        rulesVersion: profile.version,
        blockingReason: genEval.blockingReason,
        triggeredRuleId: genEval.triggeredRuleId,
        warnings: warnings,
        moduleFailures: moduleFailures,
        failureSummaryReport: reportChunks.join('\n\n'),
      );
    }

    // 2. Módulo 2 — Motor de Máscaras e suas Restrições
    final maskStage = isSecondAiPass
        ? MaskRestrictionStage.ia2PostGeneration
        : MaskRestrictionStage.preInpaintOrGeneration;
    final maskEval = maskRestrictionsEngine.evaluate(
      stage: maskStage,
      mode: request.mode,
      selection: request.selection,
      originalImagePath: request.inputImagePath,
      promptPositive: request.promptPositive,
      promptNegative: request.promptNegative,
      targetRegionIds: request.targetRegionIds,
      activeProfile: profile,
      workspacePolicy: policy,
      requireFilesOnDisk: requireFilesOnDisk,
      hasPreEncodedMask: request.maskBase64.trim().isNotEmpty,
      requireApprovalSeal: request.selection?.approvalSealSha256.isNotEmpty ?? false,
    );
    warnings.addAll(maskEval.warnings);
    for (final f in maskEval.failedChecks) {
      moduleFailures.add(AdminModuleFailureDetail(
        moduleId: MaskRestrictionsEngine.moduleId,
        moduleName: MaskRestrictionsEngine.moduleDisplayName,
        checkId: f.checkId,
        checkTitle: f.checkTitle,
        errorMessage: f.errorMessage,
        stackTraceSnippet: f.stackTrace,
      ));
    }
    if (maskEval.failureSummaryReport.isNotEmpty) {
      reportChunks.add(maskEval.failureSummaryReport);
    }
    if (!maskEval.allowed) {
      return RestrictionEvaluationResult(
        allowed: false,
        profileId: _activeProfileId,
        rulesVersion: profile.version,
        blockingReason: maskEval.blockingReason,
        triggeredRuleId: maskEval.triggeredRuleId,
        warnings: warnings,
        moduleFailures: moduleFailures,
        failureSummaryReport: reportChunks.join('\n\n'),
      );
    }

    return RestrictionEvaluationResult(
      allowed: true,
      profileId: _activeProfileId,
      rulesVersion: profile.version,
      warnings: warnings,
      moduleFailures: moduleFailures,
      failureSummaryReport: reportChunks.join('\n\n'),
    );
  }

  String? recordPostGenerationAdminReportIfNeeded({
    required GenerationRequest input,
    required RestrictionEvaluationResult eval,
    required bool isSecondAiPass,
    required GenerationResult generationResult,
  }) {
    if (!eval.hasModuleFailures) return null;
    final failedModules =
        eval.moduleFailures.map((e) => e.moduleName).toSet().toList();
    final saved = adminReportsRepository.recordReport(
      AdminRestrictionReport(
        reportId: '',
        createdAtMillis: DateTime.now().millisecondsSinceEpoch,
        failedModules: failedModules,
        moduleFailures: eval.moduleFailures,
        generationMode: input.mode.wireValue,
        modelId: input.modelId,
        projectId: input.projectId,
        stage: isSecondAiPass
            ? '2ª IA pós-geração'
            : 'Geração ${input.mode.wireValue}',
        isSecondAiPass: isSecondAiPass,
        generationSucceeded: generationResult.success,
        outputImagePath: generationResult.outputImagePath,
        generationErrorMessage: generationResult.errorMessage,
        summaryText: [
          eval.failureSummaryReport.trim(),
          'Resultado pós-geração: ${generationResult.success ? 'VALIDADA E GERADA' : 'FALHA NA INFERÊNCIA'}',
        ].where((s) => s.isNotEmpty).join('\n'),
      ),
    );
    return saved.reportId;
  }

  RestrictionMutationResult switchActiveProfile(
    RestrictionProfileId profileId, {
    String author = 'usuario_local',
  }) {
    final prev = _activeProfileId;
    _activeProfileId = profileId;
    final target = _profiles[profileId] ?? _defaultProfileState(profileId);
    final log = _appendAuditLog(
      profileId: profileId,
      ruleId: 'profile_switch',
      action: 'PROFILE_CHANGED',
      author: author,
      accepted: true,
      versionAfter: target.version,
      detail:
          'Perfil alterado de ${prev.displayName} para ${profileId.displayName}.',
    );
    _persistState();
    notifyListeners();
    return RestrictionMutationResult(
      accepted: true,
      message: 'Perfil alterado para ${profileId.displayName}.',
      activeProfile: target,
      logEntry: log,
    );
  }

  RestrictionMutationResult updateEditableRule({
    required RestrictionProfileId profileId,
    required String ruleId,
    required bool enabled,
    required List<String> blockedTerms,
    double? maxNumericLimit,
    String author = 'usuario_local',
    String? newTitle,
    String? newDescription,
  }) {
    final profile = _profiles[profileId] ?? _defaultProfileState(profileId);
    if (immutableCoreSafeguards.any((s) => s.id == ruleId)) {
      final log = _appendAuditLog(
        profileId: profileId,
        ruleId: ruleId,
        action: 'INVALID_MODIFICATION_BLOCKED',
        author: author,
        accepted: false,
        versionAfter: profile.version,
        detail:
            'Tentativa bloqueada de alterar salvaguarda imutável ($ruleId).',
      );
      return RestrictionMutationResult(
        accepted: false,
        message:
            'Salvaguardas legais e de integridade do Motor Central não podem ser editadas ou desativadas.',
        activeProfile: profile,
        logEntry: log,
      );
    }

    final existing = profile.rules.where((r) => r.id == ruleId).firstOrNull;
    if (existing == null) {
      final log = _appendAuditLog(
        profileId: profileId,
        ruleId: ruleId,
        action: 'INVALID_MODIFICATION_BLOCKED',
        author: author,
        accepted: false,
        versionAfter: profile.version,
        detail: 'Regra inexistente: $ruleId.',
      );
      return RestrictionMutationResult(
        accepted: false,
        message: "Regra '$ruleId' não encontrada.",
        activeProfile: profile,
        logEntry: log,
      );
    }

    if (existing.immutable) {
      final log = _appendAuditLog(
        profileId: profileId,
        ruleId: ruleId,
        action: 'INVALID_MODIFICATION_BLOCKED',
        author: author,
        accepted: false,
        versionAfter: profile.version,
        detail: 'Regra protegida não removível.',
      );
      return RestrictionMutationResult(
        accepted: false,
        message: 'Esta regra de salvaguarda não pode ser desativada.',
        activeProfile: profile,
        logEntry: log,
      );
    }

    final cleanTerms = blockedTerms
        .map((t) => t.trim().toLowerCase())
        .where((t) => t.isNotEmpty)
        .toSet()
        .toList();

    final updatedRule = existing.copyWith(
      title: (newTitle != null && newTitle.trim().length >= 3)
          ? newTitle.trim()
          : existing.title,
      description: (newDescription != null && newDescription.trim().isNotEmpty)
          ? newDescription.trim()
          : existing.description,
      enabled: enabled,
      blockedTerms: cleanTerms,
      maxNumericLimit: maxNumericLimit,
      version: existing.version + 1,
    );
    final updatedProfile = profile.copyWith(
      rules:
          profile.rules.map((r) => r.id == ruleId ? updatedRule : r).toList(),
      version: profile.version + 1,
      updatedAtMillis: DateTime.now().millisecondsSinceEpoch,
    );
    _profiles[profileId] = updatedProfile;
    final log = _appendAuditLog(
      profileId: profileId,
      ruleId: ruleId,
      action: 'RULE_UPDATED',
      author: author,
      accepted: true,
      versionAfter: updatedProfile.version,
      detail:
          "Regra '${updatedRule.title}' v${updatedRule.version} (ativa=$enabled).",
    );
    _persistState();
    notifyListeners();
    return RestrictionMutationResult(
      accepted: true,
      message: "Regra '${updatedRule.title}' atualizada.",
      activeProfile: updatedProfile,
      logEntry: log,
    );
  }

  RestrictionMutationResult addCustomRule({
    required RestrictionProfileId profileId,
    required String title,
    required String description,
    required RuleScope scope,
    required List<String> blockedTerms,
    String author = 'usuario_local',
  }) {
    final profile = _profiles[profileId] ?? _defaultProfileState(profileId);
    final cleanTitle = title.trim();
    if (cleanTitle.length < 3) {
      final log = _appendAuditLog(
        profileId: profileId,
        ruleId: 'custom_rule_invalid',
        action: 'INVALID_MODIFICATION_BLOCKED',
        author: author,
        accepted: false,
        versionAfter: profile.version,
        detail: 'Título inválido.',
      );
      return RestrictionMutationResult(
        accepted: false,
        message: 'Informe um título com pelo menos 3 caracteres.',
        activeProfile: profile,
        logEntry: log,
      );
    }

    final cleanTerms = blockedTerms
        .map((t) => t.trim().toLowerCase())
        .where((t) => t.isNotEmpty)
        .toSet()
        .toList();
    final newId =
        'custom_${DateTime.now().millisecondsSinceEpoch}_${_uuid.v4().substring(0, 4)}';
    final newRule = EditableRestrictionRule(
      id: newId,
      title: cleanTitle,
      description: description.trim().isNotEmpty
          ? description.trim()
          : 'Regra personalizada do Motor Central NexaForge',
      scope: scope,
      blockedTerms: cleanTerms,
      isCustom: true,
    );
    final updatedProfile = profile.copyWith(
      rules: [...profile.rules, newRule],
      version: profile.version + 1,
      updatedAtMillis: DateTime.now().millisecondsSinceEpoch,
    );
    _profiles[profileId] = updatedProfile;
    final log = _appendAuditLog(
      profileId: profileId,
      ruleId: newId,
      action: 'RULE_CREATED',
      author: author,
      accepted: true,
      versionAfter: updatedProfile.version,
      detail: "Nova regra '$cleanTitle' criada.",
    );
    _persistState();
    notifyListeners();
    return RestrictionMutationResult(
      accepted: true,
      message: "Regra '$cleanTitle' criada em ${profileId.displayName}.",
      activeProfile: updatedProfile,
      logEntry: log,
    );
  }

  RestrictionMutationResult deleteCustomRule({
    required RestrictionProfileId profileId,
    required String ruleId,
    String author = 'usuario_local',
  }) {
    final profile = _profiles[profileId] ?? _defaultProfileState(profileId);
    if (immutableCoreSafeguards.any((s) => s.id == ruleId) ||
        coreBuiltInRuleIds.contains(ruleId)) {
      final log = _appendAuditLog(
        profileId: profileId,
        ruleId: ruleId,
        action: 'INVALID_MODIFICATION_BLOCKED',
        author: author,
        accepted: false,
        versionAfter: profile.version,
        detail: 'Tentativa bloqueada de excluir regra nativa ($ruleId).',
      );
      return RestrictionMutationResult(
        accepted: false,
        message: 'Regras nativas e salvaguardas imutáveis não podem ser excluídas.',
        activeProfile: profile,
        logEntry: log,
      );
    }

    final updatedProfile = profile.copyWith(
      rules: profile.rules.where((r) => r.id != ruleId).toList(),
      version: profile.version + 1,
      updatedAtMillis: DateTime.now().millisecondsSinceEpoch,
    );
    _profiles[profileId] = updatedProfile;
    final log = _appendAuditLog(
      profileId: profileId,
      ruleId: ruleId,
      action: 'RULE_DELETED',
      author: author,
      accepted: true,
      versionAfter: updatedProfile.version,
      detail: 'Regra personalizada $ruleId removida.',
    );
    _persistState();
    notifyListeners();
    return RestrictionMutationResult(
      accepted: true,
      message: 'Regra personalizada excluída.',
      activeProfile: updatedProfile,
      logEntry: log,
    );
  }

  RestrictionProfileState _defaultProfileState(RestrictionProfileId id) {
    return RestrictionProfileState(
      profileId: id,
      rules: [
        EditableRestrictionRule(
          id: 'rule_prompt_filter',
          title: 'Filtro de termos no prompt',
          description:
              'Bloqueia termos proibidos no prompt positivo e negativo.',
          scope: RuleScope.prompt,
          enabled: true,
          blockedTerms: id.defaultBlockedTerms,
        ),
        EditableRestrictionRule(
          id: 'rule_max_denoise',
          title: 'Limite de Denoise (IMG2IMG / INPAINT)',
          description:
              'Define intensidade máxima de transformação sobre imagem existente.',
          scope: RuleScope.parameters,
          enabled: true,
          maxNumericLimit: id.defaultMaxDenoise,
        ),
        EditableRestrictionRule(
          id: 'rule_max_steps',
          title: 'Limite de passos (Steps CPU)',
          description:
              'Controla o máximo de iterações por inferência para proteger RAM.',
          scope: RuleScope.parameters,
          enabled: true,
          maxNumericLimit: id.defaultMaxSteps.toDouble(),
        ),
        EditableRestrictionRule(
          id: 'rule_face_lock_required',
          title: 'Preservação obrigatória de rosto (Lock)',
          description:
              'Exige bloqueio da máscara facial durante operações INPAINT.',
          scope: RuleScope.inputAndMask,
          enabled: id.defaultRequireLockedFacePreservation,
        ),
      ],
      version: 1,
      updatedAtMillis: DateTime.now().millisecondsSinceEpoch,
    );
  }

  RuleChangeLogEntry _appendAuditLog({
    required RestrictionProfileId profileId,
    required String ruleId,
    required String action,
    required String author,
    required bool accepted,
    required int versionAfter,
    required String detail,
  }) {
    final entry = RuleChangeLogEntry(
      entryId: 'aud_${DateTime.now().millisecondsSinceEpoch}_${_uuid.v4().substring(0, 4)}',
      timestampMillis: DateTime.now().millisecondsSinceEpoch,
      profileId: profileId,
      ruleId: ruleId,
      action: action,
      author: author,
      accepted: accepted,
      versionAfter: versionAfter,
      detail: detail,
    );
    _auditLog.insert(0, entry);
    if (_auditLog.length > 80) _auditLog.removeLast();
    return entry;
  }

  void _loadStateIfPresent() {
    final dir = restrictionsRootDir;
    if (dir == null) return;
    final file = File('${dir.path}/restrictions_state.json');
    if (!file.existsSync()) return;
    try {
      final raw = jsonDecode(file.readAsStringSync()) as Map<String, dynamic>;
      _activeProfileId = RestrictionProfileId.fromName(
          raw['activeProfileId'] as String? ?? 'familiar');
      final profMap = (raw['profiles'] as Map<String, dynamic>?) ?? const {};
      for (final entry in profMap.entries) {
        final pid = RestrictionProfileId.fromName(entry.key);
        final pObj = entry.value as Map<String, dynamic>;
        final rulesList = ((pObj['rules'] as List<dynamic>?) ?? const [])
            .map((e) =>
                EditableRestrictionRule.fromJson(e as Map<String, dynamic>))
            .toList();
        if (rulesList.isNotEmpty) {
          _profiles[pid] = RestrictionProfileState(
            profileId: pid,
            rules: rulesList,
            version: (pObj['version'] as num?)?.toInt() ?? 1,
            updatedAtMillis:
                (pObj['updatedAtMillis'] as num?)?.toInt() ?? 0,
          );
        }
      }
    } catch (_) {
      // keep defaults
    }
  }

  void _persistState() {
    final dir = restrictionsRootDir;
    if (dir == null) return;
    try {
      dir.createSync(recursive: true);
      final file = File('${dir.path}/restrictions_state.json');
      file.writeAsStringSync(
        const JsonEncoder.withIndent('  ').convert({
          'activeProfileId': _activeProfileId.name,
          'profiles': {
            for (final entry in _profiles.entries)
              entry.key.name: {
                'version': entry.value.version,
                'updatedAtMillis': entry.value.updatedAtMillis,
                'rules': entry.value.rules.map((r) => r.toJson()).toList(),
              },
          },
        }),
      );
    } catch (_) {
      // ignore write error
    }
  }
}
