package com.nexaforge.studio.feature.refinement

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.nexaforge.studio.ui.components.EmptyStageTwoBody
import com.nexaforge.studio.ui.components.NexaScreenScaffold
import com.nexaforge.studio.ui.components.SecondaryMenuAction
import com.nexaforge.studio.ui.components.TaskVisualState
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RefinementScreen(
    uiState: RefinementUiState,
    onRunRefinement: () -> Unit,
    onCancelRefinement: () -> Unit,
    onSelectRegion: (String) -> Unit,
    onRejectAndNavigateBack: () -> Unit,
    onAcceptAndContinue: () -> Unit
) {
    var viewMode by rememberSaveable { mutableStateOf("Lado a lado") }
    var showConfidencePanel by rememberSaveable { mutableStateOf(false) }
    var showModelPanel by rememberSaveable { mutableStateOf(false) }
    var showLogsPanel by rememberSaveable { mutableStateOf(false) }

    val activePackage = uiState.afterPackage ?: uiState.beforePackage
    val isBusy = uiState.taskState == TaskVisualState.PROCESSANDO ||
        uiState.taskState == TaskVisualState.CARREGANDO_MODELO

    NexaScreenScaffold(
        title = "Refinamento (IA 2)",
        helpText = "A IA 2 recebe o SelectionPackage da IA 1 + ajustes manuais e corrige apenas bordas, vazamentos e buracos das máscaras. Regiões bloqueadas são preservadas e o gerador permanece desabilitado.",
        secondaryActions = listOf(
            SecondaryMenuAction("confidence", "Confiança por região") {
                showConfidencePanel = !showConfidencePanel
            },
            SecondaryMenuAction("model", "Modelo usado") {
                showModelPanel = !showModelPanel
            },
            SecondaryMenuAction("logs", "Logs") {
                showLogsPanel = !showLogsPanel
            }
        ),
        canNavigateBack = true,
        onNavigateBack = onRejectAndNavigateBack,
        taskState = uiState.taskState,
        taskDetail = uiState.statusDetail
    ) { innerPadding ->
        EmptyStageTwoBody(
            innerPadding = innerPadding,
            stageNotice = "Etapa 6 ativa — IA 2 refina somente máscaras; geração de imagem permanece bloqueada até sua aprovação.",
            taskState = uiState.taskState,
            taskDetail = uiState.statusDetail,
            secondaryFeedback = uiState.feedbackMessage
        ) {
            if (isBusy) {
                OutlinedButton(
                    onClick = onCancelRefinement,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = null)
                    Spacer(modifier = Modifier.padding(4.dp))
                    Text("Cancelar refinamento IA 2")
                }
            } else {
                Button(
                    enabled = uiState.beforePackage != null && uiState.sourceBitmap != null,
                    onClick = onRunRefinement,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.AutoFixHigh, contentDescription = null)
                    Spacer(modifier = Modifier.padding(4.dp))
                    Text(if (uiState.afterPackage == null) "Executar IA 2 (Refinar bordas)" else "Reexecutar IA 2")
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Antes (IA 1)", "Depois (IA 2)", "Lado a lado").forEach { mode ->
                    FilterChip(
                        selected = viewMode == mode,
                        onClick = { viewMode = mode },
                        label = { Text(mode) }
                    )
                }
            }

            if (activePackage != null) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    activePackage.masks.forEach { mask ->
                        val lockTag = if (mask.locked) " [Bloq.]" else ""
                        FilterChip(
                            selected = uiState.selectedRegionId == mask.regionId,
                            onClick = { onSelectRegion(mask.regionId) },
                            label = { Text("${mask.label}$lockTag") }
                        )
                    }
                }
            }

            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                when {
                    uiState.sourceBitmap == null -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 200.dp)
                                .padding(16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Execute a IA 1 na tela Seleção antes de abrir o Refinamento.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    viewMode == "Lado a lado" -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(240.dp)
                                .padding(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            RefinementPreviewTile(
                                title = "Antes (v${uiState.beforePackage?.version ?: "-"})",
                                source = uiState.sourceBitmap,
                                mask = uiState.beforeMaskBitmap,
                                tint = Color(0xFF1D4ED8),
                                modifier = Modifier.weight(1f)
                            )
                            RefinementPreviewTile(
                                title = if (uiState.afterPackage != null) {
                                    "Depois (v${uiState.afterPackage.version})"
                                } else {
                                    "Depois (aguardando)"
                                },
                                source = uiState.sourceBitmap,
                                mask = uiState.afterMaskBitmap,
                                tint = Color(0xFF059669),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    viewMode == "Antes (IA 1)" -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(260.dp)
                                .padding(8.dp)
                        ) {
                            RefinementPreviewTile(
                                title = "Antes (v${uiState.beforePackage?.version ?: "-"})",
                                source = uiState.sourceBitmap,
                                mask = uiState.beforeMaskBitmap,
                                tint = Color(0xFF1D4ED8),
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    else -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(260.dp)
                                .padding(8.dp)
                        ) {
                            RefinementPreviewTile(
                                title = if (uiState.afterPackage != null) {
                                    "Depois (v${uiState.afterPackage.version})"
                                } else {
                                    "Execute IA 2 para comparar"
                                },
                                source = uiState.sourceBitmap,
                                mask = uiState.afterMaskBitmap,
                                tint = Color(0xFF059669),
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }

            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text("Resumo da revisão", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(4.dp))
                    if (uiState.regionDiffs.isEmpty()) {
                        Text(
                            text = "Versão atual: v${uiState.beforePackage?.version ?: "-"} • Gerador bloqueado nesta etapa.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        uiState.regionDiffs.forEach { diff ->
                            val delta = ((diff.coverageAfter - diff.coverageBefore) * 100f)
                            val sign = if (delta >= 0f) "+" else ""
                            Text(
                                text = "• ${diff.label}: $sign${String.format("%.1f", delta)}% área • ${String.format("%.2f", diff.changedPixelsPercent)}% px alterados (${diff.note})",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (showConfidencePanel && activePackage != null) {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Confiança por região (v${activePackage.version})", style = MaterialTheme.typography.titleMedium)
                        activePackage.masks.forEach { m ->
                            Text(
                                text = "• ${m.label}: ${(m.confidence * 100f).roundToInt()}% (${if (m.locked) "Bloqueada" else "Editável"})",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }

            if (showModelPanel) {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Modelo / algoritmo usado na IA 2", style = MaterialTheme.typography.titleMedium)
                        Text("Motor ativo: ${uiState.engineUsed}", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = if (uiState.externalOnnxInstalled) {
                                "Modelo externo u2net_human_seg.onnx instalado."
                            } else {
                                "Modelo externo u2net_human_seg.onnx não instalado; operando com refinador local por luminância."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (showLogsPanel) {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Logs da IA 2", style = MaterialTheme.typography.titleMedium)
                        if (uiState.logs.isEmpty()) {
                            Text("Nenhum log registrado ainda.", style = MaterialTheme.typography.bodyMedium)
                        } else {
                            uiState.logs.forEach { line ->
                                Text("• $line", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    enabled = !isBusy,
                    onClick = onRejectAndNavigateBack,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Rejeitar / Voltar")
                }
                Button(
                    enabled = !isBusy && activePackage != null,
                    onClick = onAcceptAndContinue,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Aceitar máscaras")
                }
            }
        }
    }
}

@Composable
private fun RefinementPreviewTile(
    title: String,
    source: Bitmap,
    mask: Bitmap?,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
            contentAlignment = Alignment.Center
        ) {
            val baseImg = remember(source) { source.asImageBitmap() }
            Image(
                bitmap = baseImg,
                contentDescription = title,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
            if (mask != null) {
                val maskImg = remember(mask) { mask.asImageBitmap() }
                Image(
                    bitmap = maskImg,
                    contentDescription = "Máscara $title",
                    contentScale = ContentScale.Fit,
                    alpha = 0.50f,
                    colorFilter = ColorFilter.tint(tint, BlendMode.SrcIn),
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}
