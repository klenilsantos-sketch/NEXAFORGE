package com.nexaforge.studio.domain.usecase

import com.nexaforge.studio.domain.model.BackendParameterLimits
import com.nexaforge.studio.domain.model.GenerationProgress
import com.nexaforge.studio.domain.model.GenerationRequest
import com.nexaforge.studio.domain.model.GenerationResult
import com.nexaforge.studio.engine.core.MotorCentralGeracaoEdicao
import com.nexaforge.studio.engine.generation.ImageGenerationEngine
import com.nexaforge.studio.engine.orchestration.AiPipelineCoordinator
import java.io.File

/**
 * Caso de uso oficial de geração de imagem (Manual 2 Seções 3, 11, 14, 15 e 16).
 * Delega obrigatoriamente para [MotorCentralGeracaoEdicao], garantindo que toda execução
 * passe pelo mecanismo interno de restrições, validação de aprovação de máscara e controle de memória.
 */
class GenerateImageUseCase(
    private val coordinator: AiPipelineCoordinator,
    private val generator: ImageGenerationEngine,
    private val motorCentral: MotorCentralGeracaoEdicao = MotorCentralGeracaoEdicao(
        restrictionsRootDir = File(
            System.getProperty("java.io.tmpdir") ?: ".",
            "nexaforge_central_restrictions"
        ),
        coordinator = coordinator,
        generator = generator
    )
) {
    suspend fun execute(
        input: GenerationRequest,
        onProgress: (GenerationProgress) -> Unit = {}
    ): GenerationResult = motorCentral.executeGeneration(input, onProgress)

    suspend fun inspectBackendLimits(): BackendParameterLimits =
        motorCentral.inspectBackendLimits()

    suspend fun releaseGenerator() {
        motorCentral.unloadEngine()
    }
}
