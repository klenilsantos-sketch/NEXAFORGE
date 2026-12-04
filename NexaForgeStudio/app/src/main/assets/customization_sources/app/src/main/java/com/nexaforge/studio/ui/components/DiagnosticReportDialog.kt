package com.nexaforge.studio.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nexaforge.studio.core.diagnostics.AppDiagnosticsCenter
import com.nexaforge.studio.core.diagnostics.DiagnosticErrorReport
import com.nexaforge.studio.core.diagnostics.DiagnosticSeverity

@Composable
fun GlobalDiagnosticsHost() {
    val uiState by AppDiagnosticsCenter.uiState.collectAsStateWithLifecycle()

    uiState.activeReport?.let { report ->
        DiagnosticReportModal(
            report = report,
            historyCount = uiState.history.size,
            onOpenHistory = AppDiagnosticsCenter::openHistory,
            onDismiss = AppDiagnosticsCenter::dismissActive
        )
    }

    if (uiState.isHistoryOpen) {
        DiagnosticHistoryModal(
            reports = uiState.history,
            selectedReport = uiState.selectedHistoryReport ?: uiState.history.firstOrNull(),
            onSelectReport = AppDiagnosticsCenter::selectHistoryReport,
            onClearHistory = AppDiagnosticsCenter::clearHistory,
            onDismiss = AppDiagnosticsCenter::closeHistory
        )
    }
}

@Composable
fun DiagnosticReportModal(
    report: DiagnosticErrorReport,
    historyCount: Int,
    onOpenHistory: () -> Unit,
    onDismiss: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var copiedFeedback by remember(report.id) { mutableStateOf(false) }
    var showTechDetails by remember(report.id) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        icon = {
            Icon(
                imageVector = Icons.Default.ErrorOutline,
                contentDescription = "Diagnóstico de Erro",
                tint = MaterialTheme.colorScheme.error
            )
        },
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = report.severity.label.uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error
                )
                Text(
                    text = report.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DiagnosticFieldBox(
                    number = "1",
                    label = "Aonde foi que aconteceu aquele erro",
                    value = report.whereHappened
                )
                DiagnosticFieldBox(
                    number = "2",
                    label = "Em que momento foi que aconteceu",
                    value = report.whenHappened
                )
                DiagnosticFieldBox(
                    number = "3",
                    label = "Por que que ele aconteceu",
                    value = report.whyHappened
                )
                DiagnosticFieldBox(
                    number = "4",
                    label = "O que foi que causou aquele erro",
                    value = report.whatCaused,
                    highlightError = true
                )
                DiagnosticFieldBox(
                    number = "5",
                    label = "Qual o chamado que causou aquele erro",
                    value = report.triggeringCall,
                    monospace = true
                )

                if (report.technicalDetails.isNotBlank()) {
                    OutlinedButton(
                        onClick = { showTechDetails = !showTechDetails },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            if (showTechDetails) "Ocultar detalhes técnicos e logs"
                            else "Ver detalhes técnicos e pilha de execução"
                        )
                    }
                    if (showTechDetails) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = report.technicalDetails,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }

                if (copiedFeedback) {
                    Text(
                        text = "Relatório completo copiado para a área de transferência!",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        confirmButton = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = {
                        clipboard.setText(AnnotatedString(report.toCopyableReportText()))
                        copiedFeedback = true
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = null
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Copiar erro")
                }
                TextButton(onClick = onDismiss) {
                    Text("Fechar")
                }
            }
        },
        dismissButton = {
            if (historyCount > 1) {
                TextButton(onClick = {
                    onDismiss()
                    onOpenHistory()
                }) {
                    Text("Relatórios ($historyCount)")
                }
            }
        }
    )
}

@Composable
private fun DiagnosticHistoryModal(
    reports: List<DiagnosticErrorReport>,
    selectedReport: DiagnosticErrorReport?,
    onSelectReport: (String) -> Unit,
    onClearHistory: () -> Unit,
    onDismiss: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var copiedNotice by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        title = {
            Text(
                text = "Relatórios de Erro e Execução (${reports.size})",
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (reports.isEmpty()) {
                    Text(
                        text = "Nenhum erro ou falha de execução registrado nesta sessão ou em execuções anteriores.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    reports.forEach { item ->
                        val selected = item.id == selectedReport?.id
                        FilterChip(
                            selected = selected,
                            onClick = {
                                onSelectReport(item.id)
                                copiedNotice = null
                            },
                            label = {
                                Text(
                                    text = "${item.whenHappened.substringBefore(" • ")} • ${item.title}",
                                    maxLines = 1
                                )
                            }
                        )
                    }

                    selectedReport?.let { current ->
                        HorizontalDivider()
                        Text(
                            text = "${current.severity.label} — ${current.title}",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        DiagnosticFieldBox("1", "Aonde aconteceu", current.whereHappened)
                        DiagnosticFieldBox("2", "Em que momento aconteceu", current.whenHappened)
                        DiagnosticFieldBox("3", "Por que aconteceu", current.whyHappened)
                        DiagnosticFieldBox("4", "O que causou", current.whatCaused, highlightError = true)
                        DiagnosticFieldBox("5", "Qual o chamado que causou", current.triggeringCall, monospace = true)

                        if (current.technicalDetails.isNotBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = current.technicalDetails,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    clipboard.setText(AnnotatedString(current.toCopyableReportText()))
                                    copiedNotice = "Relatório selecionado copiado."
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Copiar este erro")
                            }
                            OutlinedButton(
                                onClick = {
                                    val fullBundle = reports.joinToString("\n\n") { it.toCopyableReportText() }
                                    clipboard.setText(AnnotatedString(fullBundle))
                                    copiedNotice = "Todos os ${reports.size} relatórios copiados."
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Copiar todos")
                            }
                        }
                    }
                }

                if (!copiedNotice.isNullOrBlank()) {
                    Text(
                        text = copiedNotice!!,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (reports.isNotEmpty()) {
                    TextButton(onClick = onClearHistory) {
                        Text("Limpar histórico", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Fechar")
                }
            }
        }
    )
}

@Composable
private fun DiagnosticFieldBox(
    number: String,
    label: String,
    value: String,
    highlightError: Boolean = false,
    monospace: Boolean = false
) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(
                text = "$number. $label",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (highlightError) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.primary
                }
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = value,
                style = if (monospace) {
                    MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                } else {
                    MaterialTheme.typography.bodyMedium
                },
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
