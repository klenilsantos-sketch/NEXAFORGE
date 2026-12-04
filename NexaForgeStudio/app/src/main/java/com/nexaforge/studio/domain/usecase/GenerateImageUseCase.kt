package com.nexaforge.studio.domain.usecase

import com.nexaforge.studio.domain.model.BackendParameterLimits
import com.nexaforge.studio.domain.model.GenerationProgress
import com.nexaforge.studio.domain.model.GenerationRequest
import com.nexaforge.studio.domain.model.GenerationResult
import com.nexaforge.studio.engine.generation.ImageGenerationEngine
import com.nexaforge.studio.engine.orchestration.AiPipelineCoordinator
import com.nexaforge.studio.restrictions.RestrictionsManager
import kotlinx.coroutines.CancellationException

/**
 * Caso de uso oficial de geração de imagem (Manual 2 Seções 3, 11, 14, 15 e 16).
 *
 * Responsável por:
 * 1) Exigir aprovação explícita da seleção quando houver seleção (`selection.approved == true`).
 * 2) Avaliar regras de restrição e salvaguardas imutáveis (prompt, entrada/máscara e parâmetros).
 * 3) Inspecionar capacidades reais do backend ativo e validar parâmetros contra `BackendParameterLimits`.
 * 4) Adquirir trava exclusiva de motor pesado no `AiPipelineCoordinator` (descarregando IA 1 / IA 2).
 * 5) Executar o motor, encaminhar progresso e respeitar cancelamento.
 */
class GenerateImageUseCase(
    private val coordinator: AiPipelineCoordinator,
    private val generator: ImageGenerationEngine,
    private val restrictionsManager: RestrictionsManager? = null
) {
    suspend fun execute(
        input: GenerationRequest,
        onProgress: (GenerationProgress) -> Unit = {}
    ): GenerationResult {
        coordinator.assertSelectionApprovedForGeneration(input.selection, input.mode)

        val restrictionEval = restrictionsManager?.evaluateGenerationRequest(input)
        if (restrictionEval != null && !restrictionEval.allowed) {
            return GenerationResult(
                success = false,
                usedSeed = input.seed,
                errorMessage = restrictionEval.blockingReason
                    ?: "Execução bloqueada pelo perfil de restrições ${restrictionEval.profileId.displayName}."
            )
        }

        val capabilities = generator.inspectCapabilities()
        if (!capabilities.canGenerateNow) {
            val missing = capabilities.missingRequirements.joinToString("; ")
            return GenerationResult(
                success = false,
                usedSeed = input.seed,
                errorMessage = if (missing.isNotBlank()) {
                    "Backend indisponível: $missing"
                } else {
                    "Nenhum modelo SD 1.5 MNN válido instalado."
                }
            )
        }

        val limits = BackendParameterLimits.fromCapabilities(capabilities)
        val validationError = limits.validateAgainstBackend(input)
        if (validationError != null) {
            return GenerationResult(
                success = false,
                usedSeed = input.seed,
                errorMessage = validationError
            )
        }

        return coordinator.withGenerationLock(
            onUnload = { generator.unloadModel() }
        ) {
            try {
                generator.generate(input, onProgress)
            } catch (e: CancellationException) {
                generator.cancelActiveGeneration()
                throw e
            }
        }
    }

    suspend fun inspectBackendLimits(): BackendParameterLimits {
        val caps = generator.inspectCapabilities()
        return BackendParameterLimits.fromCapabilities(caps)
    }

    suspend fun releaseGenerator() {
        coordinator.releaseGenerationEngine()
    }
}
