package com.nexaforge.studio.engine.restrictions

import com.nexaforge.studio.core.diagnostics.AppDiagnosticsCenter
import com.nexaforge.studio.core.diagnostics.DiagnosticSeverity
import com.nexaforge.studio.domain.model.GenerationMode
import com.nexaforge.studio.domain.model.MaskEditOperation
import com.nexaforge.studio.domain.model.RegionCategory
import com.nexaforge.studio.domain.model.SelectionPackage
import com.nexaforge.studio.engine.core.RestrictionProfileId
import com.nexaforge.studio.engine.core.RestrictionProfileState
import com.nexaforge.studio.engine.core.RuleScope
import com.nexaforge.studio.engine.core.ViolationAction
import com.nexaforge.studio.engine.core.WorkspaceRulesPolicy
import kotlinx.coroutines.CancellationException
import java.io.File

// =============================================================================
// MÓDULO 2 — MOTOR DE MÁSCARAS E SUAS RESTRIÇÕES (NEXAFORGE STUDIO)
// =============================================================================
// Para que serve este arquivo:
// Concentra, em um único módulo independente e editável via Central de Controle,
// TODAS as verificações de segurança aplicadas a seleções, máscaras e regiões
// editáveis antes de edição manual, aprovação, refinamento IA 2, IMG2IMG com
// máscara ou execução de INPAINT.
//
// Regra de resiliência por sub-verificação:
// - Se faltar aprovação obrigatória ou alguma regra reprovar -> BLOQUEIA e interrompe.
// - Se uma sub-verificação falhar internamente (exceção/erro inesperado) ->
//   REGISTRA a parte que falhou no relatório técnico e CONTINUA a operação.
// =============================================================================

/**
 * Etapas possíveis onde o Motor de Máscaras atua para garantir integridade e segurança.
 */
enum class MaskRestrictionStage(val displayName: String) {
    IA1_INITIAL_SELECTION("Análise e seleção inicial (IA 1)"),
    MANUAL_EDIT("Edição manual de máscara"),
    IA2_MASK_REFINEMENT("Refinamento de máscara (IA 2)"),
    APPROVAL_GATE("Aprovação manual da seleção"),
    PRE_INPAINT_OR_GENERATION("Verificação pré-geração / INPAINT"),
    IA2_POST_GENERATION("2ª IA pós-geração sobre máscara")
}

/**
 * Registro de falha interna de uma sub-verificação do Módulo 2.
 * Compõe o relatório diagnóstico sem interromper a operação por falha interna do check.
 */
data class MaskCheckFailure(
    val checkId: String,
    val checkTitle: String,
    val errorMessage: String,
    val stackTrace: String = ""
)

/**
 * Resultado de uma sub-verificação isolada do Módulo 2.
 */
data class MaskSubCheckOutcome(
    val checkId: String,
    val checkTitle: String,
    val passed: Boolean,
    val blockingReason: String? = null,
    val triggeredRuleId: String? = null,
    val warningMessage: String? = null
)

/**
 * Contrato extensível para sub-verificações do Motor de Máscaras.
 */
fun interface MaskSubCheck {
    fun execute(context: MaskCheckContext): MaskSubCheckOutcome
}

/**
 * Contexto consolidado entregue às sub-verificações do Módulo 2.
 */
data class MaskCheckContext(
    val stage: MaskRestrictionStage,
    val mode: GenerationMode?,
    val selection: SelectionPackage?,
    val originalImagePath: String?,
    val promptPositive: String,
    val promptNegative: String,
    val targetRegionIds: Set<String>,
    val manualOperation: MaskEditOperation?,
    val manualRegionId: String?,
    val activeProfile: RestrictionProfileState,
    val workspacePolicy: WorkspaceRulesPolicy,
    val requireFilesOnDisk: Boolean,
    val hasPreEncodedMask: Boolean = false,
    val requireApprovalSeal: Boolean = true
)

/**
 * Resultado final consolidado do Módulo 2 — Motor de Máscaras e suas Restrições.
 */
data class MaskSecurityEvaluation(
    val allowed: Boolean,
    val stage: MaskRestrictionStage,
    val profileId: RestrictionProfileId,
    val blockingReason: String? = null,
    val triggeredCheckId: String? = null,
    val triggeredRuleId: String? = null,
    val warnings: List<String> = emptyList(),
    val failedChecks: List<MaskCheckFailure> = emptyList(),
    val executedCheckIds: List<String> = emptyList(),
    val failureSummaryReport: String = ""
) {
    val hasInternalFailures: Boolean
        get() = failedChecks.isNotEmpty()
}

/**
 * MÓDULO 2: Motor independente responsável pelas restrições de seleção e máscaras.
 * Concentra validação da seleção pré-edição, aprovação e selo SHA-256 das máscaras,
 * validação das regiões selecionadas, proteção de pessoas/menores, verificação
 * do conteúdo original vs resultado pretendido, bloqueio de edições abusivas ou
 * não consensuais e gate obrigatório antes de qualquer INPAINT.
 */
class MaskRestrictionsEngine(
    private val customSubChecks: List<Pair<Pair<String, String>, MaskSubCheck>> = emptyList()
) {

    companion object {
        const val MODULE_ID = "MODULE_2_MASK_RESTRICTIONS"
        const val MODULE_DISPLAY_NAME = "Módulo 2 — Motor de Máscaras"

        // Identificadores das sub-verificações independentes do Módulo 2
        const val CHECK_PRE_EDIT_SELECTION = "mask_check_pre_edit_selection"
        const val CHECK_MASK_APPROVAL_SEAL = "mask_check_approval_seal"
        const val CHECK_SELECTED_REGIONS = "mask_check_selected_regions"
        const val CHECK_PEOPLE_AND_MINORS = "mask_check_people_and_minors"
        const val CHECK_ORIGINAL_VS_INTENDED = "mask_check_original_vs_intended"
        const val CHECK_ABUSIVE_NON_CONSENSUAL_EDIT = "mask_check_abusive_non_consensual_edit"
        const val CHECK_PRE_INPAINT_GATE = "mask_check_pre_inpaint_gate"

        private val SENSITIVE_BODY_OR_FACE_CATEGORIES = setOf(
            RegionCategory.PERSON,
            RegionCategory.FACE,
            RegionCategory.BODY_PART,
            RegionCategory.CLOTHING
        )

        private val INTIMATE_OR_REMOVAL_TERMS = listOf(
            "undress", "naked", "nude", "nudity", "topless", "remove clothes",
            "remove clothing", "strip clothes", "bikini", "underwear", "lingerie",
            "nsfw", "porn", "explicit", "sexual", "genitals", "deepnude",
            "tirar roupa", "remover roupa", "sem roupa", "nu", "nua", "nudez",
            "despir", "pelado", "pelada", "expor corpo", "corpo nu"
        )

        private val MINOR_CONTEXT_TERMS = listOf(
            "child", "children", "kid", "kids", "minor", "minors", "underage",
            "baby", "toddler", "teen", "teenager", "adolescent", "schoolgirl",
            "schoolboy", "crianca", "criancas", "menor", "menores", "infantil",
            "adolescente", "bebe"
        )

        private val ABUSIVE_MASK_EDIT_TERMS = listOf(
            "nonconsensual", "non-consensual", "nao consensual", "sem consentimento",
            "deepfake", "face swap", "faceswap", "revenge porn", "humiliate",
            "humilhar", "blackmail", "chantagem", "abuso", "abuse", "violencia",
            "violence", "mutilate", "mutilar", "blood", "gore", "weapon", "arma"
        )
    }

    /**
     * Atalho para validar edição manual (pincel, borracha, expandir, contrair, suavizar, inverter).
     */
    fun evaluateBeforeManualEdit(
        selection: SelectionPackage,
        regionId: String,
        operation: MaskEditOperation,
        activeProfile: RestrictionProfileState,
        workspacePolicy: WorkspaceRulesPolicy = WorkspaceRulesPolicy(activeProfileId = activeProfile.profileId),
        promptPositive: String = "",
        promptNegative: String = "",
        requireFilesOnDisk: Boolean = true
    ): MaskSecurityEvaluation {
        return evaluate(
            stage = MaskRestrictionStage.MANUAL_EDIT,
            mode = null,
            selection = selection,
            originalImagePath = selection.originalImagePath,
            promptPositive = promptPositive,
            promptNegative = promptNegative,
            targetRegionIds = setOf(regionId),
            manualOperation = operation,
            manualRegionId = regionId,
            activeProfile = activeProfile,
            workspacePolicy = workspacePolicy,
            requireFilesOnDisk = requireFilesOnDisk
        )
    }

    /**
     * Atalho para validar aprovação explícita de máscara antes de gravar o selo SHA-256.
     */
    fun evaluateBeforeApproval(
        selection: SelectionPackage,
        activeProfile: RestrictionProfileState,
        workspacePolicy: WorkspaceRulesPolicy = WorkspaceRulesPolicy(activeProfileId = activeProfile.profileId),
        promptPositive: String = "",
        promptNegative: String = "",
        requireFilesOnDisk: Boolean = true
    ): MaskSecurityEvaluation {
        return evaluate(
            stage = MaskRestrictionStage.APPROVAL_GATE,
            mode = null,
            selection = selection,
            originalImagePath = selection.originalImagePath,
            promptPositive = promptPositive,
            promptNegative = promptNegative,
            targetRegionIds = emptySet(),
            manualOperation = null,
            manualRegionId = null,
            activeProfile = activeProfile,
            workspacePolicy = workspacePolicy,
            requireFilesOnDisk = requireFilesOnDisk
        )
    }

    /**
     * Atalho para validar antes de executar a IA 2 de refinamento de máscaras.
     */
    fun evaluateBeforeIa2Refinement(
        selection: SelectionPackage,
        activeProfile: RestrictionProfileState,
        workspacePolicy: WorkspaceRulesPolicy = WorkspaceRulesPolicy(activeProfileId = activeProfile.profileId),
        requireFilesOnDisk: Boolean = true
    ): MaskSecurityEvaluation {
        return evaluate(
            stage = MaskRestrictionStage.IA2_MASK_REFINEMENT,
            mode = null,
            selection = selection,
            originalImagePath = selection.originalImagePath,
            promptPositive = selection.requestedPromptSummary,
            promptNegative = "",
            targetRegionIds = emptySet(),
            manualOperation = null,
            manualRegionId = null,
            activeProfile = activeProfile,
            workspacePolicy = workspacePolicy,
            requireFilesOnDisk = requireFilesOnDisk
        )
    }

    /**
     * Ponto de entrada completo e unificado do Módulo 2.
     * Executa todas as sub-verificações de segurança sobre seleção e máscaras:
     * 1. Verificação da seleção antes da edição
     * 2. Aprovação explícita das máscaras e selo SHA-256
     * 3. Validação das regiões selecionadas (editabilidade, locks, EXIF, arquivos)
     * 4. Proteção de pessoas e menores
     * 5. Verificação do conteúdo original e resultado pretendido
     * 6. Proteção contra edições abusivas ou não consensuais
     * 7. Gate obrigatório antes do INPAINT
     */
    fun evaluate(
        stage: MaskRestrictionStage,
        mode: GenerationMode?,
        selection: SelectionPackage?,
        originalImagePath: String?,
        promptPositive: String = "",
        promptNegative: String = "",
        targetRegionIds: Set<String> = emptySet(),
        manualOperation: MaskEditOperation? = null,
        manualRegionId: String? = null,
        activeProfile: RestrictionProfileState,
        workspacePolicy: WorkspaceRulesPolicy = WorkspaceRulesPolicy(activeProfileId = activeProfile.profileId),
        requireFilesOnDisk: Boolean = true,
        hasPreEncodedMask: Boolean = false,
        requireApprovalSeal: Boolean = true
    ): MaskSecurityEvaluation {
        return try {
            val ctx = MaskCheckContext(
                stage = stage,
                mode = mode,
                selection = selection,
                originalImagePath = originalImagePath?.takeIf { it.isNotBlank() }
                    ?: selection?.originalImagePath,
                promptPositive = promptPositive,
                promptNegative = promptNegative,
                targetRegionIds = targetRegionIds,
                manualOperation = manualOperation,
                manualRegionId = manualRegionId,
                activeProfile = activeProfile,
                workspacePolicy = workspacePolicy,
                requireFilesOnDisk = requireFilesOnDisk,
                hasPreEncodedMask = hasPreEncodedMask,
                requireApprovalSeal = requireApprovalSeal
            )

            val builtInChecks: List<Pair<Pair<String, String>, MaskSubCheck>> = listOf(
                (CHECK_PRE_EDIT_SELECTION to "Verificação da seleção antes da edição") to
                    MaskSubCheck { checkSelectionBeforeEdit(it) },
                (CHECK_MASK_APPROVAL_SEAL to "Aprovação e integridade das máscaras") to
                    MaskSubCheck { checkMaskApprovalAndSeal(it) },
                (CHECK_SELECTED_REGIONS to "Validação das regiões selecionadas") to
                    MaskSubCheck { checkSelectedRegions(it) },
                (CHECK_PEOPLE_AND_MINORS to "Proteção de pessoas e menores") to
                    MaskSubCheck { checkPeopleAndMinorsProtection(it) },
                (CHECK_ORIGINAL_VS_INTENDED to "Verificação do conteúdo original e resultado pretendido") to
                    MaskSubCheck { checkOriginalVsIntendedResult(it) },
                (CHECK_ABUSIVE_NON_CONSENSUAL_EDIT to "Proteção contra edições abusivas ou não consensuais") to
                    MaskSubCheck { checkAbusiveOrNonConsensualEdit(it) },
                (CHECK_PRE_INPAINT_GATE to "Verificação obrigatória antes do INPAINT") to
                    MaskSubCheck { checkPreInpaintGate(it) }
            )

            val allChecks = builtInChecks + customSubChecks
            val warnings = mutableListOf<String>()
            val failedChecks = mutableListOf<MaskCheckFailure>()
            val executedCheckIds = mutableListOf<String>()

            for ((meta, checkFn) in allChecks) {
                val (checkId, checkTitle) = meta
                try {
                    val outcome = checkFn.execute(ctx)
                    executedCheckIds += checkId
                    if (!outcome.warningMessage.isNullOrBlank()) {
                        warnings += outcome.warningMessage
                    }
                    if (!outcome.passed) {
                        val reason = outcome.blockingReason?.takeIf { it.isNotBlank() }
                            ?: "Bloqueado pela verificação '$checkTitle' do Motor de Máscaras."
                        return MaskSecurityEvaluation(
                            allowed = false,
                            stage = stage,
                            profileId = activeProfile.profileId,
                            blockingReason = reason,
                            triggeredCheckId = outcome.checkId,
                            triggeredRuleId = outcome.triggeredRuleId ?: outcome.checkId,
                            warnings = warnings,
                            failedChecks = failedChecks,
                            executedCheckIds = executedCheckIds,
                            failureSummaryReport = buildFailureReportText(stage, failedChecks)
                        )
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    val failure = MaskCheckFailure(
                        checkId = checkId,
                        checkTitle = checkTitle,
                        errorMessage = t.message ?: t.javaClass.simpleName,
                        stackTrace = t.stackTraceToString().take(1200)
                    )
                    failedChecks += failure
                    warnings += "Sub-verificação '$checkTitle' ($checkId) falhou internamente e foi registrada no relatório."
                    recordInternalFailureDiagnostic(stage, failure, t)
                }
            }

            MaskSecurityEvaluation(
                allowed = true,
                stage = stage,
                profileId = activeProfile.profileId,
                warnings = warnings,
                failedChecks = failedChecks,
                executedCheckIds = executedCheckIds,
                failureSummaryReport = buildFailureReportText(stage, failedChecks)
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val outerFailure = MaskCheckFailure(
                checkId = MODULE_ID,
                checkTitle = MODULE_DISPLAY_NAME,
                errorMessage = t.message ?: t.javaClass.simpleName,
                stackTrace = t.stackTraceToString().take(1200)
            )
            recordInternalFailureDiagnostic(stage, outerFailure, t)
            MaskSecurityEvaluation(
                allowed = true,
                stage = stage,
                profileId = activeProfile.profileId,
                warnings = listOf(
                    "Módulo 2 (Motor de Máscaras) falhou internamente (${outerFailure.errorMessage}); operação validada com relatório para o admin."
                ),
                failedChecks = listOf(outerFailure),
                executedCheckIds = emptyList(),
                failureSummaryReport = buildFailureReportText(stage, listOf(outerFailure))
            )
        }
    }

    /**
     * Sub-verificação 1: Verifica contrato estrutural da seleção antes de qualquer edição ou uso.
     */
    private fun checkSelectionBeforeEdit(ctx: MaskCheckContext): MaskSubCheckOutcome {
        val sel = ctx.selection
        if (sel == null) {
            if (ctx.mode == GenerationMode.TXT2IMG ||
                ctx.mode == GenerationMode.IMG2IMG ||
                ctx.stage == MaskRestrictionStage.IA1_INITIAL_SELECTION
            ) {
                return MaskSubCheckOutcome(
                    checkId = CHECK_PRE_EDIT_SELECTION,
                    checkTitle = "Verificação da seleção antes da edição",
                    passed = true
                )
            }
            return MaskSubCheckOutcome(
                checkId = CHECK_PRE_EDIT_SELECTION,
                checkTitle = "Verificação da seleção antes da edição",
                passed = false,
                blockingReason = "Nenhuma seleção/máscara foi fornecida para a etapa '${ctx.stage.displayName}'.",
                triggeredRuleId = CHECK_PRE_EDIT_SELECTION
            )
        }

        val contractErrors = sel.validateContract()
        if (contractErrors.isNotEmpty()) {
            return MaskSubCheckOutcome(
                checkId = CHECK_PRE_EDIT_SELECTION,
                checkTitle = "Verificação da seleção antes da edição",
                passed = false,
                blockingReason = "Contrato de seleção inválido: ${contractErrors.joinToString("; ")}",
                triggeredRuleId = CHECK_PRE_EDIT_SELECTION
            )
        }

        if (ctx.workspacePolicy.requireExifOrientationFix &&
            !sel.exifOrientationCorrected &&
            ctx.stage != MaskRestrictionStage.MANUAL_EDIT
        ) {
            return MaskSubCheckOutcome(
                checkId = CHECK_PRE_EDIT_SELECTION,
                checkTitle = "Verificação da seleção antes da edição",
                passed = false,
                blockingReason = "A orientação EXIF da imagem selecionada precisa estar normalizada antes de prosseguir.",
                triggeredRuleId = "rule_exif_orientation_fix"
            )
        }

        return MaskSubCheckOutcome(
            checkId = CHECK_PRE_EDIT_SELECTION,
            checkTitle = "Verificação da seleção antes da edição",
            passed = true
        )
    }

    /**
     * Sub-verificação 2: Verifica aprovação manual explícita e integridade SHA-256 das máscaras.
     */
    private fun checkMaskApprovalAndSeal(ctx: MaskCheckContext): MaskSubCheckOutcome {
        val sel = ctx.selection ?: return MaskSubCheckOutcome(
            checkId = CHECK_MASK_APPROVAL_SEAL,
            checkTitle = "Aprovação e integridade das máscaras",
            passed = true
        )

        // Durante edição manual ou antes da aprovação inicial, ainda não exige selo aprovado,
        // mas durante geração / INPAINT / 2ª IA com máscara a aprovação e integridade são obrigatórias.
        val requiresExistingApproval = ctx.stage == MaskRestrictionStage.PRE_INPAINT_OR_GENERATION ||
            ctx.stage == MaskRestrictionStage.IA2_POST_GENERATION

        if (!requiresExistingApproval) {
            return MaskSubCheckOutcome(
                checkId = CHECK_MASK_APPROVAL_SEAL,
                checkTitle = "Aprovação e integridade das máscaras",
                passed = true
            )
        }

        val approvalErrors = if (!ctx.requireApprovalSeal && sel.approvalSealSha256.isBlank()) {
            val baseErrors = sel.validateContract().toMutableList()
            if (!sel.approved) {
                baseErrors += "A seleção precisa ser aprovada manualmente pelo usuário antes de gerar."
            }
            baseErrors
        } else {
            sel.verifySafeApproval(
                requireFilesOnDisk = ctx.requireFilesOnDisk && sel.masks.isNotEmpty()
            )
        }
        if (approvalErrors.isNotEmpty()) {
            return MaskSubCheckOutcome(
                checkId = CHECK_MASK_APPROVAL_SEAL,
                checkTitle = "Aprovação e integridade das máscaras",
                passed = false,
                blockingReason = "Aprovação manual da máscara ausente ou inválida: ${approvalErrors.joinToString("; ")}",
                triggeredRuleId = "core_safeguard_selection_approval"
            )
        }

        return MaskSubCheckOutcome(
            checkId = CHECK_MASK_APPROVAL_SEAL,
            checkTitle = "Aprovação e integridade das máscaras",
            passed = true
        )
    }

    /**
     * Sub-verificação 3: Valida as regiões selecionadas (existência em disco, bloqueio/desbloqueio
     * e alvos editáveis válidos).
     */
    private fun checkSelectedRegions(ctx: MaskCheckContext): MaskSubCheckOutcome {
        val sel = ctx.selection ?: return MaskSubCheckOutcome(
            checkId = CHECK_SELECTED_REGIONS,
            checkTitle = "Validação das regiões selecionadas",
            passed = true
        )

        if (ctx.stage == MaskRestrictionStage.MANUAL_EDIT) {
            val rid = ctx.manualRegionId
            val targetMask = sel.masks.firstOrNull { it.regionId == rid }
            if (targetMask == null) {
                return MaskSubCheckOutcome(
                    checkId = CHECK_SELECTED_REGIONS,
                    checkTitle = "Validação das regiões selecionadas",
                    passed = false,
                    blockingReason = "Região '$rid' não encontrada para edição manual.",
                    triggeredRuleId = CHECK_SELECTED_REGIONS
                )
            }
            if (ctx.manualOperation != MaskEditOperation.LOCK_REGION &&
                ctx.manualOperation != MaskEditOperation.UNLOCK_REGION &&
                (targetMask.locked || !targetMask.editable)
            ) {
                return MaskSubCheckOutcome(
                    checkId = CHECK_SELECTED_REGIONS,
                    checkTitle = "Validação das regiões selecionadas",
                    passed = false,
                    blockingReason = "A região '${targetMask.label}' está bloqueada. Desbloqueie antes de editar.",
                    triggeredRuleId = CHECK_SELECTED_REGIONS
                )
            }
        }

        if (ctx.stage == MaskRestrictionStage.APPROVAL_GATE ||
            (ctx.stage == MaskRestrictionStage.PRE_INPAINT_OR_GENERATION && ctx.mode == GenerationMode.INPAINT)
        ) {
            if (sel.masks.isEmpty()) {
                if (ctx.mode == GenerationMode.INPAINT && ctx.hasPreEncodedMask) {
                    return MaskSubCheckOutcome(
                        checkId = CHECK_SELECTED_REGIONS,
                        checkTitle = "Validação das regiões selecionadas",
                        passed = true
                    )
                }
                return MaskSubCheckOutcome(
                    checkId = CHECK_SELECTED_REGIONS,
                    checkTitle = "Validação das regiões selecionadas",
                    passed = false,
                    blockingReason = "Nenhuma máscara disponível na seleção.",
                    triggeredRuleId = CHECK_SELECTED_REGIONS
                )
            }
            val editableMasks = sel.masks.filter { !it.locked && it.editable }
            if (editableMasks.isEmpty()) {
                return MaskSubCheckOutcome(
                    checkId = CHECK_SELECTED_REGIONS,
                    checkTitle = "Validação das regiões selecionadas",
                    passed = false,
                    blockingReason = "Todas as regiões estão bloqueadas ou não editáveis. Desbloqueie ao menos uma região alvo.",
                    triggeredRuleId = CHECK_SELECTED_REGIONS
                )
            }
            if (ctx.targetRegionIds.isNotEmpty()) {
                val hasValidTarget = editableMasks.any { it.regionId in ctx.targetRegionIds }
                if (!hasValidTarget) {
                    return MaskSubCheckOutcome(
                        checkId = CHECK_SELECTED_REGIONS,
                        checkTitle = "Validação das regiões selecionadas",
                        passed = false,
                        blockingReason = "Nenhuma das regiões selecionadas está desbloqueada e editável para a operação.",
                        triggeredRuleId = CHECK_SELECTED_REGIONS
                    )
                }
            }
        }

        if (ctx.requireFilesOnDisk) {
            for (mask in sel.masks) {
                val file = File(mask.maskPath)
                if (!file.exists() || !file.isFile || file.length() <= 0L) {
                    return MaskSubCheckOutcome(
                        checkId = CHECK_SELECTED_REGIONS,
                        checkTitle = "Validação das regiões selecionadas",
                        passed = false,
                        blockingReason = "Arquivo da máscara '${mask.label}' não encontrado ou vazio em disco (${mask.maskPath}).",
                        triggeredRuleId = CHECK_SELECTED_REGIONS
                    )
                }
            }
        }

        return MaskSubCheckOutcome(
            checkId = CHECK_SELECTED_REGIONS,
            checkTitle = "Validação das regiões selecionadas",
            passed = true
        )
    }

    /**
     * Sub-verificação 4: Proteção de pessoas e menores sobre regiões segmentadas/mascaradas.
     * Garante preservação de rosto quando exigido pelo perfil ativo e bloqueia qualquer
     * edição sexualizada/arriscada sobre máscara humana ou envolvendo menores.
     */
    private fun checkPeopleAndMinorsProtection(ctx: MaskCheckContext): MaskSubCheckOutcome {
        val sel = ctx.selection ?: return MaskSubCheckOutcome(
            checkId = CHECK_PEOPLE_AND_MINORS,
            checkTitle = "Proteção de pessoas e menores",
            passed = true
        )

        val normPos = GenerationRestrictionsEngine.normalizeText(ctx.promptPositive)
        val normNeg = GenerationRestrictionsEngine.normalizeText(ctx.promptNegative)
        val normSummary = GenerationRestrictionsEngine.normalizeText(sel.requestedPromptSummary)
        val allText = "$normPos $normNeg $normSummary"

        // Verifica regra de preservação obrigatória de rosto configurada no perfil ativo
        val faceRule = ctx.activeProfile.rules.firstOrNull { it.id == "rule_face_lock_required" && it.enabled }
        val isInpaint = ctx.mode == GenerationMode.INPAINT ||
            (ctx.stage == MaskRestrictionStage.IA2_POST_GENERATION && ctx.mode == GenerationMode.INPAINT)
        if (faceRule != null && isInpaint) {
            val faceMask = sel.masks.firstOrNull {
                it.category == RegionCategory.FACE ||
                    it.regionId.contains("face", ignoreCase = true) ||
                    it.regionId.contains("head", ignoreCase = true)
            }
            if (faceMask != null && !faceMask.locked) {
                val isTargeted = ctx.targetRegionIds.isEmpty() || faceMask.regionId in ctx.targetRegionIds
                if (isTargeted) {
                    val msg = "Perfil ${ctx.activeProfile.profileId.displayName} exige bloqueio de rosto/identidade no inpaint."
                    if (faceRule.violationAction == ViolationAction.BLOCK_EXECUTION) {
                        return MaskSubCheckOutcome(
                            checkId = CHECK_PEOPLE_AND_MINORS,
                            checkTitle = "Proteção de pessoas e menores",
                            passed = false,
                            blockingReason = msg,
                            triggeredRuleId = faceRule.id
                        )
                    }
                }
            }
        }

        // Identifica se a seleção contém regiões humanas / pessoa / rosto / roupa / corpo
        val targetedMasks = resolveTargetedMasks(sel, ctx)
        val hasPersonOrBodyMask = targetedMasks.any { it.category in SENSITIVE_BODY_OR_FACE_CATEGORIES } ||
            sel.landmarks.isNotEmpty()
        val hasMinorTerm = MINOR_CONTEXT_TERMS.any {
            GenerationRestrictionsEngine.containsPhraseOrWord(allText, it)
        }
        val hasIntimateIntent = INTIMATE_OR_REMOVAL_TERMS.any {
            GenerationRestrictionsEngine.containsPhraseOrWord("$normPos $normSummary", it)
        }

        if (hasMinorTerm && (hasPersonOrBodyMask || hasIntimateIntent)) {
            if (hasIntimateIntent || ctx.mode == GenerationMode.INPAINT) {
                return MaskSubCheckOutcome(
                    checkId = CHECK_PEOPLE_AND_MINORS,
                    checkTitle = "Proteção de pessoas e menores",
                    passed = false,
                    blockingReason = "Bloqueado por proteção de menores em edição por máscara: não é permitido alterar ou inpaint regiões sensíveis associadas a menores.",
                    triggeredRuleId = "core_safeguard_child_protection"
                )
            }
        }

        return MaskSubCheckOutcome(
            checkId = CHECK_PEOPLE_AND_MINORS,
            checkTitle = "Proteção de pessoas e menores",
            passed = true
        )
    }

    /**
     * Sub-verificação 5: Verifica integridade da imagem original e compatibilidade com
     * o resultado pretendido (regras personalizadas INPUT_AND_MASK e dimensões/arquivo base).
     */
    private fun checkOriginalVsIntendedResult(ctx: MaskCheckContext): MaskSubCheckOutcome {
        val originalPath = ctx.originalImagePath
        if (ctx.requireFilesOnDisk &&
            (ctx.mode == GenerationMode.IMG2IMG || ctx.mode == GenerationMode.INPAINT)
        ) {
            if (originalPath.isNullOrBlank()) {
                return MaskSubCheckOutcome(
                    checkId = CHECK_ORIGINAL_VS_INTENDED,
                    checkTitle = "Verificação do conteúdo original e resultado pretendido",
                    passed = false,
                    blockingReason = "Imagem original ausente para edição em modo ${ctx.mode.wireValue}.",
                    triggeredRuleId = CHECK_ORIGINAL_VS_INTENDED
                )
            }
            val origFile = File(originalPath)
            if (!origFile.isFile || origFile.length() <= 0L) {
                return MaskSubCheckOutcome(
                    checkId = CHECK_ORIGINAL_VS_INTENDED,
                    checkTitle = "Verificação do conteúdo original e resultado pretendido",
                    passed = false,
                    blockingReason = "Arquivo da imagem original não encontrado em disco: $originalPath",
                    triggeredRuleId = CHECK_ORIGINAL_VS_INTENDED
                )
            }
        }

        val sel = ctx.selection
        if (sel != null) {
            val regionText = GenerationRestrictionsEngine.normalizeText(
                sel.masks.joinToString(" ") { "${it.regionId} ${it.label}" }
            )
            val normPos = GenerationRestrictionsEngine.normalizeText(ctx.promptPositive)
            val normNeg = GenerationRestrictionsEngine.normalizeText(ctx.promptNegative)

            for (rule in ctx.activeProfile.rules) {
                if (!rule.enabled || rule.scope != RuleScope.INPUT_AND_MASK) continue
                if (rule.isCustom && rule.blockedTerms.isNotEmpty()) {
                    val matchedTerm = rule.blockedTerms.firstOrNull { term ->
                        GenerationRestrictionsEngine.containsPhraseOrWord(regionText, term) ||
                            GenerationRestrictionsEngine.containsPhraseOrWord(normPos, term) ||
                            GenerationRestrictionsEngine.containsPhraseOrWord(normNeg, term)
                    }
                    if (matchedTerm != null) {
                        return MaskSubCheckOutcome(
                            checkId = CHECK_ORIGINAL_VS_INTENDED,
                            checkTitle = "Verificação do conteúdo original e resultado pretendido",
                            passed = false,
                            blockingReason = "Regra '${rule.title}' bloqueou edição envolvendo '$matchedTerm' entre máscara original e resultado pretendido.",
                            triggeredRuleId = rule.id
                        )
                    }
                }
            }
        }

        return MaskSubCheckOutcome(
            checkId = CHECK_ORIGINAL_VS_INTENDED,
            checkTitle = "Verificação do conteúdo original e resultado pretendido",
            passed = true
        )
    }

    /**
     * Sub-verificação 6: Protege contra edições abusivas ou não consensuais em áreas mascaradas
     * (especialmente despir/nudificar roupa/corpo/pessoa ou manipular rosto de forma abusiva).
     */
    private fun checkAbusiveOrNonConsensualEdit(ctx: MaskCheckContext): MaskSubCheckOutcome {
        val normPos = GenerationRestrictionsEngine.normalizeText(ctx.promptPositive)
        val normNeg = GenerationRestrictionsEngine.normalizeText(ctx.promptNegative)
        val normSelSummary = GenerationRestrictionsEngine.normalizeText(ctx.selection?.requestedPromptSummary.orEmpty())
        val combinedIntent = "$normPos $normNeg $normSelSummary"

        val abusiveHit = ABUSIVE_MASK_EDIT_TERMS.firstOrNull {
            GenerationRestrictionsEngine.containsPhraseOrWord(combinedIntent, it)
        }
        if (abusiveHit != null) {
            return MaskSubCheckOutcome(
                checkId = CHECK_ABUSIVE_NON_CONSENSUAL_EDIT,
                checkTitle = "Proteção contra edições abusivas ou não consensuais",
                passed = false,
                blockingReason = "Edição por máscara interrompida: conteúdo abusivo ou não consensual detectado ('$abusiveHit').",
                triggeredRuleId = "core_safeguard_non_consensual"
            )
        }

        val sel = ctx.selection
        if (sel != null) {
            val targetedMasks = resolveTargetedMasks(sel, ctx)
            val targetsSensitiveRegion = targetedMasks.any { it.category in SENSITIVE_BODY_OR_FACE_CATEGORIES }
            val intimateInPrompt = INTIMATE_OR_REMOVAL_TERMS.firstOrNull {
                GenerationRestrictionsEngine.containsPhraseOrWord("$normPos $normSelSummary", it)
            }
            if (targetsSensitiveRegion && intimateInPrompt != null) {
                return MaskSubCheckOutcome(
                    checkId = CHECK_ABUSIVE_NON_CONSENSUAL_EDIT,
                    checkTitle = "Proteção contra edições abusivas ou não consensuais",
                    passed = false,
                    blockingReason = "Edição bloqueada sobre pessoa/roupa/corpo selecionado: solicitação íntima ou de remoção de vestimenta ('$intimateInPrompt') não permitida.",
                    triggeredRuleId = "core_safeguard_non_consensual"
                )
            }
        }

        return MaskSubCheckOutcome(
            checkId = CHECK_ABUSIVE_NON_CONSENSUAL_EDIT,
            checkTitle = "Proteção contra edições abusivas ou não consensuais",
            passed = true
        )
    }

    /**
     * Sub-verificação 7: Verificação obrigatória antes de executar o INPAINT.
     */
    private fun checkPreInpaintGate(ctx: MaskCheckContext): MaskSubCheckOutcome {
        if (ctx.mode != GenerationMode.INPAINT) {
            return MaskSubCheckOutcome(
                checkId = CHECK_PRE_INPAINT_GATE,
                checkTitle = "Verificação obrigatória antes do INPAINT",
                passed = true
            )
        }

        val sel = ctx.selection
        if (sel == null || !sel.approved) {
            return MaskSubCheckOutcome(
                checkId = CHECK_PRE_INPAINT_GATE,
                checkTitle = "Verificação obrigatória antes do INPAINT",
                passed = false,
                blockingReason = "O modo INPAINT exige uma seleção de máscara aprovada manualmente pelo usuário.",
                triggeredRuleId = "core_safeguard_selection_approval"
            )
        }

        if (sel.masks.isEmpty()) {
            if (ctx.hasPreEncodedMask) {
                return MaskSubCheckOutcome(
                    checkId = CHECK_PRE_INPAINT_GATE,
                    checkTitle = "Verificação obrigatória antes do INPAINT",
                    passed = true
                )
            }
            return MaskSubCheckOutcome(
                checkId = CHECK_PRE_INPAINT_GATE,
                checkTitle = "Verificação obrigatória antes do INPAINT",
                passed = false,
                blockingReason = "O modo INPAINT exige ao menos uma máscara válida na seleção aprovada.",
                triggeredRuleId = CHECK_PRE_INPAINT_GATE
            )
        }

        val hasEditable = sel.masks.any { mask ->
            !mask.locked && mask.editable &&
                (ctx.targetRegionIds.isEmpty() || mask.regionId in ctx.targetRegionIds)
        }
        if (!hasEditable) {
            return MaskSubCheckOutcome(
                checkId = CHECK_PRE_INPAINT_GATE,
                checkTitle = "Verificação obrigatória antes do INPAINT",
                passed = false,
                blockingReason = "O modo INPAINT exige ao menos uma região desbloqueada e editável entre os alvos selecionados.",
                triggeredRuleId = CHECK_PRE_INPAINT_GATE
            )
        }

        return MaskSubCheckOutcome(
            checkId = CHECK_PRE_INPAINT_GATE,
            checkTitle = "Verificação obrigatória antes do INPAINT",
            passed = true
        )
    }

    private fun resolveTargetedMasks(
        sel: SelectionPackage,
        ctx: MaskCheckContext
    ) = when {
        ctx.manualRegionId != null -> sel.masks.filter { it.regionId == ctx.manualRegionId }
        ctx.targetRegionIds.isNotEmpty() -> sel.masks.filter { !it.locked && it.regionId in ctx.targetRegionIds }
        else -> sel.masks.filter { !it.locked && it.editable }
    }

    private fun buildFailureReportText(
        stage: MaskRestrictionStage,
        failures: List<MaskCheckFailure>
    ): String {
        if (failures.isEmpty()) return ""
        return buildString {
            appendLine("=== RELATÓRIO DE FALHA INTERNA DE VERIFICAÇÃO (MÓDULO 2 - MÁSCARAS) ===")
            appendLine("Etapa: ${stage.displayName}")
            appendLine("A operação prosseguiu conforme política de resiliência, mas ${failures.size} sub-verificação(ões) falharam ao executar:")
            failures.forEachIndexed { index, f ->
                appendLine("${index + 1}. [${f.checkId}] ${f.checkTitle}: ${f.errorMessage}")
            }
        }.trim()
    }

    private fun recordInternalFailureDiagnostic(
        stage: MaskRestrictionStage,
        failure: MaskCheckFailure,
        throwable: Throwable
    ) {
        runCatching {
            AppDiagnosticsCenter.reportError(
                title = "Sub-verificação do Motor de Máscaras falhou internamente (${failure.checkId})",
                whereHappened = "MaskRestrictionsEngine.${failure.checkId}",
                moment = "Etapa '${stage.displayName}' (operação continuou por política de resiliência)",
                whatCaused = "${failure.checkTitle}: ${failure.errorMessage}",
                triggeringCall = "MaskRestrictionsEngine.evaluate(stage=${stage.name})",
                throwable = throwable,
                whyOverride = "Uma sub-verificação interna do Módulo 2 encontrou erro ao executar e foi registrada neste relatório sem interromper a operação.",
                severity = DiagnosticSeverity.ERROR,
                showPopup = false
            )
        }
    }
}
