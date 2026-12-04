package com.nexaforge.studio.feature.editor

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nexaforge.studio.core.diagnostics.AppDiagnosticsCenter
import com.nexaforge.studio.core.storage.PrivateImageStorage
import com.nexaforge.studio.data.repository.ProjectRepository
import com.nexaforge.studio.domain.model.ProjectRecord
import com.nexaforge.studio.engine.image_processing.CropAspectPreset
import com.nexaforge.studio.engine.image_processing.ImageImportAndEditProcessor
import com.nexaforge.studio.engine.image_processing.ImageTechnicalMetadata
import com.nexaforge.studio.ui.components.TaskVisualState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class ImageEditorUiState(
    val activeProjectId: String? = null,
    val currentBitmap: Bitmap? = null,
    val metadata: ImageTechnicalMetadata? = null,
    val workingFilePath: String? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val hasUnsavedChanges: Boolean = false,
    val taskState: TaskVisualState = TaskVisualState.AGUARDANDO,
    val statusDetail: String = "Nenhuma foto importada",
    val feedbackMessage: String? = null
)

class ImageEditorViewModel(
    private val projectRepository: ProjectRepository,
    private val privateImageStorage: PrivateImageStorage,
    private val processor: ImageImportAndEditProcessor
) : ViewModel() {

    private val _uiState = MutableStateFlow(ImageEditorUiState())
    val uiState: StateFlow<ImageEditorUiState> = _uiState.asStateFlow()

    private val undoStack = ArrayDeque<File>()
    private val redoStack = ArrayDeque<File>()
    private var historyCounter = 0
    private var activeImportJob: Job? = null

    fun syncWithActiveProject(project: ProjectRecord?) {
        val currentId = _uiState.value.activeProjectId
        if (project == null) {
            if (currentId != null) {
                clearHistorySnapshots()
                _uiState.value = ImageEditorUiState()
            }
            return
        }
        if (project.id == currentId) return

        clearHistorySnapshots()
        val savedPath = project.originalImagePath
        _uiState.value = ImageEditorUiState(
            activeProjectId = project.id,
            workingFilePath = savedPath,
            statusDetail = if (savedPath != null) "Carregando foto do projeto..." else "Nenhuma foto importada"
        )

        if (!savedPath.isNullOrBlank()) {
            viewModelScope.launch {
                val loaded = processor.loadBitmapFromPrivateFile(savedPath)
                _uiState.update {
                    if (loaded != null) {
                        it.copy(
                            currentBitmap = loaded,
                            taskState = TaskVisualState.CONCLUIDO,
                            statusDetail = "${loaded.width}×${loaded.height} px (salva no projeto)"
                        )
                    } else {
                        AppDiagnosticsCenter.reportExecutionMismatch(
                            title = "Foto salva do projeto não encontrada em disco",
                            whereHappened = "ImageEditorViewModel.syncWithActiveProject -> loadBitmapFromPrivateFile",
                            moment = "Abertura do projeto '${project.name}' no Editor",
                            expectedOutcome = "Bitmap carregado a partir de '$savedPath'",
                            actualOutcome = "Arquivo inexistente ou ilegível em '$savedPath'",
                            triggeringCall = "ImageEditorViewModel.syncWithActiveProject(projectId=${project.id})"
                        )
                        it.copy(
                            taskState = TaskVisualState.ERRO,
                            statusDetail = "Arquivo original salvo não encontrado no armazenamento privado"
                        )
                    }
                }
            }
        }
    }

    fun importPhoto(context: Context, uri: Uri) {
        activeImportJob?.cancel()
        activeImportJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    taskState = TaskVisualState.PROCESSANDO,
                    statusDetail = "Decodificando e validando EXIF...",
                    feedbackMessage = null
                )
            }
            try {
                val project = ensureProjectOpen()
                val result = processor.importFromUri(
                    context = context,
                    projectId = project.id,
                    uri = uri
                )
                clearHistorySnapshots()
                val updatedProject = projectRepository.saveProject(
                    project.copy(
                        originalImagePath = result.workingFile.absolutePath,
                        maskBundleJson = null,
                        manualEditsJson = null,
                        approvedSelectionVersion = 0,
                        isSelectionApproved = false
                    )
                )
                _uiState.update {
                    it.copy(
                        activeProjectId = updatedProject.id,
                        currentBitmap = result.bitmap,
                        metadata = result.metadata,
                        workingFilePath = result.workingFile.absolutePath,
                        canUndo = false,
                        canRedo = false,
                        hasUnsavedChanges = false,
                        taskState = TaskVisualState.CONCLUIDO,
                        statusDetail = "${result.metadata.workingWidth}×${result.metadata.workingHeight} px (${result.metadata.mimeType})",
                        feedbackMessage = "Foto importada em armazenamento privado (amostragem ${result.metadata.inSampleSize}x)."
                    )
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        taskState = TaskVisualState.AGUARDANDO,
                        statusDetail = "Importação cancelada pelo usuário",
                        feedbackMessage = "Importação cancelada."
                    )
                }
            } catch (error: Throwable) {
                val msg = error.message ?: "Erro ao importar imagem."
                AppDiagnosticsCenter.reportError(
                    title = "Erro ao importar imagem no Editor",
                    whereHappened = "ImageEditorViewModel.importPhoto -> ImageImportAndEditProcessor.importFromUri",
                    moment = "Importação e decodificação EXIF da URI $uri",
                    whatCaused = msg,
                    triggeringCall = "ImageEditorViewModel.importPhoto(uri=$uri)",
                    throwable = error
                )
                _uiState.update {
                    it.copy(
                        taskState = TaskVisualState.ERRO,
                        statusDetail = "Falha na importação",
                        feedbackMessage = msg
                    )
                }
            }
        }
    }

    fun cancelOngoingTask() {
        activeImportJob?.cancel()
        activeImportJob = null
    }

    fun rotate90() {
        val current = _uiState.value.currentBitmap ?: return
        val projectId = _uiState.value.activeProjectId ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(taskState = TaskVisualState.PROCESSANDO, statusDetail = "Girando 90°...") }
            try {
                pushUndoSnapshot(projectId, current)
                clearRedoSnapshots()
                val rotated = processor.rotateClockwise90(current)
                _uiState.update {
                    it.copy(
                        currentBitmap = rotated,
                        canUndo = undoStack.isNotEmpty(),
                        canRedo = false,
                        hasUnsavedChanges = true,
                        taskState = TaskVisualState.CONCLUIDO,
                        statusDetail = "${rotated.width}×${rotated.height} px (não salvo)",
                        feedbackMessage = "Rotação de 90° aplicada."
                    )
                }
            } catch (error: Throwable) {
                val msg = error.message ?: "Erro ao girar imagem."
                AppDiagnosticsCenter.reportError(
                    title = "Erro ao rotacionar imagem 90°",
                    whereHappened = "ImageEditorViewModel.rotate90 -> rotateClockwise90",
                    moment = "Edição de bitmap (${current.width}x${current.height})",
                    whatCaused = msg,
                    triggeringCall = "ImageEditorViewModel.rotate90(projectId=$projectId)",
                    throwable = error
                )
                _uiState.update {
                    it.copy(
                        taskState = TaskVisualState.ERRO,
                        feedbackMessage = msg
                    )
                }
            }
        }
    }

    fun cropPreset(preset: CropAspectPreset) {
        val current = _uiState.value.currentBitmap ?: return
        val projectId = _uiState.value.activeProjectId ?: return
        viewModelScope.launch {
            _uiState.update {
                it.copy(taskState = TaskVisualState.PROCESSANDO, statusDetail = "Recortando (${preset.label})...")
            }
            try {
                pushUndoSnapshot(projectId, current)
                clearRedoSnapshots()
                val cropped = processor.cropWithPreset(current, preset)
                _uiState.update {
                    it.copy(
                        currentBitmap = cropped,
                        canUndo = undoStack.isNotEmpty(),
                        canRedo = false,
                        hasUnsavedChanges = true,
                        taskState = TaskVisualState.CONCLUIDO,
                        statusDetail = "${cropped.width}×${cropped.height} px (não salvo)",
                        feedbackMessage = "Recorte ${preset.label} aplicado."
                    )
                }
            } catch (error: Throwable) {
                val msg = error.message ?: "Erro ao recortar imagem."
                AppDiagnosticsCenter.reportError(
                    title = "Erro ao recortar imagem (${preset.label})",
                    whereHappened = "ImageEditorViewModel.cropPreset -> cropWithPreset",
                    moment = "Aplicação de recorte ${preset.label}",
                    whatCaused = msg,
                    triggeringCall = "ImageEditorViewModel.cropPreset(preset=${preset.name})",
                    throwable = error
                )
                _uiState.update {
                    it.copy(
                        taskState = TaskVisualState.ERRO,
                        feedbackMessage = msg
                    )
                }
            }
        }
    }

    fun undo() {
        val current = _uiState.value.currentBitmap ?: return
        val projectId = _uiState.value.activeProjectId ?: return
        val previousFile = undoStack.removeLastOrNull() ?: return
        viewModelScope.launch {
            val previousBitmap = processor.loadBitmapFromPrivateFile(previousFile.absolutePath)
            if (previousBitmap != null) {
                val redoFile = processor.saveWorkingCopy(
                    projectId = projectId,
                    bitmap = current,
                    fileName = "editor_history_redo_${historyCounter++}.png"
                )
                redoStack.addLast(redoFile)
                previousFile.delete()
                _uiState.update {
                    it.copy(
                        currentBitmap = previousBitmap,
                        canUndo = undoStack.isNotEmpty(),
                        canRedo = redoStack.isNotEmpty(),
                        hasUnsavedChanges = true,
                        statusDetail = "${previousBitmap.width}×${previousBitmap.height} px (desfeito)",
                        feedbackMessage = "Alteração desfeita."
                    )
                }
            }
        }
    }

    fun redo() {
        val current = _uiState.value.currentBitmap ?: return
        val projectId = _uiState.value.activeProjectId ?: return
        val redoFile = redoStack.removeLastOrNull() ?: return
        viewModelScope.launch {
            val redoBitmap = processor.loadBitmapFromPrivateFile(redoFile.absolutePath)
            if (redoBitmap != null) {
                pushUndoSnapshot(projectId, current)
                redoFile.delete()
                _uiState.update {
                    it.copy(
                        currentBitmap = redoBitmap,
                        canUndo = undoStack.isNotEmpty(),
                        canRedo = redoStack.isNotEmpty(),
                        hasUnsavedChanges = true,
                        statusDetail = "${redoBitmap.width}×${redoBitmap.height} px (refeito)",
                        feedbackMessage = "Alteração refeita."
                    )
                }
            }
        }
    }

    fun saveWorkingCopy() {
        val current = _uiState.value.currentBitmap ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(taskState = TaskVisualState.PROCESSANDO, statusDetail = "Salvando cópia...") }
            try {
                val project = ensureProjectOpen()
                val savedFile = processor.saveWorkingCopy(project.id, current)
                projectRepository.saveProject(
                    project.copy(
                        originalImagePath = savedFile.absolutePath,
                        maskBundleJson = null,
                        manualEditsJson = null,
                        approvedSelectionVersion = 0,
                        isSelectionApproved = false
                    )
                )
                _uiState.update {
                    it.copy(
                        workingFilePath = savedFile.absolutePath,
                        hasUnsavedChanges = false,
                        taskState = TaskVisualState.CONCLUIDO,
                        statusDetail = "${current.width}×${current.height} px (salva)",
                        feedbackMessage = "Cópia salva com segurança no projeto privado."
                    )
                }
            } catch (error: Throwable) {
                val msg = error.message ?: "Erro ao salvar cópia."
                AppDiagnosticsCenter.reportError(
                    title = "Erro ao salvar cópia no projeto",
                    whereHappened = "ImageEditorViewModel.saveWorkingCopy",
                    moment = "Gravação PNG no armazenamento privado",
                    whatCaused = msg,
                    triggeringCall = "ImageEditorViewModel.saveWorkingCopy()",
                    throwable = error
                )
                _uiState.update {
                    it.copy(
                        taskState = TaskVisualState.ERRO,
                        feedbackMessage = msg
                    )
                }
            }
        }
    }

    fun exportToGallery(context: Context) {
        val current = _uiState.value.currentBitmap ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(taskState = TaskVisualState.PROCESSANDO, statusDetail = "Exportando para MediaStore...") }
            val project = ensureProjectOpen()
            val savedFile = processor.saveWorkingCopy(project.id, current, "export_staging.png")
            val result = privateImageStorage.exportToMediaStore(
                context = context,
                sourceFile = savedFile,
                displayName = "NexaForge_${System.currentTimeMillis()}.png",
                mimeType = "image/png"
            )
            savedFile.delete()
            result.fold(
                onSuccess = { uri ->
                    _uiState.update {
                        it.copy(
                            taskState = TaskVisualState.CONCLUIDO,
                            statusDetail = "Exportada para galeria",
                            feedbackMessage = "Imagem exportada: $uri"
                        )
                    }
                },
                onFailure = { error ->
                    val msg = error.message ?: "Falha ao exportar para MediaStore."
                    AppDiagnosticsCenter.reportError(
                        title = "Falha ao exportar imagem para a galeria",
                        whereHappened = "ImageEditorViewModel.exportToGallery -> PrivateImageStorage.exportToMediaStore",
                        moment = "Gravação em MediaStore",
                        whatCaused = msg,
                        triggeringCall = "ImageEditorViewModel.exportToGallery(projectId=${project.id})",
                        throwable = error
                    )
                    _uiState.update {
                        it.copy(
                            taskState = TaskVisualState.ERRO,
                            statusDetail = "Erro na exportação",
                            feedbackMessage = msg
                        )
                    }
                }
            )
        }
    }

    fun discardUnsavedEdits() {
        val savedPath = _uiState.value.workingFilePath
        clearHistorySnapshots()
        if (savedPath.isNullOrBlank()) {
            _uiState.update { it.copy(hasUnsavedChanges = false) }
            return
        }
        viewModelScope.launch {
            val savedBitmap = processor.loadBitmapFromPrivateFile(savedPath)
            _uiState.update {
                it.copy(
                    currentBitmap = savedBitmap,
                    canUndo = false,
                    canRedo = false,
                    hasUnsavedChanges = false,
                    statusDetail = savedBitmap?.let { bmp -> "${bmp.width}×${bmp.height} px (salva)" }
                        ?: "Nenhuma foto importada"
                )
            }
        }
    }

    private suspend fun ensureProjectOpen(): ProjectRecord {
        val current = projectRepository.reopenLastProject()
        if (current != null) return current
        return projectRepository.createProject("Edição rápida")
    }

    private suspend fun pushUndoSnapshot(projectId: String, bitmap: Bitmap) {
        while (undoStack.size >= MAX_UNDO_STEPS) {
            undoStack.removeFirstOrNull()?.delete()
        }
        val file = processor.saveWorkingCopy(
            projectId = projectId,
            bitmap = bitmap,
            fileName = "editor_history_undo_${historyCounter++}.png"
        )
        undoStack.addLast(file)
    }

    private fun clearRedoSnapshots() {
        while (redoStack.isNotEmpty()) {
            redoStack.removeFirstOrNull()?.delete()
        }
    }

    private fun clearHistorySnapshots() {
        while (undoStack.isNotEmpty()) {
            undoStack.removeFirstOrNull()?.delete()
        }
        clearRedoSnapshots()
    }

    override fun onCleared() {
        super.onCleared()
        activeImportJob?.cancel()
        clearHistorySnapshots()
    }

    companion object {
        private const val MAX_UNDO_STEPS = 8
    }

    class Factory(
        private val projectRepository: ProjectRepository,
        private val privateImageStorage: PrivateImageStorage
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(ImageEditorViewModel::class.java)) {
                return ImageEditorViewModel(
                    projectRepository = projectRepository,
                    privateImageStorage = privateImageStorage,
                    processor = ImageImportAndEditProcessor(privateImageStorage)
                ) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
