package com.nexaforge.studio.feature.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nexaforge.studio.domain.model.GenerationHistoryRecord
import com.nexaforge.studio.ui.components.EmptyStageTwoBody
import com.nexaforge.studio.ui.components.NexaScreenScaffold
import com.nexaforge.studio.ui.components.SecondaryMenuAction
import com.nexaforge.studio.ui.components.TaskVisualState

@Composable
fun HistoryScreen(
    history: List<GenerationHistoryRecord>,
    onClearHistory: () -> Unit,
    onNavigateBack: () -> Unit
) {
    var secondaryNotice by rememberSaveable { mutableStateOf<String?>(null) }
    var filterMode by rememberSaveable { mutableStateOf("Todos") }

    val filtered = when (filterMode) {
        "Geração" -> history.filter { it.mode != "SELECTION" }
        "Seleção" -> history.filter { it.mode == "SELECTION" }
        else -> history
    }

    NexaScreenScaffold(
        title = "Histórico",
        helpText = "Lista execuções e gerações salvas localmente em Room com prompt, pesos, modelo, parâmetros, seed e URI da imagem.",
        secondaryActions = listOf(
            SecondaryMenuAction("clear", "Limpar histórico") {
                onClearHistory()
                secondaryNotice = "Histórico local limpo."
            }
        ),
        canNavigateBack = true,
        onNavigateBack = onNavigateBack,
        taskState = TaskVisualState.AGUARDANDO,
        taskDetail = "${filtered.size} registro(s) em Room"
    ) { innerPadding ->
        EmptyStageTwoBody(
            innerPadding = innerPadding,
            stageNotice = "Histórico persistido localmente em Room. Nenhum dado fictício é exibido.",
            secondaryFeedback = secondaryNotice
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Todos", "Geração", "Seleção").forEach { mode ->
                    FilterChip(
                        selected = filterMode == mode,
                        onClick = { filterMode = mode },
                        label = { Text(mode) }
                    )
                }
            }

            if (filtered.isEmpty()) {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("Filtro: $filterMode", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Nenhum registro salvo no banco local ainda.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                filtered.forEach { item ->
                    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text("${item.mode} • ${item.modelId}", style = MaterialTheme.typography.titleMedium)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Prompt: ${item.promptPositive.ifBlank { "(vazio)" }}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = "Seed: ${item.seed} • Pesos: ${item.weightsSummary.ifBlank { "1.0" }}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
