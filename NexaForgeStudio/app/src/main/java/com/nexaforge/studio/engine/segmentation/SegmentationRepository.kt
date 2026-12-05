package com.nexaforge.studio.engine.segmentation

import android.graphics.BitmapFactory
import com.nexaforge.studio.core.diagnostics.AppDiagnosticsCenter
import com.nexaforge.studio.core.diagnostics.DiagnosticSeverity
import com.nexaforge.studio.core.storage.PrivateImageStorage
import com.nexaforge.studio.data.repository.ProjectRepository
import com.nexaforge.studio.domain.model.MaskEdit
import com.nexaforge.studio.domain.model.MaskEditOperation
import com.nexaforge.studio.domain.model.ProjectRecord
import com.nexaforge.studio.domain.model.SelectionPackage
import com.nexaforge.studio.engine.core.RestrictionProfileId
import com.nexaforge.studio.engine.core.RestrictionProfileState
import com.nexaforge.studio.engine.core.WorkspaceRulesPolicy
import com.nexaforge.studio.engine.restrictions.AdminModuleFailureDetail
import com.nexaforge.studio.engine.restrictions.AdminRestrictionReport
import com.nexaforge.studio.engine.restrictions.AdminRestrictionReportsRepository
import com.nexaforge.studio.engine.restrictions.MaskRestrictionStage
import com.nexaforge.studio.engine.restrictions.MaskRestrictionsEngine
import com.nexaforge.studio.engine.restrictions.MaskSecurityEvaluation
import kotlinx.coroutines.CancellationException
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
    },
    private val adminReportsRepository: AdminRestrictionReportsRepository? = null
) {
    fun inspectCapabilities(): SegmentationCapabilityReport =
        segmentationEngine.inspectCapabilities()

    fun isExternalRefinerInstalled(): Boolean =
        maskRefinementEngine?.isExternalRefinerModelInstalled() ?: false

    /**
     * Para que serve: executa a análise inicial da IA 1 e valida a solicitação e o pacote gerado
     * exclusivamente através do Módulo 2 (Motor de Máscaras e suas Restrições).
     */
    suspend fun runInitialSelection(
        project: ProjectRecord,
        promptHint: String = ""
    ): SelectionPackage {
        val imagePath = project.originalImagePath
        require(!imagePath.isNullOrBlank()) {
            "Importe e salve uma imagem no Editor antes de executar a seleção IA 1."
        }

        val preEval = evaluateMaskSafely(
            stageLabel = "Pré-seleção IA 1",
            projectId = project.id
        ) {
            maskRestrictionsEngine.evaluate(
                stage = MaskRestrictionStage.IA1_INITIAL_SELECTION,
                mode = null,
                selection = null,
                originalImagePath = imagePath,
                promptPositive = promptHint,
                activeProfile = profileStateProvider(),
                workspacePolicy = workspacePolicyProvider(),
                requireFilesOnDisk = false
            )
        }
        if (preEval != null) {
            require(preEval.allowed) {
                preEval.blockingReason ?: "Seleção inicial (IA 1) bloqueada pelo Motor de Máscaras (Módulo 2)."
            }
        }

        val nextVersion = (project.approvedSelectionVersion + 1).coerceAtLeast(1)
        val selectionPackage = segmentationEngine.analyze(
            imagePath = imagePath,
            projectId = project.id,
            version = nextVersion,
            previous = null,
            promptHint = promptHint
        )

        val postEval = evaluateMaskSafely(
            stageLabel = "Pós-seleção IA 1",
            projectId = project.id
        ) {
            maskRestrictionsEngine.evaluate(
                stage = MaskRestrictionStage.IA1_INITIAL_SELECTION,
                mode = null,
                selection = selectionPackage,
                originalImagePath = imagePath,
                promptPositive = promptHint,
                activeProfile = profileStateProvider(),
                workspacePolicy = workspacePolicyProvider(),
                requireFilesOnDisk = selectionPackage.masks.isNotEmpty()
            )
        }
        if (postEval != null) {
            require(postEval.allowed) {
                postEval.blockingReason ?: "Resultado da seleção IA 1 bloqueado pelo Motor de Máscaras (Módulo 2)."
            }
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
        val editEval = evaluateMaskSafely(
            stageLabel = "Edição manual de máscara",
            projectId = project.id
        ) {
            maskRestrictionsEngine.evaluateBeforeManualEdit(
                selection = currentPackage,
                regionId = regionId,
                operation = operation,
                activeProfile = profileStateProvider(),
                workspacePolicy = workspacePolicyProvider(),
                promptPositive = currentPackage.requestedPromptSummary,
                requireFilesOnDisk = true
            )
        }
        if (editEval != null) {
            require(editEval.allowed) {
                editEval.blockingReason ?: "Edição manual bloqueada pelo Motor de Máscaras (Módulo 2)."
            }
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
        val refineEval = evaluateMaskSafely(
            stageLabel = "Refinamento de máscara (IA 2)",
            projectId = project.id
        ) {
            maskRestrictionsEngine.evaluateBeforeIa2Refinement(
                selection = currentPackage,
                activeProfile = profileStateProvider(),
                workspacePolicy = workspacePolicyProvider(),
                requireFilesOnDisk = true
            )
        }
        if (refineEval != null) {
            require(refineEval.allowed) {
                refineEval.blockingReason ?: "Refinamento IA 2 bloqueado pelo Motor de Máscaras (Módulo 2)."
            }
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
        val approvalEval = evaluateMaskSafely(
            stageLabel = "Aprovação da seleção",
            projectId = project.id
        ) {
            maskRestrictionsEngine.evaluateBeforeApproval(
                selection = selectionPackage,
                activeProfile = profileStateProvider(),
                workspacePolicy = workspacePolicyProvider(),
                promptPositive = selectionPackage.requestedPromptSummary,
                requireFilesOnDisk = true
            )
        }
        if (approvalEval != null) {
            require(approvalEval.allowed) {
                approvalEval.blockingReason ?: "Aprovação bloqueada pelo Motor de Máscaras (Módulo 2)."
            }
        }
        val approved = selectionPackage.withSafeApproval(includeDiskFileHashes = true)
        persistPackageToProject(project, approved, approved = true)
        return approved
    }

    /**
     * Para que serve: executa o Módulo 2 com política fail-open-with-report quando o módulo
     * apresentar falha interna inesperada, mantendo bloqueios explícitos de regras intactos.
     */
    private inline fun evaluateMaskSafely(
        stageLabel: String,
        projectId: String = "",
        block: () -> MaskSecurityEvaluation
    ): MaskSecurityEvaluation? {
        return try {
            val eval = block()
            if (eval.hasInternalFailures) {
                val details = eval.failedChecks.map { failure ->
                    AdminModuleFailureDetail(
                        moduleId = MaskRestrictionsEngine.MODULE_ID,
                        moduleName = MaskRestrictionsEngine.MODULE_DISPLAY_NAME,
                        checkId = failure.checkId,
                        checkTitle = failure.checkTitle,
                        errorMessage = failure.errorMessage,
                        stackTraceSnippet = failure.stackTrace
                    )
                }
                adminReportsRepository?.recordReport(
                    AdminRestrictionReport(
                        reportId = "",
                        createdAtMillis = System.currentTimeMillis(),
                        failedModules = listOf(MaskRestrictionsEngine.MODULE_DISPLAY_NAME),
                        moduleFailures = details,
                        generationMode = "mask",
                        modelId = "mask_module_2",
                        projectId = projectId,
                        stage = stageLabel,
                        isSecondAiPass = false,
                        generationSucceeded = true,
                        summaryText = eval.failureSummaryReport.ifBlank {
                            "Módulo 2 apresentou falha interna em '$stageLabel' e prosseguiu normalmente."
                        }
                    )
                )
            }
            eval
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val errMsg = t.message ?: t.javaClass.simpleName
            adminReportsRepository?.recordReport(
                AdminRestrictionReport(
                    reportId = "",
                    createdAtMillis = System.currentTimeMillis(),
                    failedModules = listOf(MaskRestrictionsEngine.MODULE_DISPLAY_NAME),
                    moduleFailures = listOf(
                        AdminModuleFailureDetail(
                            moduleId = MaskRestrictionsEngine.MODULE_ID,
                            moduleName = MaskRestrictionsEngine.MODULE_DISPLAY_NAME,
                            checkId = "module_2_outer_failure",
                            checkTitle = "Execução geral do Módulo 2 ($stageLabel)",
                            errorMessage = errMsg,
                            stackTraceSnippet = t.stackTraceToString().take(1500)
                        )
                    ),
                    generationMode = "mask",
                    modelId = "mask_module_2",
                    projectId = projectId,
                    stage = stageLabel,
                    isSecondAiPass = false,
                    generationSucceeded = true,
                    summaryText = "Módulo 2 lançou exceção durante '$stageLabel': $errMsg"
                )
            )
            AppDiagnosticsCenter.reportError(
                title = "Falha interna no Motor de Máscaras ($stageLabel)",
                whereHappened = "SegmentationRepository -> MaskRestrictionsEngine",
                moment = stageLabel,
                whatCaused = errMsg,
                triggeringCall = "SegmentationRepository($stageLabel)",
                throwable = t,
                whyOverride = "O módulo de máscaras falhou ao executar e foi registrado no relatório sem interromper a operação.",
                severity = DiagnosticSeverity.ERROR,
                showPopup = false
            )
            null
        }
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
