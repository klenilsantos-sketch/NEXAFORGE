package com.nexaforge.studio.engine.orchestration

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
 * Coordenador central do pipeline de IA (Manual 2 Seções 3, 10, 15 e 16).
 * - Controla a sequência obrigatória: IA 1 / IA 2 -> aprovação explícita -> Geração.
 * - Delega TODA validação de máscaras/seleções para o Módulo 2 ([MaskRestrictionsEngine]).
 * - Garante exclusividade de memória via `EngineResourceManager` antes de iniciar geração pesada.
 */
class AiPipelineCoordinator(
    private val resourceManager: EngineResourceManager,
    private val maskRestrictionsEngine: MaskRestrictionsEngine = MaskRestrictionsEngine()
) {
    private val _stage = MutableStateFlow(AiPipelineStage.IDLE)
    val stage: StateFlow<AiPipelineStage> = _stage.asStateFlow()

    /**
     * Valida a seleção/máscara antes da geração consultando exclusivamente o Módulo 2 ([MaskRestrictionsEngine]).
     * Mantém os parâmetros extras opcionais para compatibilidade com chamadas legadas e completas.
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
        targetRegionIds: Set<String> = emptySet()
    ) {
        if (selection == null && mode != GenerationMode.INPAINT) {
            return
        }
        val eval = maskRestrictionsEngine.evaluate(
            stage = MaskRestrictionStage.PRE_INPAINT_OR_GENERATION,
            mode = mode,
            selection = selection,
            originalImagePath = selection?.originalImagePath,
            promptPositive = promptPositive,
            promptNegative = promptNegative,
            targetRegionIds = targetRegionIds,
            activeProfile = activeProfile,
            workspacePolicy = workspacePolicy,
            requireFilesOnDisk = selection?.masks?.isNotEmpty() == true
        )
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
