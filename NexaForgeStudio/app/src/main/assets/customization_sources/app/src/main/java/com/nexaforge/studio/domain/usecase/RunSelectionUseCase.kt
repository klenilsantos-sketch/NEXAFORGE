package com.nexaforge.studio.domain.usecase

import com.nexaforge.studio.domain.model.ProjectRecord
import com.nexaforge.studio.domain.model.SelectionPackage
import com.nexaforge.studio.engine.orchestration.EngineResourceManager
import com.nexaforge.studio.engine.segmentation.SegmentationRepository

class RunSelectionUseCase(
    private val resourceManager: EngineResourceManager,
    private val segmentationRepository: SegmentationRepository
) {
    suspend fun execute(
        project: ProjectRecord,
        promptHint: String = ""
    ): Result<SelectionPackage> = runCatching {
        resourceManager.withHeavyEngine(
            engineId = ENGINE_ID,
            onUnload = { segmentationRepository.unloadEngine() }
        ) {
            segmentationRepository.runInitialSelection(project, promptHint = promptHint)
        }
    }

    suspend fun approve(
        project: ProjectRecord,
        selectionPackage: SelectionPackage
    ): SelectionPackage {
        return segmentationRepository.approveSelection(project, selectionPackage)
    }

    companion object {
        const val ENGINE_ID = "segmentation_ia1"
    }
}
