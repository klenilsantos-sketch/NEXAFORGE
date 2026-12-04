package com.nexaforge.studio.engine.orchestration

import com.nexaforge.studio.domain.model.GenerationMode
import com.nexaforge.studio.domain.model.SelectionPackage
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
 * - Garante exclusividade de memória via `EngineResourceManager` antes de iniciar geração pesada.
 */
class AiPipelineCoordinator(
    private val resourceManager: EngineResourceManager
) {
    private val _stage = MutableStateFlow(AiPipelineStage.IDLE)
    val stage: StateFlow<AiPipelineStage> = _stage.asStateFlow()

    fun assertSelectionApprovedForGeneration(
        selection: SelectionPackage?,
        mode: GenerationMode
    ) {
        if (selection != null) {
            val errors = selection.verifySafeApproval(
                requireFilesOnDisk = selection.masks.isNotEmpty()
            )
            require(errors.isEmpty()) {
                "Aprovação manual inválida ou ausente: ${errors.joinToString("; ")}"
            }
        }
        if (mode == GenerationMode.INPAINT) {
            require(selection != null && selection.approved) {
                "O modo inpaint exige uma seleção aprovada manualmente pelo usuário."
            }
            if (selection.masks.isNotEmpty()) {
                require(selection.masks.any { !it.locked && it.editable }) {
                    "O modo inpaint exige ao menos uma região desbloqueada e editável."
                }
            }
        }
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
