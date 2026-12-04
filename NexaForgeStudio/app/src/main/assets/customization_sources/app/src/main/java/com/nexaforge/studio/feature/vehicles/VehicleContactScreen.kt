package com.nexaforge.studio.feature.vehicles

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.nexaforge.studio.ui.components.NexaScreenScaffold
import com.nexaforge.studio.ui.components.SecondaryMenuAction
import com.nexaforge.studio.ui.components.TaskVisualState

@Composable
fun VehicleContactScreen(
    uiState: VehicleShowcaseUiState,
    onContactAttendant: () -> Unit,
    onConsumeExternalContactUri: () -> Unit,
    onSubmitLeadRequest: (
        type: VehicleLeadRequestType,
        requesterName: String,
        requesterContact: String,
        details: String
    ) -> Unit,
    onConfigureStoreAndChannel: (
        storeName: String,
        operatorIdentifier: String,
        password: String?,
        channelType: StoreContactChannelType,
        destination: String
    ) -> Unit,
    onSignIn: (identifier: String, password: String) -> Unit,
    onSignOut: () -> Unit,
    bottomBar: @Composable () -> Unit
) {
    val context = LocalContext.current
    val cfg = uiState.storeConfig

    var localNotice by rememberSaveable { mutableStateOf<String?>(null) }
    var activeLeadDialogType by rememberSaveable { mutableStateOf<VehicleLeadRequestType?>(null) }
    var showOperatorPanel by rememberSaveable { mutableStateOf(false) }
    var showRecoveryDialog by rememberSaveable { mutableStateOf(false) }

    var requesterName by rememberSaveable { mutableStateOf("") }
    var requesterContact by rememberSaveable { mutableStateOf("") }
    var leadDetails by rememberSaveable { mutableStateOf("") }

    var storeNameInput by rememberSaveable(cfg.storeName) { mutableStateOf(cfg.storeName) }
    var operatorInput by rememberSaveable(cfg.operatorIdentifier) { mutableStateOf(cfg.operatorIdentifier) }
    var passwordInput by rememberSaveable { mutableStateOf("") }
    var selectedChannel by rememberSaveable(cfg.contactChannelType) { mutableStateOf(cfg.contactChannelType) }
    var channelDestinationInput by rememberSaveable(cfg.contactDestination) { mutableStateOf(cfg.contactDestination) }

    LaunchedEffect(uiState.pendingExternalContactUri) {
        val uriString = uiState.pendingExternalContactUri ?: return@LaunchedEffect
        val launched = runCatching {
            val action = if (uriString.startsWith("tel:")) Intent.ACTION_DIAL else Intent.ACTION_VIEW
            val intent = Intent(action, Uri.parse(uriString)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
        if (launched.isFailure) {
            localNotice = "Nenhum aplicativo instalado para abrir $uriString."
        }
        onConsumeExternalContactUri()
    }

    NexaScreenScaffold(
        title = "Atendimento e Contato",
        helpText = "Área dedicada ao cliente para falar com nossos atendentes, agendar visita ou solicitar avaliação do veículo, além do portal de operador da loja.",
        secondaryActions = listOf(
            SecondaryMenuAction("operator", "Acesso do Operador") {
                showOperatorPanel = !showOperatorPanel
            },
            SecondaryMenuAction("visit", VehicleShowcaseRepository.SCHEDULE_VISIT_CTA) {
                activeLeadDialogType = VehicleLeadRequestType.VISIT
            }
        ),
        taskState = TaskVisualState.AGUARDANDO,
        taskDetail = if (cfg.isContactChannelConfigured) cfg.contactChannelType.label else "Canal não configurado",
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
            val feedback = localNotice ?: uiState.statusMessage
            if (!feedback.isNullOrBlank()) {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = feedback,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Canal direto da loja", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = if (cfg.isContactChannelConfigured) {
                            "${cfg.storeName} • Canal ativo: ${cfg.contactChannelType.label} (${cfg.contactDestination})."
                        } else {
                            "O proprietário ainda não cadastrou telefone, WhatsApp, e-mail ou link real da loja. Você pode enviar uma solicitação abaixo ou configurar no Acesso do Operador."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = {
                            localNotice = null
                            onContactAttendant()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(VehicleShowcaseRepository.CONTACT_ATTENDANT_CTA)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = { activeLeadDialogType = VehicleLeadRequestType.EVALUATION },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(VehicleShowcaseRepository.REQUEST_EVALUATION_CTA)
                        }
                        OutlinedButton(
                            onClick = { activeLeadDialogType = VehicleLeadRequestType.VISIT },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(VehicleShowcaseRepository.SCHEDULE_VISIT_CTA)
                        }
                    }
                }
            }

            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Solicitações registradas (${uiState.requests.size})",
                        style = MaterialTheme.typography.titleMedium
                    )
                    if (uiState.requests.isEmpty()) {
                        Text(
                            text = "Nenhuma solicitação registrada ainda nesta loja.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        uiState.requests.take(8).forEach { req ->
                            Text(
                                text = "• ${req.type.label}: ${req.vehicleHeadline} — ${req.requesterName} (${req.requesterContact})",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                text = "  ${req.confirmationStatus}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Acesso do Operador (Entrada / Login)", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = if (cfg.isSignedIn) {
                                    "Operador autenticado (${cfg.operatorIdentifier})"
                                } else {
                                    "Área do proprietário para configurar canal oficial e gerenciar estoque"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = { showOperatorPanel = !showOperatorPanel }) {
                            Text(if (showOperatorPanel) "Ocultar" else "Abrir")
                        }
                    }

                    if (showOperatorPanel) {
                        HorizontalDivider()
                        if (!cfg.hasConfiguredPassword || cfg.isSignedIn) {
                            OutlinedTextField(
                                value = storeNameInput,
                                onValueChange = { storeNameInput = it },
                                label = { Text("Nome da loja") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = operatorInput,
                                onValueChange = { operatorInput = it },
                                label = { Text("Operador / E-mail da loja") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = passwordInput,
                                onValueChange = { passwordInput = it },
                                label = {
                                    Text(
                                        if (cfg.hasConfiguredPassword) "Nova senha (opcional)"
                                        else "Definir senha da loja"
                                    )
                                },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Text("Canal oficial de atendimento", style = MaterialTheme.typography.labelLarge)
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                StoreContactChannelType.entries.forEach { ch ->
                                    FilterChip(
                                        selected = selectedChannel == ch,
                                        onClick = { selectedChannel = ch },
                                        label = { Text(ch.label) }
                                    )
                                }
                            }
                            if (selectedChannel != StoreContactChannelType.UNCONFIGURED) {
                                OutlinedTextField(
                                    value = channelDestinationInput,
                                    onValueChange = { channelDestinationInput = it },
                                    label = { Text("Destino real (${selectedChannel.label})") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            Button(
                                onClick = {
                                    localNotice = null
                                    onConfigureStoreAndChannel(
                                        storeNameInput,
                                        operatorInput,
                                        passwordInput.takeIf { it.isNotBlank() },
                                        selectedChannel,
                                        channelDestinationInput
                                    )
                                    passwordInput = ""
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Salvar canal e autenticar operador")
                            }

                            if (cfg.isSignedIn) {
                                OutlinedButton(
                                    onClick = onSignOut,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Encerrar sessão do operador")
                                }
                            }
                        } else {
                            OutlinedTextField(
                                value = operatorInput,
                                onValueChange = { operatorInput = it },
                                label = { Text("Acesso / E-mail") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = passwordInput,
                                onValueChange = { passwordInput = it },
                                label = { Text("Senha") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = {
                                    localNotice = null
                                    onSignIn(operatorInput, passwordInput)
                                    passwordInput = ""
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Entrar como operador")
                            }
                            TextButton(
                                onClick = { showRecoveryDialog = true },
                                modifier = Modifier.align(Alignment.End)
                            ) {
                                Text("Recuperar acesso")
                            }
                        }
                    }
                }
            }
        }
    }

    val dialogType = activeLeadDialogType
    if (dialogType != null) {
        AlertDialog(
            onDismissRequest = { activeLeadDialogType = null },
            title = {
                Text(
                    if (dialogType == VehicleLeadRequestType.EVALUATION) {
                        VehicleShowcaseRepository.REQUEST_EVALUATION_CTA
                    } else {
                        VehicleShowcaseRepository.SCHEDULE_VISIT_CTA
                    }
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = requesterName,
                        onValueChange = { requesterName = it },
                        label = { Text("Seu nome") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = requesterContact,
                        onValueChange = { requesterContact = it },
                        label = { Text("Telefone ou e-mail para retorno") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = leadDetails,
                        onValueChange = { leadDetails = it },
                        label = {
                            Text(
                                if (dialogType == VehicleLeadRequestType.EVALUATION) "Modelo/ano para avaliação"
                                else "Data e período preferido"
                            )
                        },
                        minLines = 2
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        activeLeadDialogType = null
                        onSubmitLeadRequest(dialogType, requesterName, requesterContact, leadDetails)
                        requesterName = ""
                        requesterContact = ""
                        leadDetails = ""
                    }
                ) { Text("Registrar solicitação") }
            },
            dismissButton = {
                TextButton(onClick = { activeLeadDialogType = null }) { Text("Cancelar") }
            }
        )
    }

    if (showRecoveryDialog) {
        AlertDialog(
            onDismissRequest = { showRecoveryDialog = false },
            title = { Text("Recuperação de acesso da loja") },
            text = {
                Text(
                    "As credenciais do operador da loja são protegidas localmente por hash SHA-256 sem servidores externos."
                )
            },
            confirmButton = {
                TextButton(onClick = { showRecoveryDialog = false }) { Text("Entendi") }
            }
        )
    }
}
