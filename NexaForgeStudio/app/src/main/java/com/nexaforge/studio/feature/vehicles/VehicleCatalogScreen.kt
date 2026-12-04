package com.nexaforge.studio.feature.vehicles

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nexaforge.studio.ui.components.NexaScreenScaffold
import com.nexaforge.studio.ui.components.SecondaryMenuAction
import com.nexaforge.studio.ui.components.TaskVisualState

@Composable
fun VehicleCatalogScreen(
    uiState: VehicleShowcaseUiState,
    onSearchQueryChange: (String) -> Unit,
    onSelectCategory: (VehicleCategory) -> Unit,
    onToggleFavoritesOnly: () -> Unit,
    onToggleFavorite: (String) -> Unit,
    onOpenDetails: (String) -> Unit,
    onAddVehicle: (
        brand: String,
        model: String,
        year: String,
        mileageKm: String,
        priceDisplay: String,
        fuelAndTransmission: String,
        category: VehicleCategory,
        colorName: String,
        featuresCsv: String,
        description: String
    ) -> Unit,
    onDeleteVehicle: (String) -> Unit,
    onOpenContact: () -> Unit,
    bottomBar: @Composable () -> Unit
) {
    val cfg = uiState.storeConfig
    var showAddVehicleDialog by rememberSaveable { mutableStateOf(false) }
    var catalogNotice by rememberSaveable { mutableStateOf<String?>(null) }

    var brandInput by rememberSaveable { mutableStateOf("") }
    var modelInput by rememberSaveable { mutableStateOf("") }
    var yearInput by rememberSaveable { mutableStateOf("") }
    var mileageInput by rememberSaveable { mutableStateOf("") }
    var priceInput by rememberSaveable { mutableStateOf("") }
    var specInput by rememberSaveable { mutableStateOf("") }
    var colorInput by rememberSaveable { mutableStateOf("Prata") }
    var featuresCsvInput by rememberSaveable { mutableStateOf("") }
    var descInput by rememberSaveable { mutableStateOf("") }
    var categoryInput by rememberSaveable { mutableStateOf(VehicleCategory.SUV) }

    NexaScreenScaffold(
        title = "Catálogo de Veículos",
        helpText = "Pesquise veículos por marca, modelo ou ano, filtre por categoria e favorite carros para comparar antes de agendar visita.",
        secondaryActions = listOf(
            SecondaryMenuAction("fav", if (uiState.favoritesOnly) "Mostrar todos" else "Somente favoritos") {
                onToggleFavoritesOnly()
            },
            SecondaryMenuAction("add", "Cadastrar veículo (operador)") {
                if (cfg.isSignedIn) {
                    showAddVehicleDialog = true
                } else {
                    catalogNotice = "Entre como operador na aba Atendimento > Acesso do Operador para cadastrar novos veículos."
                }
            }
        ),
        taskState = TaskVisualState.AGUARDANDO,
        taskDetail = "${uiState.vehicles.size} exibido(s) de ${uiState.totalCatalogCount}",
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
            val feedback = catalogNotice ?: uiState.statusMessage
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

            OutlinedTextField(
                value = uiState.searchQuery,
                onValueChange = onSearchQueryChange,
                label = { Text("Buscar por marca, modelo ou ano") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VehicleCategory.entries.forEach { category ->
                    FilterChip(
                        selected = uiState.selectedCategory == category,
                        onClick = { onSelectCategory(category) },
                        label = { Text(category.label) }
                    )
                }
                FilterChip(
                    selected = uiState.favoritesOnly,
                    onClick = onToggleFavoritesOnly,
                    label = { Text("Favoritos") }
                )
            }

            if (cfg.isSignedIn) {
                OutlinedButton(
                    onClick = { showAddVehicleDialog = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null)
                    Text(" Cadastrar novo veículo no catálogo", modifier = Modifier.padding(start = 6.dp))
                }
            }

            if (uiState.vehicles.isEmpty()) {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Nenhum veículo encontrado para este filtro", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Limpe a busca, selecione 'Todos' nas categorias ou fale com nossa equipe para verificar novas entradas.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(
                            onClick = {
                                onSearchQueryChange("")
                                onSelectCategory(VehicleCategory.ALL)
                                if (uiState.favoritesOnly) onToggleFavoritesOnly()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Limpar filtros")
                        }
                        OutlinedButton(
                            onClick = onOpenContact,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(VehicleShowcaseRepository.CONTACT_ATTENDANT_CTA)
                        }
                    }
                }
            } else {
                uiState.vehicles.forEach { vehicle ->
                    StoreVehicleShowcaseCard(
                        vehicle = vehicle,
                        showMileage = cfg.uiPreferences.showMileageInCards,
                        onOpenDetails = { onOpenDetails(vehicle.id) },
                        onToggleFavorite = { onToggleFavorite(vehicle.id) },
                        trailingAction = if (cfg.isSignedIn) {
                            {
                                OutlinedButton(onClick = { onDeleteVehicle(vehicle.id) }) {
                                    Text("Remover")
                                }
                            }
                        } else {
                            null
                        }
                    )
                }
            }
        }
    }

    if (showAddVehicleDialog) {
        AlertDialog(
            onDismissRequest = { showAddVehicleDialog = false },
            title = { Text("Cadastrar veículo na loja") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(value = brandInput, onValueChange = { brandInput = it }, label = { Text("Marca / Nome") }, singleLine = true)
                    OutlinedTextField(value = modelInput, onValueChange = { modelInput = it }, label = { Text("Versão / Modelo") }, singleLine = true)
                    Text("Categoria", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        VehicleCategory.entries.filter { it != VehicleCategory.ALL }.forEach { cat ->
                            FilterChip(
                                selected = categoryInput == cat,
                                onClick = { categoryInput = cat },
                                label = { Text(cat.label) }
                            )
                        }
                    }
                    OutlinedTextField(value = yearInput, onValueChange = { yearInput = it }, label = { Text("Ano") }, singleLine = true)
                    OutlinedTextField(value = mileageInput, onValueChange = { mileageInput = it }, label = { Text("Quilometragem") }, singleLine = true)
                    OutlinedTextField(value = priceInput, onValueChange = { priceInput = it }, label = { Text("Preço anunciado") }, singleLine = true)
                    OutlinedTextField(value = colorInput, onValueChange = { colorInput = it }, label = { Text("Cor") }, singleLine = true)
                    OutlinedTextField(value = specInput, onValueChange = { specInput = it }, label = { Text("Motor / Câmbio") }, singleLine = true)
                    OutlinedTextField(
                        value = featuresCsvInput,
                        onValueChange = { featuresCsvInput = it },
                        label = { Text("Itens e características (separados por vírgula)") },
                        singleLine = true
                    )
                    OutlinedTextField(value = descInput, onValueChange = { descInput = it }, label = { Text("Descrição comercial") }, minLines = 2)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showAddVehicleDialog = false
                        onAddVehicle(
                            brandInput,
                            modelInput,
                            yearInput,
                            mileageInput,
                            priceInput,
                            specInput,
                            categoryInput,
                            colorInput,
                            featuresCsvInput,
                            descInput
                        )
                        brandInput = ""
                        modelInput = ""
                        yearInput = ""
                        mileageInput = ""
                        priceInput = ""
                        specInput = ""
                        colorInput = "Prata"
                        featuresCsvInput = ""
                        descInput = ""
                    }
                ) { Text("Salvar no catálogo") }
            },
            dismissButton = {
                TextButton(onClick = { showAddVehicleDialog = false }) { Text("Cancelar") }
            }
        )
    }
}
