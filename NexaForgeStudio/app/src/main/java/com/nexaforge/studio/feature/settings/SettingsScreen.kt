package com.nexaforge.studio.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nexaforge.studio.core.permissions.AndroidPermissionsHelper
import com.nexaforge.studio.domain.model.UserPreferences
import com.nexaforge.studio.ui.components.EmptyStageTwoBody
import com.nexaforge.studio.ui.components.NexaScreenScaffold
import com.nexaforge.studio.ui.components.SecondaryMenuAction
import com.nexaforge.studio.ui.components.TaskVisualState

@Composable
fun SettingsScreen(
    preferences: UserPreferences,
    onSaveHistoryChange: (Boolean) -> Unit,
    onExportMediaStoreChange: (Boolean) -> Unit,
    onExcludePhotosCodeExportChange: (Boolean) -> Unit,
    onLowMemoryProfileChange: (Boolean) -> Unit,
    onOpenBackups: () -> Unit,
    onOpenCustomization: () -> Unit,
    onReturnToStore: () -> Unit = {},
    bottomBar: @Composable () -> Unit
) {
    val context = LocalContext.current
    var secondaryNotice by rememberSaveable { mutableStateOf<String?>(null) }
    var permissionRefreshTick by rememberSaveable { mutableStateOf(0) }

    val permissionStatus = rememberPermissionStatus(context, permissionRefreshTick)
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionRefreshTick++
        secondaryNotice = if (granted) {
            "Permissão de leitura de mídia concedida."
        } else {
            "Permissão negada; o aplicativo ainda pode usar o Photo Picker quando necessário."
        }
    }

    NexaScreenScaffold(
        title = "Configurações",
        helpText = "Centraliza modelos, armazenamento privado/MediaStore, permissões Android, privacidade em DataStore, backups reais (Segurança e versões > Backups) e Central de Personalização.",
        secondaryActions = listOf(
            SecondaryMenuAction("diag", "Diagnóstico avançado") {
                secondaryNotice = "Benchmark e diagnóstico no Galaxy A17 4G entram na Etapa 15."
            },
            SecondaryMenuAction("licenses", "Licenças") {
                secondaryNotice = "Local Dream: CC BY-NC 4.0 • MagicWX: PolyForm Noncommercial 1.0.0 • Ver docs/INVENTARIO_LICENCAS.md."
            },
            SecondaryMenuAction("logs", "Logs") {
                secondaryNotice = "Visualização de logs entra nas etapas seguintes."
            }
        ),
        taskState = TaskVisualState.AGUARDANDO,
        taskDetail = "DataStore ativo",
        bottomBar = bottomBar
    ) { innerPadding ->
        EmptyStageTwoBody(
            innerPadding = innerPadding,
            stageNotice = "Etapa 3 — Preferências persistidas em DataStore e inspeção real de permissões Android.",
            secondaryFeedback = secondaryNotice
        ) {
            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Armazenamento e Privacidade", style = MaterialTheme.typography.titleMedium)

                    PreferenceSwitchRow(
                        label = "Salvar histórico de gerações (Room)",
                        checked = preferences.saveHistoryEnabled,
                        onCheckedChange = onSaveHistoryChange
                    )

                    PreferenceSwitchRow(
                        label = "Exportar cópia para MediaStore ao finalizar",
                        checked = preferences.exportToMediaStoreByDefault,
                        onCheckedChange = onExportMediaStoreChange
                    )

                    PreferenceSwitchRow(
                        label = "Excluir fotos pessoais ao exportar código",
                        checked = preferences.excludePersonalPhotosFromCodeExports,
                        onCheckedChange = onExcludePhotosCodeExportChange
                    )

                    PreferenceSwitchRow(
                        label = "Perfil de baixa memória (4 GB RAM)",
                        checked = preferences.lowMemoryProfileEnabled,
                        onCheckedChange = onLowMemoryProfileChange
                    )
                }
            }

            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Permissões Android de Mídia", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "API ${permissionStatus.sdkInt} • Leitura (${permissionStatus.readMediaPermissionName.substringAfterLast('.')}): ${if (permissionStatus.readMediaGranted) "Concedida" else "Não concedida (Photo Picker disponível)"}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!permissionStatus.readMediaGranted) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = {
                                permissionLauncher.launch(permissionStatus.readMediaPermissionName)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Solicitar permissão de mídia")
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = { secondaryNotice = "Gerenciador de modelos locais entra nas Etapas 5 e 7." },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Modelos e runtimes")
            }

            FilledTonalButton(
                onClick = onOpenBackups,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Segurança e versões > Backups")
            }

            Button(
                onClick = onOpenCustomization,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Central de Personalização e Restrições")
            }

            OutlinedButton(
                onClick = onReturnToStore,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Voltar para Loja de Veículos")
            }
        }
    }
}

@Composable
private fun rememberPermissionStatus(
    context: android.content.Context,
    refreshTick: Int
) = androidx.compose.runtime.remember(context, refreshTick) {
    AndroidPermissionsHelper.inspectStoragePermissions(context)
}

@Composable
private fun PreferenceSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f).padding(end = 8.dp)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
fun SettingsBackupsScreen(
    onNavigateBack: () -> Unit
) {
    var secondaryNotice by rememberSaveable { mutableStateOf<String?>(null) }

    NexaScreenScaffold(
        title = "Segurança e versões — Backups",
        helpText = "Backup real de arquivos do projeto, configurações, manifestos e histórico exportável, separado do Editor de imagem. Fotos pessoais não são incluídas em exportações de código por padrão.",
        secondaryActions = listOf(
            SecondaryMenuAction("integrity", "Verificar integridade") {
                secondaryNotice = "Verificação SHA-256 e restauração validada entram na Etapa 14."
            }
        ),
        canNavigateBack = true,
        onNavigateBack = onNavigateBack,
        taskState = TaskVisualState.AGUARDANDO,
        taskDetail = "Implementação na Etapa 14"
    ) { innerPadding ->
        EmptyStageTwoBody(
            innerPadding = innerPadding,
            stageNotice = "Layout de Segurança e versões > Backups.",
            secondaryFeedback = secondaryNotice
        ) {
            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Snapshots disponíveis", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "Nenhum backup exportado no aplicativo ainda (Etapa 14).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Button(
                onClick = { secondaryNotice = "Exportação de backup entra na Etapa 14." },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Criar backup do projeto e configurações")
            }

            OutlinedButton(
                onClick = { secondaryNotice = "Restauração validada entra na Etapa 14." },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Restaurar backup")
            }
        }
    }
}
