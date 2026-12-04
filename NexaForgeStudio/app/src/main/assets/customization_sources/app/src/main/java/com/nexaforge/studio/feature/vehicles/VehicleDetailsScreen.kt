package com.nexaforge.studio.feature.vehicles

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nexaforge.studio.ui.components.NexaScreenScaffold
import com.nexaforge.studio.ui.components.SecondaryMenuAction
import com.nexaforge.studio.ui.components.TaskVisualState

@Composable
fun VehicleDetailsScreen(
    uiState: VehicleShowcaseUiState,
    onToggleFavorite: (String) -> Unit,
    onAttachVehiclePhoto: (String, Uri) -> Unit,
    onContactAttendant: () -> Unit,
    onConsumeExternalContactUri: () -> Unit,
    onSubmitLeadRequest: (
        type: VehicleLeadRequestType,
        requesterName: String,
        requesterContact: String,
        details: String
    ) -> Unit,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    var localNotice by rememberSaveable { mutableStateOf<String?>(null) }
    var activeLeadDialogType by rememberSaveable { mutableStateOf<VehicleLeadRequestType?>(null) }
    var requesterName by rememberSaveable { mutableStateOf("") }
    var requesterContact by rememberSaveable { mutableStateOf("") }
    var leadDetails by rememberSaveable { mutableStateOf("") }
    var selectedGalleryIndex by rememberSaveable(uiState.selectedVehicle?.id) { mutableIntStateOf(0) }

    val vehicle = uiState.selectedVehicle
    val cfg = uiState.storeConfig

    val openDocumentPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null && vehicle != null) {
            onAttachVehiclePhoto(vehicle.id, uri)
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null && vehicle != null) {
            onAttachVehiclePhoto(vehicle.id, uri)
        }
    }

    val launchVehiclePhotoImport: () -> Unit = {
        val launched = runCatching {
            photoPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        }
        if (launched.isFailure) {
            openDocumentPhotoLauncher.launch(arrayOf("image/*"))
        }
    }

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

    val gallerySlots: List<Pair<String, String?>> = if (vehicle == null) {
        emptyList()
    } else {
        val realSlots = vehicle.localPhotoPaths.mapIndexed { idx, path ->
            "Foto ${idx + 1}" to path
        }
        val angleSlots = vehicle.photoGalleryLabels.map { angle -> angle to null }
        (realSlots + angleSlots).ifEmpty { listOf("Vista frontal 3/4" to null) }
    }
    val safeGalleryIndex = selectedGalleryIndex.coerceIn(0, (gallerySlots.size - 1).coerceAtLeast(0))
    val activeSlot = gallerySlots.getOrNull(safeGalleryIndex)

    NexaScreenScaffold(
        title = vehicle?.headline ?: "Detalhes do veículo",
        helpText = "Confira fotos, características técnicas, itens de série e entre em contato direto com nossa equipe para solicitar avaliação do seu usado ou agendar visita presencial.",
        secondaryActions = listOf(
            SecondaryMenuAction("visit", VehicleShowcaseRepository.SCHEDULE_VISIT_CTA) {
                activeLeadDialogType = VehicleLeadRequestType.VISIT
            },
            SecondaryMenuAction("eval", VehicleShowcaseRepository.REQUEST_EVALUATION_CTA) {
                activeLeadDialogType = VehicleLeadRequestType.EVALUATION
            }
        ),
        canNavigateBack = true,
        onNavigateBack = onNavigateBack,
        taskState = TaskVisualState.AGUARDANDO,
        taskDetail = vehicle?.category?.label ?: "Detalhes"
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

            if (vehicle != null) {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column {
                        VehicleShowroomArtwork(
                            vehicle = vehicle,
                            angleLabel = activeSlot?.first ?: "Vista frontal 3/4",
                            localPhotoPath = activeSlot?.second,
                            height = 216.dp
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            gallerySlots.forEachIndexed { index, (label, _) ->
                                val selected = index == safeGalleryIndex
                                Box(
                                    modifier = Modifier
                                        .width(126.dp)
                                        .border(
                                            width = if (selected) 2.dp else 1.dp,
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.outlineVariant
                                            },
                                            shape = MaterialTheme.shapes.small
                                        )
                                        .clickable { selectedGalleryIndex = index }
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                            }
                        }
                        if (cfg.isSignedIn) {
                            OutlinedButton(
                                onClick = launchVehiclePhotoImport,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 10.dp, end = 10.dp, bottom = 10.dp)
                            ) {
                                Icon(Icons.Outlined.AddAPhoto, contentDescription = null)
                                Text(" Adicionar foto real do veículo", modifier = Modifier.padding(start = 6.dp))
                            }
                        }
                    }
                }

                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = vehicle.headline,
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = vehicle.priceDisplay,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            IconButton(onClick = { onToggleFavorite(vehicle.id) }) {
                                Icon(
                                    imageVector = if (vehicle.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                    contentDescription = "Favoritar veículo"
                                )
                            }
                        }

                        HorizontalDivider()
                        Text("Informações e características", style = MaterialTheme.typography.titleMedium)

                        SpecRow(label = "Categoria", value = vehicle.category.label)
                        SpecRow(label = "Ano", value = vehicle.year)
                        SpecRow(label = "Quilometragem", value = vehicle.mileageKm)
                        SpecRow(label = "Conjunto mecânico", value = vehicle.fuelAndTransmission)
                        SpecRow(label = "Cor", value = vehicle.colorName)

                        if (vehicle.features.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text("Equipamentos e destaques", style = MaterialTheme.typography.labelLarge)
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                vehicle.features.forEach { feat ->
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        shape = MaterialTheme.shapes.small,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = "• $feat",
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }
                        }

                        HorizontalDivider()
                        Text("Sobre este veículo", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = vehicle.description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("Nenhum veículo selecionado", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Selecione um veículo no catálogo para visualizar fotos e ficha técnica completa.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Atendimento da loja", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = if (cfg.isContactChannelConfigured) {
                            "${cfg.storeName} • Canal ativo: ${cfg.contactChannelType.label} (${cfg.contactDestination})"
                        } else {
                            "Nenhum canal externo configurado pelo proprietário ainda (configure na aba Atendimento > Acesso do Operador)."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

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

            if (uiState.requests.isNotEmpty()) {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("Solicitações registradas (${uiState.requests.size})", style = MaterialTheme.typography.titleMedium)
                        uiState.requests.take(5).forEach { req ->
                            Text(
                                text = "• ${req.type.label} (${req.vehicleHeadline}) — ${req.requesterName} • ${req.confirmationStatus}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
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
                    Text(
                        text = if (dialogType == VehicleLeadRequestType.EVALUATION) {
                            "Informe seus dados e detalhes do veículo para retorno da loja."
                        } else {
                            "Informe seus dados e dia/horário preferido para confirmação da loja."
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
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
}

@Composable
private fun SpecRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium
        )
    }
}
