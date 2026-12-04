package com.nexaforge.studio.feature.prompt

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nexaforge.studio.data.repository.ProjectRepository
import com.nexaforge.studio.prompt.PromptPreset
import com.nexaforge.studio.prompt.PromptSelectionResolution
import com.nexaforge.studio.prompt.PromptSnapshot
import com.nexaforge.studio.prompt.PromptUndoRedoStack
import com.nexaforge.studio.prompt.PromptWeightEditor
import com.nexaforge.studio.prompt.SavedPromptEntry
import com.nexaforge.studio.ui.components.TaskVisualState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PromptStudioUiState(
    val positiveField: TextFieldValue = TextFieldValue(""),
    val negativeField: TextFieldValue = TextFieldValue(""),
    val segments: List<PromptSelectionResolution> = emptyList(),
    val selectedResolution: PromptSelectionResolution? = null,
    val pendingWeight: Float = PromptWeightEditor.DEFAULT_WEIGHT,
    val weightInputText: String = "1.0",
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val hasUnsavedChanges: Boolean = false,
    val presets: List<PromptPreset> = PromptWeightEditor.BUILTIN_PRESETS,
    val savedHistory: List<SavedPromptEntry> = emptyList(),
    val taskState: TaskVisualState = TaskVisualState.AGUARDANDO,
    val statusDetail: String = "Escreva e salve o prompt para selecionar trechos e ajustar pesos",
    val feedbackMessage: String? = null
)

class PromptStudioViewModel(
    private val projectRepository: ProjectRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(PromptStudioUiState())
    val uiState: StateFlow<PromptStudioUiState> = _uiState.asStateFlow()

    private val undoStack = PromptUndoRedoStack()
    private var lastSavedSnapshot = PromptSnapshot("", "")

    init {
        viewModelScope.launch {
            val prefs = projectRepository.preferencesFlow.first()
            val pos = prefs.savedPositivePrompt
            val neg = prefs.savedNegativePrompt
            val history = PromptWeightEditor.decodeHistoryJson(prefs.promptHistoryJson)
            lastSavedSnapshot = PromptSnapshot(pos, neg)
            undoStack.reset(lastSavedSnapshot)

            _uiState.update {
                it.copy(
                    positiveField = TextFieldValue(pos, TextRange(pos.length)),
                    negativeField = TextFieldValue(neg, TextRange(neg.length)),
                    segments = PromptWeightEditor.listCommaSegments(pos),
                    savedHistory = history,
                    canUndo = undoStack.canUndo,
                    canRedo = undoStack.canRedo,
                    hasUnsavedChanges = false,
                    statusDetail = if (pos.isNotBlank()) {
                        "Prompt salvo carregado; toque em um trecho para ajustar peso"
                    } else {
                        "Escreva e salve o prompt para selecionar trechos e ajustar pesos"
                    }
                )
            }
        }
    }

    fun onPositiveFieldChange(newValue: TextFieldValue) {
        val currentText = _uiState.value.positiveField.text
        val textChanged = newValue.text != currentText
        if (textChanged) {
            undoStack.record(PromptSnapshot(newValue.text, _uiState.value.negativeField.text))
        }

        val resolved = PromptWeightEditor.resolveSelection(
            prompt = newValue.text,
            selectionStart = newValue.selection.start,
            selectionEnd = newValue.selection.end
        )
        val weight = resolved?.currentWeight ?: PromptWeightEditor.DEFAULT_WEIGHT

        _uiState.update {
            it.copy(
                positiveField = newValue,
                segments = PromptWeightEditor.listCommaSegments(newValue.text),
                selectedResolution = resolved,
                pendingWeight = weight,
                weightInputText = PromptWeightEditor.formatWeight(weight),
                canUndo = undoStack.canUndo,
                canRedo = undoStack.canRedo,
                hasUnsavedChanges = isDirty(newValue.text, it.negativeField.text),
                feedbackMessage = null
            )
        }
    }

    fun onNegativeFieldChange(newValue: TextFieldValue) {
        val currentText = _uiState.value.negativeField.text
        if (newValue.text != currentText) {
            undoStack.record(PromptSnapshot(_uiState.value.positiveField.text, newValue.text))
        }
        _uiState.update {
            it.copy(
                negativeField = newValue,
                canUndo = undoStack.canUndo,
                canRedo = undoStack.canRedo,
                hasUnsavedChanges = isDirty(it.positiveField.text, newValue.text),
                feedbackMessage = null
            )
        }
    }

    fun selectSegmentChip(segment: PromptSelectionResolution) {
        val posText = _uiState.value.positiveField.text
        if (segment.start !in 0..posText.length || segment.end !in segment.start..posText.length) return
        _uiState.update {
            it.copy(
                positiveField = TextFieldValue(
                    text = posText,
                    selection = TextRange(segment.start, segment.end)
                ),
                selectedResolution = segment,
                pendingWeight = segment.currentWeight,
                weightInputText = PromptWeightEditor.formatWeight(segment.currentWeight),
                feedbackMessage = "Trecho '${segment.cleanText}' selecionado (peso ${PromptWeightEditor.formatWeight(segment.currentWeight)})."
            )
        }
    }

    fun stepPendingWeight(delta: Float) {
        val next = PromptWeightEditor.stepWeight(_uiState.value.pendingWeight, delta)
        _uiState.update {
            it.copy(
                pendingWeight = next,
                weightInputText = PromptWeightEditor.formatWeight(next),
                feedbackMessage = null
            )
        }
    }

    fun onWeightInputTextChange(raw: String) {
        val parsed = PromptWeightEditor.parseWeightInput(raw)
        _uiState.update {
            it.copy(
                weightInputText = raw,
                pendingWeight = parsed ?: it.pendingWeight,
                feedbackMessage = null
            )
        }
    }

    fun applyWeightToSelectedSpan() {
        val state = _uiState.value
        val sel = state.selectedResolution
        if (sel == null) {
            _uiState.update {
                it.copy(feedbackMessage = "Toque em uma palavra ou selecione um trecho do prompt positivo primeiro.")
            }
            return
        }

        val parsedWeight = PromptWeightEditor.parseWeightInput(state.weightInputText) ?: state.pendingWeight
        val updatedPrompt = PromptWeightEditor.applyWeightToSelection(
            prompt = state.positiveField.text,
            selection = sel,
            newWeight = parsedWeight
        )

        undoStack.record(PromptSnapshot(updatedPrompt, state.negativeField.text))

        val nextSegments = PromptWeightEditor.listCommaSegments(updatedPrompt)
        val newCursorOffset = sel.start.coerceIn(0, updatedPrompt.length)
        val reResolved = PromptWeightEditor.resolveSelection(
            prompt = updatedPrompt,
            selectionStart = newCursorOffset,
            selectionEnd = newCursorOffset
        )
        val effectiveWeight = reResolved?.currentWeight ?: PromptWeightEditor.clampWeight(parsedWeight)

        _uiState.update {
            it.copy(
                positiveField = TextFieldValue(
                    text = updatedPrompt,
                    selection = TextRange(
                        reResolved?.start ?: newCursorOffset,
                        reResolved?.end ?: newCursorOffset
                    )
                ),
                segments = nextSegments,
                selectedResolution = reResolved,
                pendingWeight = effectiveWeight,
                weightInputText = PromptWeightEditor.formatWeight(effectiveWeight),
                canUndo = undoStack.canUndo,
                canRedo = undoStack.canRedo,
                hasUnsavedChanges = isDirty(updatedPrompt, state.negativeField.text),
                taskState = TaskVisualState.CONCLUIDO,
                statusDetail = "Peso ${PromptWeightEditor.formatWeight(effectiveWeight)} aplicado a '${sel.cleanText}'",
                feedbackMessage = "Peso atualizado apenas no trecho '${sel.cleanText}'."
            )
        }
    }

    fun cancelWeightAdjustment() {
        val sel = _uiState.value.selectedResolution
        val restored = sel?.currentWeight ?: PromptWeightEditor.DEFAULT_WEIGHT
        _uiState.update {
            it.copy(
                pendingWeight = restored,
                weightInputText = PromptWeightEditor.formatWeight(restored),
                feedbackMessage = "Ajuste de peso cancelado para o trecho atual."
            )
        }
    }

    fun undo() {
        val prev = undoStack.undo() ?: return
        applySnapshotFromStack(prev, "Edição desfeita")
    }

    fun redo() {
        val next = undoStack.redo() ?: return
        applySnapshotFromStack(next, "Edição refeita")
    }

    fun applyPreset(preset: PromptPreset) {
        undoStack.record(PromptSnapshot(preset.positive, preset.negative))
        _uiState.update {
            it.copy(
                positiveField = TextFieldValue(preset.positive, TextRange(preset.positive.length)),
                negativeField = TextFieldValue(preset.negative, TextRange(preset.negative.length)),
                segments = PromptWeightEditor.listCommaSegments(preset.positive),
                selectedResolution = null,
                pendingWeight = PromptWeightEditor.DEFAULT_WEIGHT,
                weightInputText = "1.0",
                canUndo = undoStack.canUndo,
                canRedo = undoStack.canRedo,
                hasUnsavedChanges = isDirty(preset.positive, preset.negative),
                statusDetail = "Preset '${preset.name}' carregado",
                feedbackMessage = "Preset '${preset.name}' aplicado. Toque em um trecho ou clique em Salvar."
            )
        }
    }

    fun restoreSavedEntry(entry: SavedPromptEntry) {
        undoStack.record(PromptSnapshot(entry.positive, entry.negative))
        _uiState.update {
            it.copy(
                positiveField = TextFieldValue(entry.positive, TextRange(entry.positive.length)),
                negativeField = TextFieldValue(entry.negative, TextRange(entry.negative.length)),
                segments = PromptWeightEditor.listCommaSegments(entry.positive),
                selectedResolution = null,
                pendingWeight = PromptWeightEditor.DEFAULT_WEIGHT,
                weightInputText = "1.0",
                canUndo = undoStack.canUndo,
                canRedo = undoStack.canRedo,
                hasUnsavedChanges = isDirty(entry.positive, entry.negative),
                statusDetail = "Prompt do histórico restaurado",
                feedbackMessage = "Prompt restaurado do histórico."
            )
        }
    }

    fun savePrompt(onSaved: (() -> Unit)? = null) {
        val pos = _uiState.value.positiveField.text.trim()
        val neg = _uiState.value.negativeField.text.trim()
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    taskState = TaskVisualState.PROCESSANDO,
                    statusDetail = "Salvando prompt e pesos..."
                )
            }
            val updatedHistory = projectRepository.saveStudioPrompt(pos, neg)
            lastSavedSnapshot = PromptSnapshot(pos, neg)
            _uiState.update {
                it.copy(
                    positiveField = TextFieldValue(pos, TextRange(pos.length)),
                    negativeField = TextFieldValue(neg, TextRange(neg.length)),
                    segments = PromptWeightEditor.listCommaSegments(pos),
                    savedHistory = updatedHistory,
                    hasUnsavedChanges = false,
                    taskState = TaskVisualState.CONCLUIDO,
                    statusDetail = "Prompt salvo (${PromptWeightEditor.formatWeightsSummary(pos)})",
                    feedbackMessage = "Prompt positivo e negativo salvos. Toque em qualquer trecho para ajustar pesos."
                )
            }
            onSaved?.invoke()
        }
    }

    private fun applySnapshotFromStack(snapshot: PromptSnapshot, message: String) {
        _uiState.update {
            it.copy(
                positiveField = TextFieldValue(snapshot.positive, TextRange(snapshot.positive.length)),
                negativeField = TextFieldValue(snapshot.negative, TextRange(snapshot.negative.length)),
                segments = PromptWeightEditor.listCommaSegments(snapshot.positive),
                selectedResolution = null,
                pendingWeight = PromptWeightEditor.DEFAULT_WEIGHT,
                weightInputText = "1.0",
                canUndo = undoStack.canUndo,
                canRedo = undoStack.canRedo,
                hasUnsavedChanges = isDirty(snapshot.positive, snapshot.negative),
                statusDetail = message,
                feedbackMessage = message
            )
        }
    }

    private fun isDirty(positive: String, negative: String): Boolean {
        return positive.trim() != lastSavedSnapshot.positive.trim() ||
            negative.trim() != lastSavedSnapshot.negative.trim()
    }

    class Factory(
        private val projectRepository: ProjectRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(PromptStudioViewModel::class.java)) {
                return PromptStudioViewModel(projectRepository) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
