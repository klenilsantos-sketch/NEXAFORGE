package com.nexaforge.studio.feature.prompt

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.nexaforge.studio.prompt.PromptPreset
import com.nexaforge.studio.prompt.PromptSelectionResolution
import com.nexaforge.studio.prompt.PromptWeightEditor
import com.nexaforge.studio.prompt.SavedPromptEntry
import com.nexaforge.studio.ui.components.EmptyStageTwoBody
import com.nexaforge.studio.ui.components.NexaScreenScaffold
import com.nexaforge.studio.ui.components.SecondaryMenuAction
import kotlin.math.abs

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PromptStudioScreen(
    uiState: PromptStudioUiState,
    onPositiveChange: (TextFieldValue) -> Unit,
    onNegativeChange: (TextFieldValue) -> Unit,
    onSelectSegmentChip: (PromptSelectionResolution) -> Unit,
    onStepWeight: (Float) -> Unit,
    onWeightInputChange: (String) -> Unit,
    onApplyWeight: () -> Unit,
    onCancelWeight: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSavePrompt: () -> Unit,
    onSaveAndUseInGeneration: () -> Unit,
    onApplyPreset: (PromptPreset) -> Unit,
    onRestoreHistoryEntry: (SavedPromptEntry) -> Unit,
    onNavigateBack: () -> Unit
) {
    var showPresetsPanel by rememberSaveable { mutableStateOf(false) }
    var showHistoryPanel by rememberSaveable { mutableStateOf(false) }

    val selected = uiState.selectedResolution

    NexaScreenScaffold(
        title = "Prompt Studio",
        helpText = "1) Escreva ou carregue o prompt positivo e negativo.\n" +
            "2) Toque em uma palavra, selecione um trecho no texto ou toque em um chip abaixo.\n" +
            "3) Ajuste o peso em passos de 0.1 ou digite o valor e toque em Aplicar.\n\n" +
            "Importante: 1.0 = neutro; acima de 1.0 reforça atenção (ex.: (detailed eyes:1.3)); abaixo de 1.0 reduz atenção (ex.: (soft lighting:0.7)). Esses pesos guiam a leitura do texto e não alteram pesos treináveis do modelo.",
        secondaryActions = listOf(
            SecondaryMenuAction("presets", "Presets de prompt") {
                showPresetsPanel = !showPresetsPanel
                if (showPresetsPanel) showHistoryPanel = false
            },
            SecondaryMenuAction("history", "Histórico de prompts salvos") {
                showHistoryPanel = !showHistoryPanel
                if (showHistoryPanel) showPresetsPanel = false
            }
        ),
        canNavigateBack = true,
        hasUnsavedChanges = uiState.hasUnsavedChanges,
        onNavigateBack = onNavigateBack,
        taskState = uiState.taskState,
        taskDetail = uiState.statusDetail
    ) { innerPadding ->
        EmptyStageTwoBody(
            innerPadding = innerPadding,
            stageNotice = "Etapa 9 ativa — Seleção de palavra/trecho e pesos individuais (0.1–2.0) compatíveis com PromptProcessor.",
            taskState = uiState.taskState,
            taskDetail = uiState.statusDetail,
            secondaryFeedback = uiState.feedbackMessage
        ) {
            if (showPresetsPanel) {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Presets de prompt", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(6.dp))
                        uiState.presets.forEach { preset ->
                            OutlinedButton(
                                onClick = {
                                    onApplyPreset(preset)
                                    showPresetsPanel = false
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp)
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Text(preset.name, style = MaterialTheme.typography.labelLarge)
                                    Text(preset.description, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }

            if (showHistoryPanel) {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Histórico de prompts salvos", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(6.dp))
                        if (uiState.savedHistory.isEmpty()) {
                            Text("Nenhum prompt salvo ainda.", style = MaterialTheme.typography.bodySmall)
                        } else {
                            uiState.savedHistory.take(8).forEach { entry ->
                                OutlinedButton(
                                    onClick = {
                                        onRestoreHistoryEntry(entry)
                                        showHistoryPanel = false
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 3.dp)
                                ) {
                                    Text(
                                        text = entry.positive.ifBlank { "(negativo) ${entry.negative}" },
                                        maxLines = 2,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = uiState.positiveField,
                onValueChange = onPositiveChange,
                label = { Text("Prompt positivo") },
                placeholder = { Text("Ex.: portrait, detailed eyes, soft lighting") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = uiState.negativeField,
                onValueChange = onNegativeChange,
                label = { Text("Prompt negativo") },
                placeholder = { Text("Ex.: blurry, low resolution") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth()
            )

            if (uiState.segments.isNotEmpty()) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Trechos detectados (toque para selecionar):",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        uiState.segments.forEach { seg ->
                            val isSelected = selected?.start == seg.start && selected.end == seg.end
                            val badge = if (abs(seg.currentWeight - 1.0f) >= 0.05f) {
                                "${seg.cleanText} (${PromptWeightEditor.formatWeight(seg.currentWeight)})"
                            } else {
                                seg.cleanText
                            }
                            FilterChip(
                                selected = isSelected,
                                onClick = { onSelectSegmentChip(seg) },
                                label = { Text(badge) }
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    enabled = uiState.canUndo,
                    onClick = onUndo,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = null)
                    Spacer(modifier = Modifier.padding(2.dp))
                    Text("Desfazer")
                }
                OutlinedButton(
                    enabled = uiState.canRedo,
                    onClick = onRedo,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Redo, contentDescription = null)
                    Spacer(modifier = Modifier.padding(2.dp))
                    Text("Refazer")
                }
                FilledTonalButton(
                    onClick = onSavePrompt,
                    modifier = Modifier.weight(1.1f)
                ) {
                    Text("Salvar")
                }
            }

            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "Peso do trecho selecionado",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (selected != null) {
                            "Trecho: \"${selected.cleanText}\" • Peso atual: ${PromptWeightEditor.formatWeight(selected.currentWeight)}"
                        } else {
                            "Toque em uma palavra no prompt positivo ou em um chip acima para ajustar o peso."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (selected != null) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "1.0 = neutro • >1.0 reforça atenção • <1.0 reduz atenção (atenção do texto; não modifica pesos internos do modelo)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            enabled = selected != null,
                            onClick = { onStepWeight(-PromptWeightEditor.DEFAULT_STEP) }
                        ) {
                            Text("−")
                        }
                        OutlinedTextField(
                            value = uiState.weightInputText,
                            onValueChange = onWeightInputChange,
                            enabled = selected != null,
                            singleLine = true,
                            label = { Text("Peso") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.width(88.dp)
                        )
                        OutlinedButton(
                            enabled = selected != null,
                            onClick = { onStepWeight(PromptWeightEditor.DEFAULT_STEP) }
                        ) {
                            Text("+")
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            enabled = selected != null,
                            onClick = onApplyWeight,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Aplicar")
                        }
                        OutlinedButton(
                            enabled = selected != null,
                            onClick = onCancelWeight,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Cancelar")
                        }
                    }
                }
            }

            Button(
                onClick = onSaveAndUseInGeneration,
                enabled = uiState.positiveField.text.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Salvar e usar na Geração")
            }
        }
    }
}
