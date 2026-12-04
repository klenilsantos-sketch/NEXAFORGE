package com.nexaforge.studio.engine.orchestration

import com.nexaforge.studio.core.diagnostics.AppDiagnosticsCenter
import com.nexaforge.studio.core.diagnostics.DiagnosticSeverity
import com.nexaforge.studio.domain.model.GenerationMode
import com.nexaforge.studio.domain.model.SelectionPackage
import com.nexaforge.studio.engine.core.EditableRestrictionRule
import com.nexaforge.studio.engine.core.RestrictionProfileId
import com.nexaforge.studio.engine.core.RestrictionProfileState
import com.nexaforge.studio.engine.core.RuleScope
import com.nexaforge.studio.engine.core.ViolationAction
import com.nexaforge.studio.engine.core.WorkspaceRulesPolicy
import com.nexaforge.studio.engine.restrictions.MaskRestrictionStage
import com.nexaforge.studio.engine.restrictions.MaskRestrictionsEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AiPipelineStage {
    IDLE,
    SEGMENTING_IA1,
    REFINING_IA2,
    GENERATING,
    ERROR
}

/**
 * Para que serve: Coordenador central do pipeline de IA.
 * - Controla a sequência obrigatória: IA 1 / IA 2 -> aprovação explícita -> Geração.
 * - Delega TODA validação de máscaras/seleções exclusivamente para o Módulo 2 ([MaskRestrictionsEngine]).
 * - Garante exclusividade de memória via `EngineResourceManager` antes de iniciar geração pesada.
 */
class AiPipelineCoordinator(
    private val resourceManager: EngineResourceManager,
    private val maskRestrictionsEngine: MaskRestrictionsEngine = MaskRestrictionsEngine()
) {
    private val _stage = MutableStateFlow(AiPipelineStage.IDLE)
    val stage: StateFlow<AiPipelineStage> = _stage.asStateFlow()

    /**
     * Para que serve: valida seleção e máscaras antes da geração consultando exclusivamente o Módulo 2.
     * Em caso de falha interna do módulo de segurança, registra o erro no relatório e permite prosseguir.
     */
    fun assertSelectionApprovedForGeneration(
        selection: SelectionPackage?,
        mode: GenerationMode,
        activeProfile: RestrictionProfileState = defaultFamiliarProfileState(),
        workspacePolicy: WorkspaceRulesPolicy = WorkspaceRulesPolicy(
            activeProfileId = activeProfile.profileId,
            requireExifOrientationFix = false
        ),
        promptPositive: String = "",
        promptNegative: String = "",
        targetRegionIds: Set<String> = emptySet(),
        hasPreEncodedMask: Boolean = false,
        requireFilesOnDisk: Boolean = selection?.masks?.isNotEmpty() == true,
        requireApprovalSeal: Boolean = true
    ) {
        if (selection == null && mode != GenerationMode.INPAINT) {
            return
        }
        val eval = try {
            maskRestrictionsEngine.evaluate(
                stage = MaskRestrictionStage.PRE_INPAINT_OR_GENERATION,
                mode = mode,
                selection = selection,
                originalImagePath = selection?.originalImagePath,
                promptPositive = promptPositive,
                promptNegative = promptNegative,
                targetRegionIds = targetRegionIds,
                activeProfile = activeProfile,
                workspacePolicy = workspacePolicy,
                requireFilesOnDisk = requireFilesOnDisk,
                hasPreEncodedMask = hasPreEncodedMask,
                requireApprovalSeal = requireApprovalSeal
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            AppDiagnosticsCenter.reportError(
                title = "Falha interna no Motor de Máscaras (Coordenador)",
                whereHappened = "AiPipelineCoordinator.assertSelectionApprovedForGeneration",
                moment = "Pré-validação de máscara para ${mode.wireValue}",
                whatCaused = t.message ?: t.javaClass.simpleName,
                triggeringCall = "AiPipelineCoordinator.assertSelectionApprovedForGeneration(mode=${mode.wireValue})",
                throwable = t,
                whyOverride = "O módulo de máscaras falhou ao executar e foi registrado no relatório sem bloquear a operação.",
                severity = DiagnosticSeverity.ERROR,
                showPopup = false
            )
            return
        }
        require(eval.allowed) {
            eval.blockingReason ?: "Validação de seleção/máscara recusada pelo Módulo 2."
        }
    }

    private fun defaultFamiliarProfileState(): RestrictionProfileState {
        return RestrictionProfileState(
            profileId = RestrictionProfileId.FAMILIAR,
            rules = listOf(
                EditableRestrictionRule(
                    id = "rule_face_lock_required",
                    title = "Preservação obrigatória de rosto detectado",
                    description = "Exige máscara facial bloqueada em inpaint.",
                    scope = RuleScope.INPUT_AND_MASK,
                    violationAction = ViolationAction.BLOCK_EXECUTION,
                    enabled = false
                )
            )
        )
    }

    suspend fun <T> withGenerationLock(
        onUnload: suspend () -> Unit = {},
        block: suspend () -> T
    ): T {
        return resourceManager.withHeavyEngine(
            engineId = ENGINE_ID_GENERATION,
            onUnload = onUnload
        ) {
            _stage.value = AiPipelineStage.GENERATING
            try {
                block()
            } finally {
                if (_stage.value == AiPipelineStage.GENERATING) {
                    _stage.value = AiPipelineStage.IDLE
                }
            }
        }
    }

    suspend fun releaseGenerationEngine() {
        resourceManager.releaseEngine(ENGINE_ID_GENERATION)
        _stage.value = AiPipelineStage.IDLE
    }

    fun markStage(stage: AiPipelineStage) {
        _stage.value = stage
    }

    companion object {
        const val ENGINE_ID_GENERATION = "generation_sd15_mnn"
    }
}
