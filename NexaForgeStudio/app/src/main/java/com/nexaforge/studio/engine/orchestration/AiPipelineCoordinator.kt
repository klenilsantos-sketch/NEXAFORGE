package com.nexaforge.studio.engine.orchestration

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
 * - Controla o estágio atual e garante exclusividade de memória via `EngineResourceManager`
 *   antes de iniciar geração pesada.
 */
class AiPipelineCoordinator(
    private val resourceManager: EngineResourceManager
) {
    private val _stage = MutableStateFlow(AiPipelineStage.IDLE)
    val stage: StateFlow<AiPipelineStage> = _stage.asStateFlow()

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
