package com.nexaforge.studio.domain.usecase

import com.nexaforge.studio.domain.model.ProjectRecord
import com.nexaforge.studio.domain.model.SelectionPackage
import com.nexaforge.studio.engine.orchestration.EngineResourceManager
import com.nexaforge.studio.engine.segmentation.MaskRefinementReport
import com.nexaforge.studio.engine.segmentation.SegmentationRepository

/**
 * Caso de uso da IA 2 (Refinamento de Máscaras).
 * Regra obrigatória do manual: este caso de uso NÃO possui dependência com motores de geração
 * e nunca inicia ou dispara geração de imagem.
 */
class RefineSelectionUseCase(
    private val resourceManager: EngineResourceManager,
    private val segmentationRepository: SegmentationRepository
) {
    suspend fun execute(
        project: ProjectRecord,
        currentPackage: SelectionPackage,
        options: com.nexaforge.studio.engine.segmentation.MaskRefinementOptions =
            com.nexaforge.studio.engine.segmentation.MaskRefinementOptions()
    ): Result<MaskRefinementReport> = runCatching {
        resourceManager.withHeavyEngine(
            engineId = ENGINE_ID,
            onUnload = { segmentationRepository.unloadRefiner() }
        ) {
            segmentationRepository.refineSelectionWithIa2(project, currentPackage, options)
        }
    }

    suspend fun acceptRefined(
        project: ProjectRecord,
        refinedPackage: SelectionPackage
    ): SelectionPackage {
        return segmentationRepository.approveSelection(project, refinedPackage)
    }

    suspend fun rejectAndRestore(
        project: ProjectRecord,
        previousPackage: SelectionPackage
    ): SelectionPackage {
        return segmentationRepository.restoreSelectionSnapshot(project, previousPackage)
    }

    companion object {
        const val ENGINE_ID = "refinement_ia2"
        const val GENERATOR_FORBIDDEN = true
    }
}
