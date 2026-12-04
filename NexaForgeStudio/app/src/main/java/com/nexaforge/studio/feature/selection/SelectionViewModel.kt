package com.nexaforge.studio.feature.selection

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nexaforge.studio.core.diagnostics.AppDiagnosticsCenter
import com.nexaforge.studio.data.repository.ProjectRepository
import com.nexaforge.studio.domain.model.MaskEditOperation
import com.nexaforge.studio.domain.model.ProjectRecord
import com.nexaforge.studio.domain.model.SelectionPackage
import com.nexaforge.studio.domain.usecase.RunSelectionUseCase
import com.nexaforge.studio.engine.segmentation.BrushStrokePoint
import com.nexaforge.studio.engine.segmentation.SegmentationCapabilityReport
import com.nexaforge.studio.engine.segmentation.SegmentationRepository
import com.nexaforge.studio.ui.components.TaskVisualState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class ManualSelectionTool(val label: String) {
    VIEW("Visualizar"),
    BRUSH("Pincel (+)"),
    ERASER("Borracha (−)")
}

data class SelectionUiState(
    val activeProject: ProjectRecord? = null,
    val sourceBitmap: Bitmap? = null,
    val selectedRegionId: String? = null,
    val activeMaskBitmap: Bitmap? = null,
    val selectionPackage: SelectionPackage? = null,
    val capabilities: SegmentationCapabilityReport? = null,
    val showLandmarks: Boolean = true,
    val activeTool: ManualSelectionTool = ManualSelectionTool.VIEW,
    val brushRadiusPx: Float = 28f,
    val canUndoManualEdit: Boolean = false,
    val taskState: TaskVisualState = TaskVisualState.AGUARDANDO,
    val statusDetail: String = "Aguardando execução da IA 1",
    val feedbackMessage: String? = null
)

class SelectionViewModel(
    private val runSelectionUseCase: RunSelectionUseCase,
    private val segmentationRepository: SegmentationRepository,
    private val projectRepository: ProjectRepository? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        SelectionUiState(capabilities = segmentationRepository.inspectCapabilities())
    )
    val uiState: StateFlow<SelectionUiState> = _uiState.asStateFlow()

    private var activeJob: Job? = null
    private val undoStack = ArrayDeque<SelectionPackage>()

    fun syncWithProject(project: ProjectRecord?) {
        val prev = _uiState.value.activeProject
        if (project == null) {
            undoStack.clear()
            _uiState.value = SelectionUiState(
                capabilities = segmentationRepository.inspectCapabilities(),
                statusDetail = "Nenhum projeto ativo"
            )
            return
        }
        if (prev?.id == project.id &&
            prev.originalImagePath == project.originalImagePath &&
            prev.maskBundleJson == project.maskBundleJson
        ) {
            return
        }

        if (prev?.id != project.id) {
            undoStack.clear()
        }

        val parsedPackage = project.maskBundleJson?.let { json ->
            runCatching { SelectionPackage.fromJsonString(json) }.getOrNull()
        }
        val currentSelected = _uiState.value.selectedRegionId
        val resolvedRegion = if (parsedPackage?.masks?.any { it.regionId == currentSelected } == true) {
            currentSelected
        } else {
            parsedPackage?.masks?.firstOrNull()?.regionId
        }

        _uiState.update {
            it.copy(
                activeProject = project,
                selectionPackage = parsedPackage,
                selectedRegionId = resolvedRegion,
                canUndoManualEdit = undoStack.isNotEmpty(),
                statusDetail = when {
                    parsedPackage != null -> "Seleção v${parsedPackage.version} (${parsedPackage.masks.size} máscaras)"
                    !project.originalImagePath.isNullOrBlank() -> "Imagem pronta para análise IA 1"
                    else -> "Importe uma foto no Editor primeiro"
                }
            )
        }

        viewModelScope.launch {
            val bmp = project.originalImagePath?.let { loadBitmap(it) }
            val maskBmp = parsedPackage?.masks?.firstOrNull { it.regionId == resolvedRegion }
                ?.maskPath?.let { loadBitmap(it) }
            _uiState.update {
                it.copy(
                    sourceBitmap = bmp,
                    activeMaskBitmap = maskBmp
                )
            }
        }
    }

    fun runInitialSegmentation() {
        val project = _uiState.value.activeProject ?: return
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    taskState = TaskVisualState.CARREGANDO_MODELO,
                    statusDetail = "Iniciando ML Kit Selfie/Pose/Face...",
                    feedbackMessage = null
                )
            }
            try {
                _uiState.update {
                    it.copy(
                        taskState = TaskVisualState.PROCESSANDO,
                        statusDetail = "Segmentando pessoa, rosto e marcos..."
                    )
                }
                val activePrompt = runCatching {
                    projectRepository?.preferencesFlow?.firstOrNull()?.savedPositivePrompt.orEmpty()
                }.getOrDefault("")
                val result = runSelectionUseCase.execute(project, promptHint = activePrompt)
                result.fold(
                    onSuccess = { pkg ->
                        if (pkg.masks.isEmpty()) {
                            AppDiagnosticsCenter.reportExecutionMismatch(
                                title = "IA 1 concluiu sem gerar máscaras",
                                whereHappened = "SelectionViewModel.runInitialSegmentation -> MlKitSegmentationEngine",
                                moment = "Análise visual da imagem do projeto '${project.name}'",
                                expectedOutcome = "Ao menos uma região/máscara gerada pela IA 1",
                                actualOutcome = "SelectionPackage v${pkg.version} retornou 0 máscaras",
                                triggeringCall = "SelectionViewModel.runInitialSegmentation(projectId=${project.id})"
                            )
                        }
                        undoStack.clear()
                        val firstRegion = pkg.matchedRegionIds.firstOrNull()
                            ?: pkg.masks.firstOrNull()?.regionId
                        val maskBmp = pkg.masks.firstOrNull { it.regionId == firstRegion }
                            ?.maskPath?.let { loadBitmap(it) }
                        _uiState.update {
                            it.copy(
                                selectionPackage = pkg,
                                selectedRegionId = firstRegion,
                                activeMaskBitmap = maskBmp,
                                canUndoManualEdit = false,
                                taskState = TaskVisualState.CONCLUIDO,
                                statusDetail = "v${pkg.version}: ${pkg.masks.size} máscaras, ${pkg.landmarks.size} pontos",
                                feedbackMessage = if (pkg.requestedPromptSummary.isNotBlank()) {
                                    "IA 1 concluída. ${pkg.requestedPromptSummary}"
                                } else {
                                    "IA 1 concluída. Ajuste manualmente ou refine com a IA 2."
                                }
                            )
                        }
                    },
                    onFailure = { error ->
                        if (error is CancellationException) throw error
                        val msg = error.message ?: "Erro ao segmentar imagem."
                        AppDiagnosticsCenter.reportError(
                            title = "Falha na análise/seleção da IA 1",
                            whereHappened = "SelectionViewModel.runInitialSegmentation -> RunSelectionUseCase.execute",
                            moment = "Segmentação ML Kit da foto '${project.name}'",
                            whatCaused = msg,
                            triggeringCall = "SelectionViewModel.runInitialSegmentation(projectId=${project.id})",
                            throwable = error
                        )
                        _uiState.update {
                            it.copy(
                                taskState = TaskVisualState.ERRO,
                                statusDetail = "Falha na IA 1",
                                feedbackMessage = msg
                            )
                        }
                    }
                )
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        taskState = TaskVisualState.AGUARDANDO,
                        statusDetail = "Seleção cancelada pelo usuário",
                        feedbackMessage = "Execução da IA 1 cancelada."
                    )
                }
            }
        }
    }

    fun setManualTool(tool: ManualSelectionTool) {
        _uiState.update {
            it.copy(
                activeTool = tool,
                feedbackMessage = when (tool) {
                    ManualSelectionTool.VIEW -> "Modo de visualização ativo."
                    ManualSelectionTool.BRUSH -> "Pincel ativo: arraste sobre a imagem para adicionar à máscara."
                    ManualSelectionTool.ERASER -> "Borracha ativa: arraste sobre a imagem para remover da máscara."
                }
            )
        }
    }

    fun setBrushRadius(radiusPx: Float) {
        _uiState.update { it.copy(brushRadiusPx = radiusPx.coerceIn(10f, 64f)) }
    }

    fun applyBrushStrokeBatch(strokes: List<BrushStrokePoint>) {
        val tool = _uiState.value.activeTool
        if (tool == ManualSelectionTool.VIEW || strokes.isEmpty()) return
        val op = if (tool == ManualSelectionTool.BRUSH) {
            MaskEditOperation.BRUSH_ADD
        } else {
            MaskEditOperation.ERASE_SUBTRACT
        }
        applyManualOperation(op, strokes)
    }

    fun applyMaskMorphologyOperation(operation: MaskEditOperation) {
        applyManualOperation(operation, emptyList())
    }

    private fun applyManualOperation(
        operation: MaskEditOperation,
        strokes: List<BrushStrokePoint>
    ) {
        val project = _uiState.value.activeProject ?: return
        val pkg = _uiState.value.selectionPackage ?: return
        val regionId = _uiState.value.selectedRegionId ?: pkg.masks.firstOrNull()?.regionId ?: return
        val targetMask = pkg.masks.firstOrNull { it.regionId == regionId } ?: return

        if (targetMask.locked || !targetMask.editable) {
            _uiState.update {
                it.copy(feedbackMessage = "Região '${targetMask.label}' está bloqueada. Desbloqueie para editar.")
            }
            return
        }

        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    taskState = TaskVisualState.PROCESSANDO,
                    statusDetail = "Aplicando ajuste manual em ${targetMask.label}..."
                )
            }
            try {
                pushUndoSnapshot(pkg)
                val updated = segmentationRepository.applyManualEdit(
                    project = project,
                    currentPackage = pkg,
                    regionId = regionId,
                    operation = operation,
                    strokes = strokes,
                    radiusPx = _uiState.value.brushRadiusPx
                )
                val maskBmp = updated.masks.firstOrNull { it.regionId == regionId }
                    ?.maskPath?.let { loadBitmap(it) }
                _uiState.update {
                    it.copy(
                        selectionPackage = updated,
                        activeMaskBitmap = maskBmp,
                        canUndoManualEdit = undoStack.isNotEmpty(),
                        taskState = TaskVisualState.CONCLUIDO,
                        statusDetail = "v${updated.version} • ${operationLabel(operation)}",
                        feedbackMessage = "${operationLabel(operation)} aplicada em '${targetMask.label}'."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (undoStack.isNotEmpty()) undoStack.removeLast()
                val msg = e.message ?: "Erro ao editar máscara."
                AppDiagnosticsCenter.reportError(
                    title = "Erro ao editar máscara manualmente",
                    whereHappened = "SelectionViewModel.applyManualOperation -> SegmentationRepository.applyManualEdit",
                    moment = "Operação '${operationLabel(operation)}' na região '${targetMask.label}'",
                    whatCaused = msg,
                    triggeringCall = "SelectionViewModel.applyManualOperation(operation=$operation, regionId=$regionId)",
                    throwable = e
                )
                _uiState.update {
                    it.copy(
                        taskState = TaskVisualState.ERRO,
                        canUndoManualEdit = undoStack.isNotEmpty(),
                        statusDetail = "Falha no ajuste manual",
                        feedbackMessage = msg
                    )
                }
            }
        }
    }

    fun toggleSelectedRegionLock() {
        val project = _uiState.value.activeProject ?: return
        val pkg = _uiState.value.selectionPackage ?: return
        val regionId = _uiState.value.selectedRegionId ?: return

        viewModelScope.launch {
            pushUndoSnapshot(pkg)
            val updated = segmentationRepository.toggleRegionLock(project, pkg, regionId)
            val lockedNow = updated.masks.firstOrNull { it.regionId == regionId }?.locked == true
            _uiState.update {
                it.copy(
                    selectionPackage = updated,
                    canUndoManualEdit = undoStack.isNotEmpty(),
                    feedbackMessage = if (lockedNow) {
                        "Região bloqueada (protegida de edição e da IA 2)."
                    } else {
                        "Região desbloqueada para edição."
                    }
                )
            }
        }
    }

    fun undoLastManualEdit() {
        val project = _uiState.value.activeProject ?: return
        if (undoStack.isEmpty()) return
        val snapshot = undoStack.removeLast()

        viewModelScope.launch {
            val restored = segmentationRepository.restoreSelectionSnapshot(project, snapshot)
            val regionId = _uiState.value.selectedRegionId ?: restored.masks.firstOrNull()?.regionId
            val maskBmp = restored.masks.firstOrNull { it.regionId == regionId }
                ?.maskPath?.let { loadBitmap(it) }
            _uiState.update {
                it.copy(
                    selectionPackage = restored,
                    selectedRegionId = regionId,
                    activeMaskBitmap = maskBmp,
                    canUndoManualEdit = undoStack.isNotEmpty(),
                    taskState = TaskVisualState.CONCLUIDO,
                    statusDetail = "Restaurada v${restored.version}",
                    feedbackMessage = "Última edição manual desfeita."
                )
            }
        }
    }

    private fun pushUndoSnapshot(pkg: SelectionPackage) {
        if (undoStack.size >= 8) undoStack.removeFirst()
        undoStack.addLast(pkg)
    }

    fun cancelSegmentation() {
        activeJob?.cancel()
        activeJob = null
    }

    fun selectRegion(regionId: String) {
        val pkg = _uiState.value.selectionPackage ?: return
        val maskPath = pkg.masks.firstOrNull { it.regionId == regionId }?.maskPath
        viewModelScope.launch {
            val maskBmp = maskPath?.let { loadBitmap(it) }
            _uiState.update {
                it.copy(
                    selectedRegionId = regionId,
                    activeMaskBitmap = maskBmp
                )
            }
        }
    }

    fun toggleLandmarks() {
        _uiState.update { it.copy(showLandmarks = !it.showLandmarks) }
    }

    fun approveSelection(onApproved: () -> Unit) {
        val project = _uiState.value.activeProject ?: return
        val pkg = _uiState.value.selectionPackage ?: return
        viewModelScope.launch {
            runCatching {
                runSelectionUseCase.approve(project, pkg)
            }.onSuccess { approved ->
                _uiState.update {
                    it.copy(
                        selectionPackage = approved,
                        feedbackMessage = "Seleção v${approved.version} aprovada e selada (SHA-256 ${approved.approvalSealSha256.take(8)})."
                    )
                }
                onApproved()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        taskState = TaskVisualState.ERRO,
                        feedbackMessage = err.message ?: "Não foi possível aprovar a seleção."
                    )
                }
            }
        }
    }

    private fun operationLabel(op: MaskEditOperation): String = when (op) {
        MaskEditOperation.BRUSH_ADD -> "Pincel (+)"
        MaskEditOperation.ERASE_SUBTRACT -> "Borracha (−)"
        MaskEditOperation.LOCK_REGION -> "Região bloqueada"
        MaskEditOperation.UNLOCK_REGION -> "Região desbloqueada"
        MaskEditOperation.INVERT -> "Seleção invertida"
        MaskEditOperation.SMOOTH -> "Bordas suavizadas"
        MaskEditOperation.EXPAND -> "Máscara expandida"
        MaskEditOperation.CONTRACT -> "Máscara contraída"
    }

    private suspend fun loadBitmap(path: String): Bitmap? = withContext(Dispatchers.IO) {
        val file = File(path)
        if (!file.exists() || !file.isFile) return@withContext null
        BitmapFactory.decodeFile(file.absolutePath)
    }

    override fun onCleared() {
        super.onCleared()
        activeJob?.cancel()
    }

    class Factory(
        private val runSelectionUseCase: RunSelectionUseCase,
        private val segmentationRepository: SegmentationRepository,
        private val projectRepository: ProjectRepository? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(SelectionViewModel::class.java)) {
                return SelectionViewModel(runSelectionUseCase, segmentationRepository, projectRepository) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
