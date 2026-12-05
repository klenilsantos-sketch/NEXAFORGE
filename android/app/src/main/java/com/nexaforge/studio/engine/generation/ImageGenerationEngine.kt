package com.nexaforge.studio.engine.generation

import com.nexaforge.studio.domain.model.BackendRuntimeState
import com.nexaforge.studio.domain.model.EngineCapabilities
import com.nexaforge.studio.domain.model.GenerationProgress
import com.nexaforge.studio.domain.model.GenerationRequest
import com.nexaforge.studio.domain.model.GenerationResult
import com.nexaforge.studio.domain.model.LoadResult
import kotlinx.coroutines.flow.StateFlow

/**
 * Contrato único do motor de geração local do NexaForge Studio.
 * Desacopla a UI e os casos de uso do backend MNN/LocalDream.
 */
interface ImageGenerationEngine {
    val backendState: StateFlow<BackendRuntimeState>

    suspend fun inspectCapabilities(): EngineCapabilities

    suspend fun loadModel(modelId: String): LoadResult

    suspend fun unloadModel()

    suspend fun generate(
        request: GenerationRequest,
        onProgress: (GenerationProgress) -> Unit
    ): GenerationResult

    fun cancelActiveGeneration()
}
