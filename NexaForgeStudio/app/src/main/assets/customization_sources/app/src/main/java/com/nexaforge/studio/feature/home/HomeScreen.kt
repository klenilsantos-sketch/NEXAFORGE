package com.nexaforge.studio.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.nexaforge.studio.BuildConfig
import com.nexaforge.studio.domain.model.ProjectRecord
import com.nexaforge.studio.feature.vehicles.StoreBackupRecord
import com.nexaforge.studio.ui.components.EmptyStageTwoBody
import com.nexaforge.studio.ui.components.NexaScreenScaffold
import com.nexaforge.studio.ui.components.SecondaryMenuAction
import com.nexaforge.studio.ui.components.TaskVisualState

@Composable
fun HomeScreen(
    nativeStatusMessage: String,
    activeProject: ProjectRecord?,
    projects: List<ProjectRecord>,
    lastStoreBackup: StoreBackupRecord?,
    onCreateProject: (String) -> Unit,
    onOpenProject: (String) -> Unit,
    onCloseProject: () -> Unit,
    onOpenImageEditor: () -> Unit,
    onOpenSelection: () -> Unit,
    onOpenRefinement: () -> Unit,
    onOpenGeneration: () -> Unit,
    onOpenPromptStudio: () -> Unit,
    onOpenCustomization: () -> Unit,
    onOpenRestrictionsControl: () -> Unit = {},
    onOpenBackups: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHistory: () -> Unit,
    onReturnToStore: () -> Unit,
    bottomBar: @Composable () -> Unit
) {
    var secondaryNotice by rememberSaveable { mutableStateOf<String?>(null) }
    var showCreateDialog by rememberSaveable { mutableStateOf(false) }
    var showOpenDialog by rememberSaveable { mutableStateOf(false) }
    var newProjectName by rememberSaveable { mutableStateOf("") }

    NexaScreenScaffold(
        title = "NexaForge Studio — Área Interna",
        helpText = "Ambiente interno técnico acessado exclusivamente após backup em Configurações da loja. Contém Editor de imagens, IA 1 (seleção), IA 2 (refinamento), Geração local/Inpaint/Img2Img, Prompt Studio, Personalização, Restrições, Histórico e Backups.",
        secondaryActions = listOf(
            SecondaryMenuAction("history", "Histórico") { onOpenHistory() },
            SecondaryMenuAction("backups", "Backups e restauração") { onOpenBackups() },
            SecondaryMenuAction("diagnostics", "Diagnóstico") {
                secondaryNotice = "Diagnóstico: $nativeStatusMessage • Projetos salvos: ${projects.size}"
            },
            SecondaryMenuAction("about", "Sobre") {
                secondaryNotice = "NexaForge Studio ${BuildConfig.VERSION_NAME} • ${BuildConfig.APPLICATION_ID}"
            },
            SecondaryMenuAction("return_store", "Voltar para Loja de Veículos") {
                onReturnToStore()
            }
        ),
        taskState = TaskVisualState.AGUARDANDO,
        taskDetail = activeProject?.let { "Projeto: ${it.name}" } ?: "Ambiente interno liberado",
        bottomBar = bottomBar
    ) { innerPadding ->
        EmptyStageTwoBody(
            innerPadding = innerPadding,
            stageNotice = buildString {
                append("Área interna de edição, motores de IA e gerenciamento técnico.")
                if (lastStoreBackup != null) {
                    append(" Último backup da loja: ${lastStoreBackup.backupId} (SHA-256 ${lastStoreBackup.sha256.take(10)}...).")
                }
            },
            secondaryFeedback = secondaryNotice
        ) {
            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = activeProject?.name ?: "Nenhum projeto ativo",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (activeProject != null) {
                            "ID: ${activeProject.id.take(8)} • Seleção aprovada: ${if (activeProject.isSelectionApproved) "Sim" else "Não"}"
                        } else {
                            "Projetos salvos em Room no dispositivo: ${projects.size}"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (activeProject != null) {
                        Spacer(modifier = Modifier.height(6.dp))
                        TextButton(onClick = onCloseProject) {
                            Text("Fechar projeto (mantém dados salvos)")
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                newProjectName = ""
                                showCreateDialog = true
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Novo projeto")
                        }
                        FilledTonalButton(
                            onClick = { showOpenDialog = true },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.FolderOpen, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Abrir (${projects.size})")
                        }
                    }
                }
            }

            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Pipeline de Edição e IA Local", style = MaterialTheme.typography.titleMedium)

                    InternalToolButton(
                        icon = Icons.Outlined.Image,
                        label = "Editor de imagem",
                        onClick = onOpenImageEditor
                    )
                    InternalToolButton(
                        icon = Icons.Outlined.Brush,
                        label = "IA 1 — Análise e criação de máscaras",
                        onClick = onOpenSelection
                    )
                    InternalToolButton(
                        icon = Icons.Outlined.AutoFixHigh,
                        label = "IA 2 — Refinamento e aprovação de máscaras",
                        onClick = onOpenRefinement
                    )
                    InternalToolButton(
                        icon = Icons.Outlined.AutoAwesome,
                        label = "Geração local, Inpainting e Img2Img",
                        onClick = onOpenGeneration
                    )
                    InternalToolButton(
                        icon = Icons.Outlined.Tune,
                        label = "Prompt Studio e pesos",
                        onClick = onOpenPromptStudio
                    )
                }
            }

            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Gerenciamento, Regras e Sistema", style = MaterialTheme.typography.titleMedium)

                    InternalToolButton(
                        icon = Icons.Outlined.Tune,
                        label = "Central de Personalização e Restrições",
                        onClick = onOpenCustomization
                    )
                    InternalToolButton(
                        icon = Icons.Outlined.Tune,
                        label = "Central de Controle das Restrições",
                        onClick = onOpenRestrictionsControl
                    )
                    InternalToolButton(
                        icon = Icons.Outlined.History,
                        label = "Histórico de gerações",
                        onClick = onOpenHistory
                    )
                    InternalToolButton(
                        icon = Icons.Outlined.Backup,
                        label = "Backups e restauração",
                        onClick = onOpenBackups
                    )
                    InternalToolButton(
                        icon = Icons.Outlined.Settings,
                        label = "Configurações técnicas, motores e versões",
                        onClick = onOpenSettings
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    OutlinedButton(
                        onClick = onReturnToStore,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.Storefront, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Voltar para Loja de Veículos")
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Novo projeto") },
            text = {
                OutlinedTextField(
                    value = newProjectName,
                    onValueChange = { newProjectName = it },
                    label = { Text("Nome do projeto") },
                    placeholder = { Text("Ex.: Retrato estúdio") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showCreateDialog = false
                        onCreateProject(newProjectName.ifBlank { "Projeto ${projects.size + 1}" })
                    }
                ) {
                    Text("Criar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    if (showOpenDialog) {
        AlertDialog(
            onDismissRequest = { showOpenDialog = false },
            title = { Text("Abrir projeto salvo") },
            text = {
                if (projects.isEmpty()) {
                    Text("Nenhum projeto salvo no banco local ainda.")
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        projects.forEach { project ->
                            OutlinedButton(
                                onClick = {
                                    showOpenDialog = false
                                    onOpenProject(project.id)
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(project.name)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showOpenDialog = false }) {
                    Text("Fechar")
                }
            }
        )
    }
}

@Composable
private fun InternalToolButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    FilledTonalButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start
        ) {
            Icon(icon, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text(label)
        }
    }
}
