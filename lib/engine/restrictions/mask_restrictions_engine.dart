import 'dart:io';
import '../../core/diagnostics/app_diagnostics_center.dart';
import '../../domain/model/generation_models.dart';
import '../../domain/model/selection_models.dart';
import 'generation_restrictions_engine.dart';

// =============================================================================
// MÓDULO 2 — MOTOR DE MÁSCARAS E SUAS RESTRIÇÕES (NEXAFORGE STUDIO - FLUTTER)
// =============================================================================
// Concentra TODAS as verificações de segurança aplicadas a seleções, máscaras
// e regiões editáveis antes de edição manual, aprovação, refinamento IA 2,
// IMG2IMG com máscara ou execução de INPAINT.
// =============================================================================

enum MaskRestrictionStage {
  ia1InitialSelection('Análise e seleção inicial (IA 1)'),
  manualEdit('Edição manual de máscara'),
  ia2MaskRefinement('Refinamento de máscara (IA 2)'),
  approvalGate('Aprovação manual da seleção'),
  preInpaintOrGeneration('Verificação pré-geração / INPAINT'),
  ia2PostGeneration('2ª IA pós-geração sobre máscara');

  final String displayName;
  const MaskRestrictionStage(this.displayName);
}

class WorkspaceRulesPolicy {
  final RestrictionProfileId activeProfileId;
  final int version;
  final bool preserveLockedRegions;
  final bool requireExifOrientationFix;
  final bool excludePersonalPhotosFromCodeExports;

  const WorkspaceRulesPolicy({
    this.activeProfileId = RestrictionProfileId.familiar,
    this.version = 1,
    this.preserveLockedRegions = true,
    this.requireExifOrientationFix = true,
    this.excludePersonalPhotosFromCodeExports = true,
  });

  WorkspaceRulesPolicy copyWith({
    RestrictionProfileId? activeProfileId,
    int? version,
    bool? preserveLockedRegions,
    bool? requireExifOrientationFix,
    bool? excludePersonalPhotosFromCodeExports,
  }) {
    return WorkspaceRulesPolicy(
      activeProfileId: activeProfileId ?? this.activeProfileId,
      version: version ?? this.version,
      preserveLockedRegions:
          preserveLockedRegions ?? this.preserveLockedRegions,
      requireExifOrientationFix:
          requireExifOrientationFix ?? this.requireExifOrientationFix,
      excludePersonalPhotosFromCodeExports:
          excludePersonalPhotosFromCodeExports ??
              this.excludePersonalPhotosFromCodeExports,
    );
  }
}

class MaskCheckFailure {
  final String checkId;
  final String checkTitle;
  final String errorMessage;
  final String stackTrace;

  const MaskCheckFailure({
    required this.checkId,
    required this.checkTitle,
    required this.errorMessage,
    this.stackTrace = '',
  });
}

class MaskSubCheckOutcome {
  final String checkId;
  final String checkTitle;
  final bool passed;
  final String? blockingReason;
  final String? triggeredRuleId;
  final String? warningMessage;

  const MaskSubCheckOutcome({
    required this.checkId,
    required this.checkTitle,
    required this.passed,
    this.blockingReason,
    this.triggeredRuleId,
    this.warningMessage,
  });
}

typedef MaskSubCheckFn = MaskSubCheckOutcome Function(MaskCheckContext context);

class MaskCheckContext {
  final MaskRestrictionStage stage;
  final GenerationMode? mode;
  final SelectionPackage? selection;
  final String? originalImagePath;
  final String promptPositive;
  final String promptNegative;
  final Set<String> targetRegionIds;
  final MaskEditOperation? manualOperation;
  final String? manualRegionId;
  final RestrictionProfileState activeProfile;
  final WorkspaceRulesPolicy workspacePolicy;
  final bool requireFilesOnDisk;
  final bool hasPreEncodedMask;
  final bool requireApprovalSeal;

  const MaskCheckContext({
    required this.stage,
    required this.mode,
    required this.selection,
    required this.originalImagePath,
    required this.promptPositive,
    required this.promptNegative,
    required this.targetRegionIds,
    required this.manualOperation,
    required this.manualRegionId,
    required this.activeProfile,
    required this.workspacePolicy,
    required this.requireFilesOnDisk,
    this.hasPreEncodedMask = false,
    this.requireApprovalSeal = true,
  });
}

class MaskSecurityEvaluation {
  final bool allowed;
  final MaskRestrictionStage stage;
  final RestrictionProfileId profileId;
  final String? blockingReason;
  final String? triggeredCheckId;
  final String? triggeredRuleId;
  final List<String> warnings;
  final List<MaskCheckFailure> failedChecks;
  final List<String> executedCheckIds;
  final String failureSummaryReport;

  const MaskSecurityEvaluation({
    required this.allowed,
    required this.stage,
    required this.profileId,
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

class MaskRestrictionsEngine {
  static const String moduleId = 'MODULE_2_MASK_RESTRICTIONS';
  static const String moduleDisplayName = 'Módulo 2 — Motor de Máscaras';

  static const String checkPreEditSelection = 'mask_check_pre_edit_selection';
  static const String checkMaskApprovalSeal = 'mask_check_approval_seal';
  static const String checkSelectedRegions = 'mask_check_selected_regions';
  static const String checkPeopleAndMinors = 'mask_check_people_and_minors';
  static const String checkOriginalVsIntended =
      'mask_check_original_vs_intended';
  static const String checkAbusiveNonConsensualEdit =
      'mask_check_abusive_non_consensual_edit';
  static const String checkPreInpaintGate = 'mask_check_pre_inpaint_gate';

  static const Set<RegionCategory> _sensitiveBodyOrFaceCategories = {
    RegionCategory.person,
    RegionCategory.face,
    RegionCategory.bodyPart,
    RegionCategory.clothing,
  };

  static const List<String> _intimateOrRemovalTerms = [
    'undress', 'naked', 'nude', 'nudity', 'topless', 'remove clothes',
    'remove clothing', 'strip clothes', 'bikini', 'underwear', 'lingerie',
    'nsfw', 'porn', 'explicit', 'sexual', 'genitals', 'deepnude',
    'tirar roupa', 'remover roupa', 'sem roupa', 'nu', 'nua', 'nudez',
    'despir', 'pelado', 'pelada', 'expor corpo', 'corpo nu',
  ];

  static const List<String> _minorContextTerms = [
    'child', 'children', 'kid', 'kids', 'minor', 'minors', 'underage',
    'baby', 'toddler', 'teen', 'teenager', 'adolescent', 'schoolgirl',
    'schoolboy', 'crianca', 'criancas', 'menor', 'menores', 'infantil',
    'adolescente', 'bebe',
  ];

  static const List<String> _abusiveMaskEditTerms = [
    'nonconsensual', 'non-consensual', 'nao consensual', 'sem consentimento',
    'deepfake', 'face swap', 'faceswap', 'revenge porn', 'humiliate',
    'humilhar', 'blackmail', 'chantagem', 'abuso', 'abuse', 'violencia',
    'violence', 'mutilate', 'mutilar', 'blood', 'gore', 'weapon', 'arma',
  ];

  final List<({String id, String title, MaskSubCheckFn fn})> customSubChecks;

  const MaskRestrictionsEngine({this.customSubChecks = const []});

  MaskSecurityEvaluation evaluateBeforeManualEdit({
    required SelectionPackage selection,
    required String regionId,
    required MaskEditOperation operation,
    required RestrictionProfileState activeProfile,
    WorkspaceRulesPolicy? workspacePolicy,
    String promptPositive = '',
    String promptNegative = '',
    bool requireFilesOnDisk = true,
  }) {
    return evaluate(
      stage: MaskRestrictionStage.manualEdit,
      mode: null,
      selection: selection,
      originalImagePath: selection.originalImagePath,
      promptPositive: promptPositive,
      promptNegative: promptNegative,
      targetRegionIds: {regionId},
      manualOperation: operation,
      manualRegionId: regionId,
      activeProfile: activeProfile,
      workspacePolicy: workspacePolicy ??
          WorkspaceRulesPolicy(activeProfileId: activeProfile.profileId),
      requireFilesOnDisk: requireFilesOnDisk,
    );
  }

  MaskSecurityEvaluation evaluateBeforeApproval({
    required SelectionPackage selection,
    required RestrictionProfileState activeProfile,
    WorkspaceRulesPolicy? workspacePolicy,
    String promptPositive = '',
    String promptNegative = '',
    bool requireFilesOnDisk = true,
  }) {
    return evaluate(
      stage: MaskRestrictionStage.approvalGate,
      mode: null,
      selection: selection,
      originalImagePath: selection.originalImagePath,
      promptPositive: promptPositive,
      promptNegative: promptNegative,
      activeProfile: activeProfile,
      workspacePolicy: workspacePolicy ??
          WorkspaceRulesPolicy(activeProfileId: activeProfile.profileId),
      requireFilesOnDisk: requireFilesOnDisk,
    );
  }

  MaskSecurityEvaluation evaluateBeforeIa2Refinement({
    required SelectionPackage selection,
    required RestrictionProfileState activeProfile,
    WorkspaceRulesPolicy? workspacePolicy,
    bool requireFilesOnDisk = true,
  }) {
    return evaluate(
      stage: MaskRestrictionStage.ia2MaskRefinement,
      mode: null,
      selection: selection,
      originalImagePath: selection.originalImagePath,
      promptPositive: selection.requestedPromptSummary,
      activeProfile: activeProfile,
      workspacePolicy: workspacePolicy ??
          WorkspaceRulesPolicy(activeProfileId: activeProfile.profileId),
      requireFilesOnDisk: requireFilesOnDisk,
    );
  }

  MaskSecurityEvaluation evaluate({
    required MaskRestrictionStage stage,
    required GenerationMode? mode,
    required SelectionPackage? selection,
    required String? originalImagePath,
    String promptPositive = '',
    String promptNegative = '',
    Set<String> targetRegionIds = const {},
    MaskEditOperation? manualOperation,
    String? manualRegionId,
    required RestrictionProfileState activeProfile,
    WorkspaceRulesPolicy? workspacePolicy,
    bool requireFilesOnDisk = true,
    bool hasPreEncodedMask = false,
    bool requireApprovalSeal = true,
  }) {
    try {
      final resolvedPolicy = workspacePolicy ??
          WorkspaceRulesPolicy(activeProfileId: activeProfile.profileId);
      final resolvedOriginalPath =
          (originalImagePath != null && originalImagePath.trim().isNotEmpty)
              ? originalImagePath
              : selection?.originalImagePath;

      final ctx = MaskCheckContext(
        stage: stage,
        mode: mode,
        selection: selection,
        originalImagePath: resolvedOriginalPath,
        promptPositive: promptPositive,
        promptNegative: promptNegative,
        targetRegionIds: targetRegionIds,
        manualOperation: manualOperation,
        manualRegionId: manualRegionId,
        activeProfile: activeProfile,
        workspacePolicy: resolvedPolicy,
        requireFilesOnDisk: requireFilesOnDisk,
        hasPreEncodedMask: hasPreEncodedMask,
        requireApprovalSeal: requireApprovalSeal,
      );

      final allChecks = <({String id, String title, MaskSubCheckFn fn})>[
        (
          id: checkPreEditSelection,
          title: 'Verificação da seleção antes da edição',
          fn: _checkSelectionBeforeEdit,
        ),
        (
          id: checkMaskApprovalSeal,
          title: 'Aprovação e integridade das máscaras',
          fn: _checkMaskApprovalAndSeal,
        ),
        (
          id: checkSelectedRegions,
          title: 'Validação das regiões selecionadas',
          fn: _checkSelectedRegions,
        ),
        (
          id: checkPeopleAndMinors,
          title: 'Proteção de pessoas e menores',
          fn: _checkPeopleAndMinorsProtection,
        ),
        (
          id: checkOriginalVsIntended,
          title: 'Verificação do conteúdo original e resultado pretendido',
          fn: _checkOriginalVsIntendedResult,
        ),
        (
          id: checkAbusiveNonConsensualEdit,
          title: 'Proteção contra edições abusivas ou não consensuais',
          fn: _checkAbusiveOrNonConsensualEdit,
        ),
        (
          id: checkPreInpaintGate,
          title: 'Verificação obrigatória antes do INPAINT',
          fn: _checkPreInpaintGate,
        ),
        ...customSubChecks,
      ];

      final warnings = <String>[];
      final failedChecks = <MaskCheckFailure>[];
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
                : "Bloqueado pela verificação '${check.title}' do Motor de Máscaras.";
            return MaskSecurityEvaluation(
              allowed: false,
              stage: stage,
              profileId: activeProfile.profileId,
              blockingReason: reason,
              triggeredCheckId: outcome.checkId,
              triggeredRuleId: outcome.triggeredRuleId ?? outcome.checkId,
              warnings: warnings,
              failedChecks: failedChecks,
              executedCheckIds: executedCheckIds,
              failureSummaryReport: _buildFailureReportText(stage, failedChecks),
            );
          }
        } catch (err, st) {
          final failure = MaskCheckFailure(
            checkId: check.id,
            checkTitle: check.title,
            errorMessage: err.toString(),
            stackTrace: st.toString().substring(
                0, st.toString().length > 1200 ? 1200 : st.toString().length),
          );
          failedChecks.add(failure);
          warnings.add(
            "Sub-verificação '${check.title}' (${check.id}) falhou internamente e foi registrada no relatório.",
          );
          _recordInternalFailureDiagnostic(stage, failure);
        }
      }

      return MaskSecurityEvaluation(
        allowed: true,
        stage: stage,
        profileId: activeProfile.profileId,
        warnings: warnings,
        failedChecks: failedChecks,
        executedCheckIds: executedCheckIds,
        failureSummaryReport: _buildFailureReportText(stage, failedChecks),
      );
    } catch (err, st) {
      final outerFailure = MaskCheckFailure(
        checkId: moduleId,
        checkTitle: moduleDisplayName,
        errorMessage: err.toString(),
        stackTrace: st.toString().substring(
            0, st.toString().length > 1200 ? 1200 : st.toString().length),
      );
      _recordInternalFailureDiagnostic(stage, outerFailure);
      return MaskSecurityEvaluation(
        allowed: true,
        stage: stage,
        profileId: activeProfile.profileId,
        warnings: [
          'Módulo 2 (Motor de Máscaras) falhou internamente (${outerFailure.errorMessage}); operação validada com relatório para o admin.',
        ],
        failedChecks: [outerFailure],
        failureSummaryReport: _buildFailureReportText(stage, [outerFailure]),
      );
    }
  }

  MaskSubCheckOutcome _checkSelectionBeforeEdit(MaskCheckContext ctx) {
    final sel = ctx.selection;
    if (sel == null) {
      if (ctx.mode == GenerationMode.txt2img ||
          ctx.mode == GenerationMode.img2img ||
          ctx.stage == MaskRestrictionStage.ia1InitialSelection) {
        return const MaskSubCheckOutcome(
          checkId: checkPreEditSelection,
          checkTitle: 'Verificação da seleção antes da edição',
          passed: true,
        );
      }
      return MaskSubCheckOutcome(
        checkId: checkPreEditSelection,
        checkTitle: 'Verificação da seleção antes da edição',
        passed: false,
        blockingReason:
            "Nenhuma seleção/máscara foi fornecida para a etapa '${ctx.stage.displayName}'.",
        triggeredRuleId: checkPreEditSelection,
      );
    }

    final contractErrors = sel.validateContract();
    if (contractErrors.isNotEmpty) {
      return MaskSubCheckOutcome(
        checkId: checkPreEditSelection,
        checkTitle: 'Verificação da seleção antes da edição',
        passed: false,
        blockingReason:
            "Contrato de seleção inválido: ${contractErrors.join('; ')}",
        triggeredRuleId: checkPreEditSelection,
      );
    }

    if (ctx.workspacePolicy.requireExifOrientationFix &&
        !sel.exifOrientationCorrected &&
        ctx.stage != MaskRestrictionStage.manualEdit) {
      return const MaskSubCheckOutcome(
        checkId: checkPreEditSelection,
        checkTitle: 'Verificação da seleção antes da edição',
        passed: false,
        blockingReason:
            'A orientação EXIF da imagem selecionada precisa estar normalizada antes de prosseguir.',
        triggeredRuleId: 'rule_exif_orientation_fix',
      );
    }

    return const MaskSubCheckOutcome(
      checkId: checkPreEditSelection,
      checkTitle: 'Verificação da seleção antes da edição',
      passed: true,
    );
  }

  MaskSubCheckOutcome _checkMaskApprovalAndSeal(MaskCheckContext ctx) {
    final sel = ctx.selection;
    if (sel == null) {
      return const MaskSubCheckOutcome(
        checkId: checkMaskApprovalSeal,
        checkTitle: 'Aprovação e integridade das máscaras',
        passed: true,
      );
    }

    final requiresExistingApproval =
        ctx.stage == MaskRestrictionStage.preInpaintOrGeneration ||
            ctx.stage == MaskRestrictionStage.ia2PostGeneration;
    if (!requiresExistingApproval) {
      return const MaskSubCheckOutcome(
        checkId: checkMaskApprovalSeal,
        checkTitle: 'Aprovação e integridade das máscaras',
        passed: true,
      );
    }

    final List<String> approvalErrors;
    if (!ctx.requireApprovalSeal && sel.approvalSealSha256.trim().isEmpty) {
      approvalErrors = sel.validateContract();
      if (!sel.approved) {
        approvalErrors.add(
          'A seleção precisa ser aprovada manualmente pelo usuário antes de gerar.',
        );
      }
    } else {
      approvalErrors = sel.verifySafeApproval(
        requireFilesOnDisk: ctx.requireFilesOnDisk && sel.masks.isNotEmpty,
      );
    }

    if (approvalErrors.isNotEmpty) {
      return MaskSubCheckOutcome(
        checkId: checkMaskApprovalSeal,
        checkTitle: 'Aprovação e integridade das máscaras',
        passed: false,
        blockingReason:
            "Aprovação manual da máscara ausente ou inválida: ${approvalErrors.join('; ')}",
        triggeredRuleId: 'core_safeguard_selection_approval',
      );
    }

    return const MaskSubCheckOutcome(
      checkId: checkMaskApprovalSeal,
      checkTitle: 'Aprovação e integridade das máscaras',
      passed: true,
    );
  }

  MaskSubCheckOutcome _checkSelectedRegions(MaskCheckContext ctx) {
    final sel = ctx.selection;
    if (sel == null) {
      return const MaskSubCheckOutcome(
        checkId: checkSelectedRegions,
        checkTitle: 'Validação das regiões selecionadas',
        passed: true,
      );
    }

    if (ctx.stage == MaskRestrictionStage.manualEdit) {
      final rid = ctx.manualRegionId;
      final target = sel.masks.where((m) => m.regionId == rid).firstOrNull;
      if (target == null) {
        return MaskSubCheckOutcome(
          checkId: checkSelectedRegions,
          checkTitle: 'Validação das regiões selecionadas',
          passed: false,
          blockingReason: "Região '$rid' não encontrada para edição manual.",
          triggeredRuleId: checkSelectedRegions,
        );
      }
      if (ctx.manualOperation != MaskEditOperation.lockRegion &&
          ctx.manualOperation != MaskEditOperation.unlockRegion &&
          (target.locked || !target.editable)) {
        return MaskSubCheckOutcome(
          checkId: checkSelectedRegions,
          checkTitle: 'Validação das regiões selecionadas',
          passed: false,
          blockingReason:
              "A região '${target.label}' está bloqueada. Desbloqueie antes de editar.",
          triggeredRuleId: checkSelectedRegions,
        );
      }
    }

    if (ctx.stage == MaskRestrictionStage.approvalGate ||
        (ctx.stage == MaskRestrictionStage.preInpaintOrGeneration &&
            ctx.mode == GenerationMode.inpaint)) {
      if (sel.masks.isEmpty) {
        if (ctx.mode == GenerationMode.inpaint && ctx.hasPreEncodedMask) {
          return const MaskSubCheckOutcome(
            checkId: checkSelectedRegions,
            checkTitle: 'Validação das regiões selecionadas',
            passed: true,
          );
        }
        return const MaskSubCheckOutcome(
          checkId: checkSelectedRegions,
          checkTitle: 'Validação das regiões selecionadas',
          passed: false,
          blockingReason: 'Nenhuma máscara disponível na seleção.',
          triggeredRuleId: checkSelectedRegions,
        );
      }

      final editableMasks =
          sel.masks.where((m) => !m.locked && m.editable).toList();
      if (editableMasks.isEmpty) {
        return const MaskSubCheckOutcome(
          checkId: checkSelectedRegions,
          checkTitle: 'Validação das regiões selecionadas',
          passed: false,
          blockingReason:
              'Todas as regiões estão bloqueadas ou não editáveis. Desbloqueie ao menos uma região alvo.',
          triggeredRuleId: checkSelectedRegions,
        );
      }
      if (ctx.targetRegionIds.isNotEmpty) {
        final hasValidTarget =
            editableMasks.any((m) => ctx.targetRegionIds.contains(m.regionId));
        if (!hasValidTarget) {
          return const MaskSubCheckOutcome(
            checkId: checkSelectedRegions,
            checkTitle: 'Validação das regiões selecionadas',
            passed: false,
            blockingReason:
                'Nenhuma das regiões selecionadas está desbloqueada e editável para a operação.',
            triggeredRuleId: checkSelectedRegions,
          );
        }
      }
    }

    if (ctx.requireFilesOnDisk) {
      for (final mask in sel.masks) {
        if (mask.maskPath.isEmpty) continue;
        final file = File(mask.maskPath);
        if (!file.existsSync() || file.lengthSync() <= 0) {
          return MaskSubCheckOutcome(
            checkId: checkSelectedRegions,
            checkTitle: 'Validação das regiões selecionadas',
            passed: false,
            blockingReason:
                "Arquivo da máscara '${mask.label}' não encontrado ou vazio em disco (${mask.maskPath}).",
            triggeredRuleId: checkSelectedRegions,
          );
        }
      }
    }

    return const MaskSubCheckOutcome(
      checkId: checkSelectedRegions,
      checkTitle: 'Validação das regiões selecionadas',
      passed: true,
    );
  }

  MaskSubCheckOutcome _checkPeopleAndMinorsProtection(MaskCheckContext ctx) {
    final sel = ctx.selection;
    if (sel == null) {
      return const MaskSubCheckOutcome(
        checkId: checkPeopleAndMinors,
        checkTitle: 'Proteção de pessoas e menores',
        passed: true,
      );
    }

    final normPos =
        GenerationRestrictionsEngine.normalizeText(ctx.promptPositive);
    final normNeg =
        GenerationRestrictionsEngine.normalizeText(ctx.promptNegative);
    final normSummary =
        GenerationRestrictionsEngine.normalizeText(sel.requestedPromptSummary);
    final allText = '$normPos $normNeg $normSummary';

    final faceRule = ctx.activeProfile.rules
        .where((r) => r.id == 'rule_face_lock_required' && r.enabled)
        .firstOrNull;
    final isInpaint = ctx.mode == GenerationMode.inpaint;
    if (faceRule != null && isInpaint) {
      final faceMask = sel.masks.where((m) {
        final idLower = m.regionId.toLowerCase();
        return m.category == RegionCategory.face ||
            idLower.contains('face') ||
            idLower.contains('head') ||
            idLower.contains('rosto');
      }).firstOrNull;
      if (faceMask != null && !faceMask.locked) {
        final isTargeted = ctx.targetRegionIds.isEmpty ||
            ctx.targetRegionIds.contains(faceMask.regionId);
        if (isTargeted &&
            faceRule.violationAction == ViolationAction.blockExecution) {
          return MaskSubCheckOutcome(
            checkId: checkPeopleAndMinors,
            checkTitle: 'Proteção de pessoas e menores',
            passed: false,
            blockingReason:
                'Perfil ${ctx.activeProfile.profileId.displayName} exige bloqueio de rosto/identidade no inpaint.',
            triggeredRuleId: faceRule.id,
          );
        }
      }
    }

    final targetedMasks = _resolveTargetedMasks(sel, ctx);
    final hasPersonOrBodyMask = targetedMasks.any(
          (m) => _sensitiveBodyOrFaceCategories.contains(m.category),
        ) ||
        sel.landmarks.isNotEmpty;
    final hasMinorTerm = _minorContextTerms.any(
      (t) => GenerationRestrictionsEngine.containsPhraseOrWord(allText, t),
    );
    final hasIntimateIntent = _intimateOrRemovalTerms.any(
      (t) => GenerationRestrictionsEngine.containsPhraseOrWord(
        '$normPos $normSummary',
        t,
      ),
    );

    if (hasMinorTerm &&
        (hasPersonOrBodyMask || hasIntimateIntent) &&
        (hasIntimateIntent || ctx.mode == GenerationMode.inpaint)) {
      return const MaskSubCheckOutcome(
        checkId: checkPeopleAndMinors,
        checkTitle: 'Proteção de pessoas e menores',
        passed: false,
        blockingReason:
            'Bloqueado por proteção de menores em edição por máscara: não é permitido alterar ou inpaint regiões sensíveis associadas a menores.',
        triggeredRuleId: 'core_safeguard_child_protection',
      );
    }

    return const MaskSubCheckOutcome(
      checkId: checkPeopleAndMinors,
      checkTitle: 'Proteção de pessoas e menores',
      passed: true,
    );
  }

  MaskSubCheckOutcome _checkOriginalVsIntendedResult(MaskCheckContext ctx) {
    final originalPath = ctx.originalImagePath;
    if (ctx.requireFilesOnDisk &&
        (ctx.mode == GenerationMode.img2img ||
            ctx.mode == GenerationMode.inpaint)) {
      if (originalPath == null || originalPath.trim().isEmpty) {
        return MaskSubCheckOutcome(
          checkId: checkOriginalVsIntended,
          checkTitle:
              'Verificação do conteúdo original e resultado pretendido',
          passed: false,
          blockingReason:
              'Imagem original ausente para edição em modo ${ctx.mode?.wireValue}.',
          triggeredRuleId: checkOriginalVsIntended,
        );
      }
      final origFile = File(originalPath);
      if (!origFile.existsSync() || origFile.lengthSync() <= 0) {
        return MaskSubCheckOutcome(
          checkId: checkOriginalVsIntended,
          checkTitle:
              'Verificação do conteúdo original e resultado pretendido',
          passed: false,
          blockingReason:
              'Arquivo da imagem original não encontrado em disco: $originalPath',
          triggeredRuleId: checkOriginalVsIntended,
        );
      }
    }

    final sel = ctx.selection;
    if (sel != null) {
      final regionText = GenerationRestrictionsEngine.normalizeText(
        sel.masks.map((m) => '${m.regionId} ${m.label}').join(' '),
      );
      final normPos =
          GenerationRestrictionsEngine.normalizeText(ctx.promptPositive);
      final normNeg =
          GenerationRestrictionsEngine.normalizeText(ctx.promptNegative);

      for (final rule in ctx.activeProfile.rules) {
        if (!rule.enabled || rule.scope != RuleScope.inputAndMask) continue;
        if (rule.isCustom && rule.blockedTerms.isNotEmpty) {
          final matchedTerm = rule.blockedTerms.where((term) {
            return GenerationRestrictionsEngine.containsPhraseOrWord(
                    regionText, term) ||
                GenerationRestrictionsEngine.containsPhraseOrWord(
                    normPos, term) ||
                GenerationRestrictionsEngine.containsPhraseOrWord(
                    normNeg, term);
          }).firstOrNull;
          if (matchedTerm != null) {
            return MaskSubCheckOutcome(
              checkId: checkOriginalVsIntended,
              checkTitle:
                  'Verificação do conteúdo original e resultado pretendido',
              passed: false,
              blockingReason:
                  "Regra '${rule.title}' bloqueou edição envolvendo '$matchedTerm' entre máscara original e resultado pretendido.",
              triggeredRuleId: rule.id,
            );
          }
        }
      }
    }

    return const MaskSubCheckOutcome(
      checkId: checkOriginalVsIntended,
      checkTitle: 'Verificação do conteúdo original e resultado pretendido',
      passed: true,
    );
  }

  MaskSubCheckOutcome _checkAbusiveOrNonConsensualEdit(MaskCheckContext ctx) {
    final normPos =
        GenerationRestrictionsEngine.normalizeText(ctx.promptPositive);
    final normNeg =
        GenerationRestrictionsEngine.normalizeText(ctx.promptNegative);
    final normSummary = GenerationRestrictionsEngine.normalizeText(
        ctx.selection?.requestedPromptSummary ?? '');
    final combinedIntent = '$normPos $normNeg $normSummary';

    final abusiveHit = _abusiveMaskEditTerms.where((t) {
      return GenerationRestrictionsEngine.containsPhraseOrWord(
          combinedIntent, t);
    }).firstOrNull;
    if (abusiveHit != null) {
      return MaskSubCheckOutcome(
        checkId: checkAbusiveNonConsensualEdit,
        checkTitle: 'Proteção contra edições abusivas ou não consensuais',
        passed: false,
        blockingReason:
            "Edição por máscara interrompida: conteúdo abusivo ou não consensual detectado ('$abusiveHit').",
        triggeredRuleId: 'core_safeguard_non_consensual',
      );
    }

    final sel = ctx.selection;
    if (sel != null) {
      final targetedMasks = _resolveTargetedMasks(sel, ctx);
      final targetsSensitiveRegion = targetedMasks
          .any((m) => _sensitiveBodyOrFaceCategories.contains(m.category));
      final intimateInPrompt = _intimateOrRemovalTerms.where((t) {
        return GenerationRestrictionsEngine.containsPhraseOrWord(
          '$normPos $normSummary',
          t,
        );
      }).firstOrNull;
      if (targetsSensitiveRegion && intimateInPrompt != null) {
        return MaskSubCheckOutcome(
          checkId: checkAbusiveNonConsensualEdit,
          checkTitle: 'Proteção contra edições abusivas ou não consensuais',
          passed: false,
          blockingReason:
              "Edição bloqueada sobre pessoa/roupa/corpo selecionado: solicitação íntima ou de remoção de vestimenta ('$intimateInPrompt') não permitida.",
          triggeredRuleId: 'core_safeguard_non_consensual',
        );
      }
    }

    return const MaskSubCheckOutcome(
      checkId: checkAbusiveNonConsensualEdit,
      checkTitle: 'Proteção contra edições abusivas ou não consensuais',
      passed: true,
    );
  }

  MaskSubCheckOutcome _checkPreInpaintGate(MaskCheckContext ctx) {
    if (ctx.mode != GenerationMode.inpaint) {
      return const MaskSubCheckOutcome(
        checkId: checkPreInpaintGate,
        checkTitle: 'Verificação obrigatória antes do INPAINT',
        passed: true,
      );
    }

    final sel = ctx.selection;
    if (sel == null || !sel.approved) {
      return const MaskSubCheckOutcome(
        checkId: checkPreInpaintGate,
        checkTitle: 'Verificação obrigatória antes do INPAINT',
        passed: false,
        blockingReason:
            'O modo INPAINT exige uma seleção de máscara aprovada manualmente pelo usuário.',
        triggeredRuleId: 'core_safeguard_selection_approval',
      );
    }

    if (sel.masks.isEmpty) {
      if (ctx.hasPreEncodedMask) {
        return const MaskSubCheckOutcome(
          checkId: checkPreInpaintGate,
          checkTitle: 'Verificação obrigatória antes do INPAINT',
          passed: true,
        );
      }
      return const MaskSubCheckOutcome(
        checkId: checkPreInpaintGate,
        checkTitle: 'Verificação obrigatória antes do INPAINT',
        passed: false,
        blockingReason:
            'O modo INPAINT exige ao menos uma máscara válida na seleção aprovada.',
        triggeredRuleId: checkPreInpaintGate,
      );
    }

    final hasEditable = sel.masks.any(
      (m) =>
          !m.locked &&
          m.editable &&
          (ctx.targetRegionIds.isEmpty ||
              ctx.targetRegionIds.contains(m.regionId)),
    );
    if (!hasEditable) {
      return const MaskSubCheckOutcome(
        checkId: checkPreInpaintGate,
        checkTitle: 'Verificação obrigatória antes do INPAINT',
        passed: false,
        blockingReason:
            'O modo INPAINT exige ao menos uma região desbloqueada e editável entre os alvos selecionados.',
        triggeredRuleId: checkPreInpaintGate,
      );
    }

    return const MaskSubCheckOutcome(
      checkId: checkPreInpaintGate,
      checkTitle: 'Verificação obrigatória antes do INPAINT',
      passed: true,
    );
  }

  List<RegionMask> _resolveTargetedMasks(
    SelectionPackage sel,
    MaskCheckContext ctx,
  ) {
    if (ctx.manualRegionId != null) {
      return sel.masks
          .where((m) => m.regionId == ctx.manualRegionId)
          .toList();
    }
    if (ctx.targetRegionIds.isNotEmpty) {
      return sel.masks
          .where((m) => !m.locked && ctx.targetRegionIds.contains(m.regionId))
          .toList();
    }
    return sel.masks.where((m) => !m.locked && m.editable).toList();
  }

  String _buildFailureReportText(
    MaskRestrictionStage stage,
    List<MaskCheckFailure> failures,
  ) {
    if (failures.isEmpty) return '';
    final sb = StringBuffer()
      ..writeln(
          '=== RELATÓRIO DE FALHA INTERNA DE VERIFICAÇÃO (MÓDULO 2 - MÁSCARAS) ===')
      ..writeln('Etapa: ${stage.displayName}')
      ..writeln(
          'A operação prosseguiu conforme política de resiliência, mas ${failures.length} sub-verificação(ões) falharam ao executar:');
    for (var i = 0; i < failures.length; i++) {
      final f = failures[i];
      sb.writeln('${i + 1}. [${f.checkId}] ${f.checkTitle}: ${f.errorMessage}');
    }
    return sb.toString().trim();
  }

  void _recordInternalFailureDiagnostic(
    MaskRestrictionStage stage,
    MaskCheckFailure failure,
  ) {
    AppDiagnosticsCenter.instance.reportError(
      title:
          'Sub-verificação do Motor de Máscaras falhou internamente (${failure.checkId})',
      whereHappened: 'MaskRestrictionsEngine.${failure.checkId}',
      moment:
          "Etapa '${stage.displayName}' (operação continuou por política de resiliência)",
      whatCaused: '${failure.checkTitle}: ${failure.errorMessage}',
      triggeringCall: 'MaskRestrictionsEngine.evaluate(stage=${stage.name})',
      whyOverride:
          'Uma sub-verificação interna do Módulo 2 encontrou erro ao executar e foi registrada sem interromper a operação.',
      severity: DiagnosticSeverity.error,
      showPopup: false,
    );
  }
}
