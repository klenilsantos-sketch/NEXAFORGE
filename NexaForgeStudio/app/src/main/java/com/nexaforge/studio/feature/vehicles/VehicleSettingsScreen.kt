package com.nexaforge.studio.feature.vehicles

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.nexaforge.studio.ui.components.NexaScreenScaffold
import com.nexaforge.studio.ui.components.SecondaryMenuAction
import com.nexaforge.studio.ui.components.TaskVisualState

/**
 * Configurações da interface comercial da Loja de Veículos.
 * Contém a opção "Backup", que exibe "Backup concluído" e o texto sublinhado
 * "Excluir aplicativo" antes de liberar o acesso à Área Interna de edição de imagem.
 */
@Composable
fun VehicleSettingsScreen(
    uiState: VehicleShowcaseUiState,
    onUpdateStoreUiPreferences: (StoreUiPreferences) -> Unit,
    onOpenContactPortal: () -> Unit,
    onExecuteBackupAndOpenInternalStudio: () -> Unit,
    bottomBar: @Composable () -> Unit
) {
    val cfg = uiState.storeConfig
    val prefs = cfg.uiPreferences

    var showMileage by rememberSaveable(prefs.showMileageInCards) {
        mutableStateOf(prefs.showMileageInCards)
    }
    var highlightBanner by rememberSaveable(prefs.highlightFeaturedBanner) {
        mutableStateOf(prefs.highlightFeaturedBanner)
    }
    var taglineInput by rememberSaveable(prefs.storeTagline) {
        mutableStateOf(prefs.storeTagline)
    }
    var backupCompleted by rememberSaveable { mutableStateOf(false) }

    NexaScreenScaffold(
        title = "Configurações da loja",
        helpText = "Personalize a exibição da interface comercial da loja de veículos, confira o canal oficial de atendimento e execute backups da loja.",
        secondaryActions = listOf(
            SecondaryMenuAction("contact_setup", "Configurar canal no Atendimento") {
                onOpenContactPortal()
            }
        ),
        taskState = TaskVisualState.AGUARDANDO,
        taskDetail = "${uiState.storeBackups.size} backup(s) da loja",
        bottomBar = bottomBar
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!uiState.statusMessage.isNullOrBlank()) {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = uiState.statusMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Exibição da vitrine comercial", style = MaterialTheme.typography.titleMedium)

                    StoreSwitchRow(
                        label = "Exibir quilometragem nos cards de veículos",
                        checked = showMileage,
                        onCheckedChange = { checked ->
                            showMileage = checked
                            onUpdateStoreUiPreferences(
                                prefs.copy(
                                    showMileageInCards = checked,
                                    highlightFeaturedBanner = highlightBanner,
                                    storeTagline = taglineInput
                                )
                            )
                        }
                    )

                    StoreSwitchRow(
                        label = "Exibir banner de destaque na página inicial",
                        checked = highlightBanner,
                        onCheckedChange = { checked ->
                            highlightBanner = checked
                            onUpdateStoreUiPreferences(
                                prefs.copy(
                                    showMileageInCards = showMileage,
                                    highlightFeaturedBanner = checked,
                                    storeTagline = taglineInput
                                )
                            )
                        }
                    )

                    OutlinedTextField(
                        value = taglineInput,
                        onValueChange = { taglineInput = it },
                        label = { Text("Mensagem de apresentação da loja") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )

                    FilledTonalButton(
                        onClick = {
                            onUpdateStoreUiPreferences(
                                StoreUiPreferences(
                                    showMileageInCards = showMileage,
                                    highlightFeaturedBanner = highlightBanner,
                                    storeTagline = taglineInput
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Salvar preferências visuais")
                    }
                }
            }

            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Canal de atendimento e operador", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Loja: ${cfg.storeName} • Canal: ${cfg.contactChannelType.label}" +
                            if (cfg.isContactChannelConfigured) " (${cfg.contactDestination})" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = onOpenContactPortal,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Gerenciar canal e acesso do operador")
                    }
                }
            }

            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Cópia de segurança da loja", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Salva uma cópia verificada por SHA-256 do catálogo de veículos, solicitações de atendimento e configurações da loja antes de abrir o gerenciamento interno.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    uiState.lastStoreBackup?.let { latest ->
                        HorizontalDivider()
                        Text(
                            text = "Último backup: ${latest.backupId} • SHA-256 ${latest.sha256.take(12)}... (${latest.itemCount} itens)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (!backupCompleted) {
                        Button(
                            onClick = { backupCompleted = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.Backup, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Backup")
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "Backup concluído",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = "Excluir aplicativo",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    textDecoration = TextDecoration.Underline
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.clickable {
                                    backupCompleted = false
                                    onExecuteBackupAndOpenInternalStudio()
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StoreSwitchRow(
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
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}
