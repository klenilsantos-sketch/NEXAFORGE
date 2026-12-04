package com.nexaforge.studio.feature.refinement

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nexaforge.studio.core.diagnostics.AppDiagnosticsCenter
import com.nexaforge.studio.domain.model.ProjectRecord
import com.nexaforge.studio.domain.model.SelectionPackage
import com.nexaforge.studio.domain.usecase.RefineSelectionUseCase
import com.nexaforge.studio.engine.segmentation.MaskRefinementOptions
import com.nexaforge.studio.engine.segmentation.MaskRefinementReport
import com.nexaforge.studio.engine.segmentation.RegionRefinementDiff
import com.nexaforge.studio.engine.segmentation.SegmentationRepository
import com.nexaforge.studio.ui.components.TaskVisualState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class RefinementUiState(
    val activeProject: ProjectRecord? = null,
    val sourceBitmap: Bitmap? = null,
    val beforePackage: SelectionPackage? = null,
    val afterPackage: SelectionPackage? = null,
    val selectedRegionId: String? = null,
    val beforeMaskBitmap: Bitmap? = null,
    val afterMaskBitmap: Bitmap? = null,
    val regionDiffs: List<RegionRefinementDiff> = emptyList(),
    val logs: List<String> = emptyList(),
    val engineUsed: String = "LocalEdgeMattingRefiner (luminance-guided)",
    val externalOnnxInstalled: Boolean = false,
    val refinementOptions: MaskRefinementOptions = MaskRefinementOptions(),
    val taskState: TaskVisualState = TaskVisualState.AGUARDANDO,
    val statusDetail: String = "IA 2 apenas refina máscaras (não gera imagem)",
    val feedbackMessage: String? = null
)

class RefinementViewModel(
    private val refineSelectionUseCase: RefineSelectionUseCase,
    private val segmentationRepository: SegmentationRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        RefinementUiState(
            externalOnnxInstalled = segmentationRepository.isExternalRefinerInstalled()
        )
    )
    val uiState: StateFlow<RefinementUiState> = _uiState.asStateFlow()

    private var activeJob: Job? = null

    fun syncWithProject(project: ProjectRecord?) {
        val prev = _uiState.value.activeProject
        if (project == null) {
            _uiState.value = RefinementUiState(
                externalOnnxInstalled = segmentationRepository.isExternalRefinerInstalled(),
                statusDetail = "Nenhum projeto ativo"
            )
            return
        }
        val parsed = project.maskBundleJson?.let { json ->
            runCatching { SelectionPackage.fromJsonString(json) }.getOrNull()
        }
        val currentBefore = _uiState.value.beforePackage
        val currentAfter = _uiState.value.afterPackage

        // Evitar sobrescrever snapshot Before quando o mesmo projeto recebe atualização da própria IA 2
        if (prev?.id == project.id &&
            parsed != null &&
            currentAfter != null &&
            parsed.version == currentAfter.version
        ) {
            _uiState.update { it.copy(activeProject = project) }
            return
        }

        val regionId = parsed?.masks?.firstOrNull()?.regionId
        _uiState.update {
            it.copy(
                activeProject = project,
                beforePackage = parsed,
                afterPackage = null,
                selectedRegionId = regionId,
                afterMaskBitmap = null,
                regionDiffs = emptyList(),
                logs = emptyList(),
                externalOnnxInstalled = segmentationRepository.isExternalRefinerInstalled(),
                statusDetail = if (parsed != null) {
                    "Base v${parsed.version} pronta para refino IA 2"
                } else {
                    "Execute a IA 1 primeiro antes de refinar"
                }
            )
        }

        viewModelScope.launch {
            val srcBmp = project.originalImagePath?.let { loadBitmap(it) }
            val beforeMaskBmp = parsed?.masks?.firstOrNull { it.regionId == regionId }
                ?.maskPath?.let { loadBitmap(it) }
            _uiState.update {
                it.copy(
                    sourceBitmap = srcBmp,
                    beforeMaskBitmap = beforeMaskBmp
                )
            }
        }
    }

    fun updateEdgeFeatherRadius(radius: Int) {
        _uiState.update {
            it.copy(
                refinementOptions = it.refinementOptions.copy(edgeFeatherRadius = radius.coerceIn(0, 4))
            )
        }
    }

    fun toggleCloseHoles() {
        _uiState.update {
            it.copy(
                refinementOptions = it.refinementOptions.copy(closeHoles = !it.refinementOptions.closeHoles)
            )
        }
    }

    fun toggleSuppressLockedBleed() {
        _uiState.update {
            it.copy(
                refinementOptions = it.refinementOptions.copy(
                    suppressLockedBleed = !it.refinementOptions.suppressLockedBleed
                )
            )
        }
    }

    fun runRefinement() {
        val project = _uiState.value.activeProject ?: return
        val basePackage = _uiState.value.beforePackage ?: return
        val options = _uiState.value.refinementOptions

        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    taskState = TaskVisualState.CARREGANDO_MODELO,
                    statusDetail = "Preparando refinador IA 2 (sem gerador)...",
                    feedbackMessage = null
                )
            }
            try {
                _uiState.update {
                    it.copy(
                        taskState = TaskVisualState.PROCESSANDO,
                        statusDetail = "Refinando bordas, vazamentos e buracos..."
                    )
                }
                val result = refineSelectionUseCase.execute(project, basePackage, options)
                result.fold(
                    onSuccess = { report: MaskRefinementReport ->
                        val regionId = _uiState.value.selectedRegionId
                            ?: report.afterPackage.masks.firstOrNull()?.regionId
                        val beforeBmp = report.beforePackage.masks
                            .firstOrNull { it.regionId == regionId }?.maskPath?.let { loadBitmap(it) }
                        val afterBmp = report.afterPackage.masks
                            .firstOrNull { it.regionId == regionId }?.maskPath?.let { loadBitmap(it) }
                        _uiState.update {
                            it.copy(
                                beforePackage = report.beforePackage,
                                afterPackage = report.afterPackage,
                                selectedRegionId = regionId,
                                beforeMaskBitmap = beforeBmp,
                                afterMaskBitmap = afterBmp,
                                regionDiffs = report.regionDiffs,
                                logs = report.logs,
                                engineUsed = report.engineUsed,
                                externalOnnxInstalled = report.externalOnnxInstalled,
                                taskState = TaskVisualState.CONCLUIDO,
                                statusDetail = "v${report.beforePackage.version} -> v${report.afterPackage.version} concluída",
                                feedbackMessage = "Refino IA 2 concluído (apenas máscaras; gerador permanece bloqueado)."
                            )
                        }
                    },
                    onFailure = { error ->
                        if (error is CancellationException) throw error
                        val msg = error.message ?: "Erro ao refinar máscaras."
                        AppDiagnosticsCenter.reportError(
                            title = "Falha no refinamento de máscaras (IA 2)",
                            whereHappened = "RefinementViewModel.runRefinement -> RefineSelectionUseCase.execute",
                            moment = "Refinamento local de bordas para projeto '${project.name}' v${basePackage.version}",
                            whatCaused = msg,
                            triggeringCall = "RefinementViewModel.runRefinement(projectId=${project.id})",
                            throwable = error
                        )
                        _uiState.update {
                            it.copy(
                                taskState = TaskVisualState.ERRO,
                                statusDetail = "Falha no refinamento IA 2",
                                feedbackMessage = msg
                            )
                        }
                    }
                )
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        taskState = TaskVisualState.AGUARDANDO,
                        statusDetail = "Refinamento cancelado pelo usuário",
                        feedbackMessage = "Execução da IA 2 cancelada."
                    )
                }
            }
        }
    }

    fun selectRegion(regionId: String) {
        val beforePkg = _uiState.value.beforePackage
        val afterPkg = _uiState.value.afterPackage
        viewModelScope.launch {
            val beforeBmp = beforePkg?.masks?.firstOrNull { it.regionId == regionId }
                ?.maskPath?.let { loadBitmap(it) }
            val afterBmp = afterPkg?.masks?.firstOrNull { it.regionId == regionId }
                ?.maskPath?.let { loadBitmap(it) }
            _uiState.update {
                it.copy(
                    selectedRegionId = regionId,
                    beforeMaskBitmap = beforeBmp,
                    afterMaskBitmap = afterBmp
                )
            }
        }
    }

    fun cancelRefinement() {
        activeJob?.cancel()
        activeJob = null
    }

    fun acceptRefinedSelection(onAccepted: () -> Unit) {
        val project = _uiState.value.activeProject ?: return
        val pkgToApprove = _uiState.value.afterPackage ?: _uiState.value.beforePackage ?: return
        viewModelScope.launch {
            runCatching {
                refineSelectionUseCase.acceptRefined(project, pkgToApprove)
            }.onSuccess { approved ->
                _uiState.update {
                    it.copy(
                        afterPackage = approved,
                        feedbackMessage = "Máscaras v${approved.version} aprovadas e seladas (SHA-256 ${approved.approvalSealSha256.take(8)})."
                    )
                }
                onAccepted()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        taskState = TaskVisualState.ERRO,
                        feedbackMessage = err.message ?: "Não foi possível aprovar as máscaras."
                    )
                }
            }
        }
    }

    fun rejectAndRestore(onRestored: () -> Unit) {
        val project = _uiState.value.activeProject
        val snapshot = _uiState.value.beforePackage
        if (project == null || snapshot == null || _uiState.value.afterPackage == null) {
            onRestored()
            return
        }
        viewModelScope.launch {
            refineSelectionUseCase.rejectAndRestore(project, snapshot)
            _uiState.update {
                it.copy(
                    afterPackage = null,
                    afterMaskBitmap = null,
                    regionDiffs = emptyList(),
                    feedbackMessage = "Refino descartado; versão v${snapshot.version} restaurada."
                )
            }
            onRestored()
        }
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
        private val refineSelectionUseCase: RefineSelectionUseCase,
        private val segmentationRepository: SegmentationRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(RefinementViewModel::class.java)) {
                return RefinementViewModel(refineSelectionUseCase, segmentationRepository) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
