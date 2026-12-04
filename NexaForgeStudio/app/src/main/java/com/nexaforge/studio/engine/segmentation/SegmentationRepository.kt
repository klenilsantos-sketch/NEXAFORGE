package com.nexaforge.studio.engine.segmentation

import android.graphics.BitmapFactory
import com.nexaforge.studio.core.storage.PrivateImageStorage
import com.nexaforge.studio.data.repository.ProjectRepository
import com.nexaforge.studio.domain.model.MaskEdit
import com.nexaforge.studio.domain.model.MaskEditOperation
import com.nexaforge.studio.domain.model.ProjectRecord
import com.nexaforge.studio.domain.model.SelectionPackage
import com.nexaforge.studio.engine.core.RestrictionProfileId
import com.nexaforge.studio.engine.core.RestrictionProfileState
import com.nexaforge.studio.engine.core.WorkspaceRulesPolicy
import com.nexaforge.studio.engine.restrictions.MaskRestrictionsEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.coroutines.coroutineContext

class SegmentationRepository(
    private val segmentationEngine: SegmentationEngine,
    private val projectRepository: ProjectRepository,
    private val maskRefinementEngine: MaskRefinementEngine? = null,
    private val privateImageStorage: PrivateImageStorage? = null,
    private val maskRestrictionsEngine: MaskRestrictionsEngine = MaskRestrictionsEngine(),
    private val profileStateProvider: () -> RestrictionProfileState = {
        RestrictionProfileState(profileId = RestrictionProfileId.FAMILIAR, rules = emptyList())
    },
    private val workspacePolicyProvider: () -> WorkspaceRulesPolicy = {
        WorkspaceRulesPolicy(activeProfileId = RestrictionProfileId.FAMILIAR, requireExifOrientationFix = true)
    }
) {
    fun inspectCapabilities(): SegmentationCapabilityReport =
        segmentationEngine.inspectCapabilities()

    fun isExternalRefinerInstalled(): Boolean =
        maskRefinementEngine?.isExternalRefinerModelInstalled() ?: false

    suspend fun runInitialSelection(
        project: ProjectRecord,
        promptHint: String = ""
    ): SelectionPackage {
        val imagePath = project.originalImagePath
        require(!imagePath.isNullOrBlank()) {
            "Importe e salve uma imagem no Editor antes de executar a seleção IA 1."
        }

        val nextVersion = (project.approvedSelectionVersion + 1).coerceAtLeast(1)
        val selectionPackage = segmentationEngine.analyze(
            imagePath = imagePath,
            projectId = project.id,
            version = nextVersion,
            previous = null,
            promptHint = promptHint
        )

        val validationErrors = selectionPackage.validateContract()
        check(validationErrors.isEmpty()) {
            "Pacote de seleção inválido: ${validationErrors.joinToString("; ")}"
        }

        projectRepository.saveProject(
            project.copy(
                maskBundleJson = selectionPackage.toJsonString(),
                approvedSelectionVersion = selectionPackage.version,
                isSelectionApproved = false
            )
        )

        return selectionPackage
    }

    suspend fun toggleRegionLock(
        project: ProjectRecord,
        currentPackage: SelectionPackage,
        regionId: String
    ): SelectionPackage {
        val targetMask = currentPackage.masks.firstOrNull { it.regionId == regionId }
            ?: throw IllegalArgumentException("Região '$regionId' não encontrada.")
        val nextLocked = !targetMask.locked
        val edit = MaskEdit(
            editId = UUID.randomUUID().toString(),
            regionId = regionId,
            operation = if (nextLocked) MaskEditOperation.LOCK_REGION else MaskEditOperation.UNLOCK_REGION
        )
        val updated = currentPackage.copy(
            masks = currentPackage.masks.map { m ->
                if (m.regionId == regionId) m.copy(locked = nextLocked) else m
            },
            manualEdits = currentPackage.manualEdits + edit,
            version = currentPackage.version + 1,
            approved = false,
            approvedAtMillis = 0L,
            approvalSealSha256 = ""
        )
        persistPackageToProject(project, updated, approved = false)
        return updated
    }

    suspend fun applyManualEdit(
        project: ProjectRecord,
        currentPackage: SelectionPackage,
        regionId: String,
        operation: MaskEditOperation,
        strokes: List<BrushStrokePoint> = emptyList(),
        radiusPx: Float = 24f
    ): SelectionPackage = withContext(Dispatchers.Default) {
        coroutineContext.ensureActive()

        val storage = requireNotNull(privateImageStorage) {
            "PrivateImageStorage indisponível para salvar edição manual de máscara."
        }
        val targetMask = currentPackage.masks.firstOrNull { it.regionId == regionId }
            ?: throw IllegalArgumentException("Região '$regionId' não encontrada.")

        // Validação centralizada pelo Módulo 2 (Motor de Máscaras e suas Restrições)
        val editEval = maskRestrictionsEngine.evaluateBeforeManualEdit(
            selection = currentPackage,
            regionId = regionId,
            operation = operation,
            activeProfile = profileStateProvider(),
            workspacePolicy = workspacePolicyProvider(),
            promptPositive = currentPackage.requestedPromptSummary,
            requireFilesOnDisk = true
        )
        require(editEval.allowed) {
            editEval.blockingReason ?: "Edição manual bloqueada pelo Motor de Máscaras (Módulo 2)."
        }

        val maskFile = File(targetMask.maskPath)
        require(maskFile.exists() && maskFile.isFile) {
            "Arquivo de máscara não encontrado: ${targetMask.maskPath}"
        }

        val bmp = BitmapFactory.decodeFile(maskFile.absolutePath)
            ?: throw IOException("Falha ao carregar máscara para edição manual.")
        val w = bmp.width
        val h = bmp.height
        val alpha = BitmapMaskCodec.extractAlphaArray(bmp)
        bmp.recycle()

        coroutineContext.ensureActive()

        val editedAlpha = when (operation) {
            MaskEditOperation.BRUSH_ADD -> MaskOperations.applyBrushStrokes(alpha, w, h, strokes, radiusPx, isAdd = true)
            MaskEditOperation.ERASE_SUBTRACT -> MaskOperations.applyBrushStrokes(alpha, w, h, strokes, radiusPx, isAdd = false)
            MaskEditOperation.EXPAND -> MaskOperations.expandMask(alpha, w, h, radiusPx.toInt().coerceIn(2, 10))
            MaskEditOperation.CONTRACT -> MaskOperations.contractMask(alpha, w, h, radiusPx.toInt().coerceIn(2, 10))
            MaskEditOperation.SMOOTH -> MaskOperations.smoothMask(alpha, w, h, radiusPx.toInt().coerceIn(1, 5))
            MaskEditOperation.INVERT -> MaskOperations.invertMask(alpha)
            MaskEditOperation.LOCK_REGION,
            MaskEditOperation.UNLOCK_REGION -> alpha
        }

        val nextVersion = currentPackage.version + 1
        val savedFile = BitmapMaskCodec.saveAlphaMaskPng(
            privateImageStorage = storage,
            projectId = currentPackage.projectId,
            folder = "masks_v$nextVersion",
            fileName = "mask_manual_${targetMask.regionId}.png",
            alpha = editedAlpha,
            width = w,
            height = h
        )

        val newCoverage = MaskOperations.computeCoverageFraction(editedAlpha)
        val editRecord = MaskEdit(
            editId = UUID.randomUUID().toString(),
            regionId = regionId,
            operation = operation,
            radiusPx = radiusPx
        )

        val updated = currentPackage.copy(
            masks = currentPackage.masks.map { m ->
                if (m.regionId == regionId) {
                    m.copy(maskPath = savedFile.absolutePath, coverageFraction = newCoverage)
                } else {
                    m
                }
            },
            manualEdits = currentPackage.manualEdits + editRecord,
            version = nextVersion,
            approved = false,
            approvedAtMillis = 0L,
            approvalSealSha256 = ""
        )

        val errors = updated.validateContract()
        check(errors.isEmpty()) { "Pacote inválido após edição manual: ${errors.joinToString("; ")}" }

        persistPackageToProject(project, updated, approved = false)
        updated
    }

    suspend fun refineSelectionWithIa2(
        project: ProjectRecord,
        currentPackage: SelectionPackage,
        options: MaskRefinementOptions = MaskRefinementOptions()
    ): MaskRefinementReport {
        val refiner = requireNotNull(maskRefinementEngine) {
            "Refinador IA 2 não configurado."
        }
        // Validação obrigatória pré-refino IA 2 no Módulo 2 (Motor de Máscaras)
        val refineEval = maskRestrictionsEngine.evaluateBeforeIa2Refinement(
            selection = currentPackage,
            activeProfile = profileStateProvider(),
            workspacePolicy = workspacePolicyProvider(),
            requireFilesOnDisk = true
        )
        require(refineEval.allowed) {
            refineEval.blockingReason ?: "Refinamento IA 2 bloqueado pelo Motor de Máscaras (Módulo 2)."
        }
        val report = refiner.refine(currentPackage, options)
        persistPackageToProject(project, report.afterPackage, approved = false)
        return report
    }

    suspend fun restoreSelectionSnapshot(
        project: ProjectRecord,
        snapshot: SelectionPackage
    ): SelectionPackage {
        val unapproved = snapshot.copy(
            approved = false,
            approvedAtMillis = 0L,
            approvalSealSha256 = ""
        )
        persistPackageToProject(project, unapproved, approved = false)
        return unapproved
    }

    suspend fun approveSelection(
        project: ProjectRecord,
        selectionPackage: SelectionPackage
    ): SelectionPackage {
        // Validação unificada de aprovação, regiões editáveis, integridade e proteção via Módulo 2
        val approvalEval = maskRestrictionsEngine.evaluateBeforeApproval(
            selection = selectionPackage,
            activeProfile = profileStateProvider(),
            workspacePolicy = workspacePolicyProvider(),
            promptPositive = selectionPackage.requestedPromptSummary,
            requireFilesOnDisk = true
        )
        require(approvalEval.allowed) {
            approvalEval.blockingReason ?: "Aprovação bloqueada pelo Motor de Máscaras (Módulo 2)."
        }
        val approved = selectionPackage.withSafeApproval(includeDiskFileHashes = true)
        persistPackageToProject(project, approved, approved = true)
        return approved
    }

    private suspend fun persistPackageToProject(
        project: ProjectRecord,
        pkg: SelectionPackage,
        approved: Boolean
    ) {
        projectRepository.saveProject(
            project.copy(
                maskBundleJson = pkg.toJsonString(),
                manualEditsJson = pkg.manualEdits.joinToString(prefix = "[", postfix = "]") {
                    "\"${it.operation.name}:${it.regionId}\""
                },
                approvedSelectionVersion = pkg.version,
                isSelectionApproved = approved
            )
        )
    }

    suspend fun unloadEngine() {
        segmentationEngine.unload()
    }

    suspend fun unloadRefiner() {
        maskRefinementEngine?.unload()
    }
}
