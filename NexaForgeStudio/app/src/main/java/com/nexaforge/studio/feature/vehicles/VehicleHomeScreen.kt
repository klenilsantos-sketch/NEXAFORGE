package com.nexaforge.studio.feature.vehicles

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.SupportAgent
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nexaforge.studio.ui.components.NexaScreenScaffold
import com.nexaforge.studio.ui.components.SecondaryMenuAction
import com.nexaforge.studio.ui.components.TaskVisualState

@Composable
fun VehicleHomeScreen(
    uiState: VehicleShowcaseUiState,
    onOpenCatalogWithCategory: (VehicleCategory) -> Unit,
    onOpenDetails: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onOpenContact: () -> Unit,
    onOpenStoreSettings: () -> Unit,
    bottomBar: @Composable () -> Unit
) {
    val cfg = uiState.storeConfig
    val prefs = cfg.uiPreferences
    var homeNotice by rememberSaveable { mutableStateOf<String?>(null) }

    NexaScreenScaffold(
        title = cfg.storeName.ifBlank { "Vitrine Automotiva" },
        helpText = "Página inicial comercial da loja de veículos. Explore os destaques do estoque, filtre categorias no catálogo completo, veja fotos e especificações técnicas ou fale diretamente com nossa equipe de atendimento.",
        secondaryActions = listOf(
            SecondaryMenuAction("catalog", "Explorar catálogo completo") {
                onOpenCatalogWithCategory(VehicleCategory.ALL)
            },
            SecondaryMenuAction("contact", "Atendimento e contato") {
                onOpenContact()
            },
            SecondaryMenuAction("store_settings", "Configurações da loja") {
                onOpenStoreSettings()
            }
        ),
        taskState = TaskVisualState.AGUARDANDO,
        taskDetail = "${uiState.totalCatalogCount} veículo(s) no showroom",
        bottomBar = bottomBar
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            val feedback = homeNotice ?: uiState.statusMessage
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

            if (prefs.highlightFeaturedBanner) {
                ElevatedCard(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.elevatedCardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = cfg.storeName.ifBlank { "Vitrine Automotiva" },
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = prefs.storeTagline,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = "Estoque disponível: ${uiState.totalCatalogCount} veículo(s) • Atendimento direto e avaliação presencial.",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { onOpenCatalogWithCategory(VehicleCategory.ALL) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.DirectionsCar, contentDescription = null)
                                Text(" Ver catálogo", modifier = Modifier.padding(start = 4.dp))
                            }
                            FilledTonalButton(
                                onClick = onOpenContact,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.SupportAgent, contentDescription = null)
                                Text(" Atendimento", modifier = Modifier.padding(start = 4.dp))
                            }
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Categorias do showroom",
                    style = MaterialTheme.typography.titleMedium
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VehicleCategory.entries.forEach { category ->
                        FilterChip(
                            selected = uiState.selectedCategory == category,
                            onClick = { onOpenCatalogWithCategory(category) },
                            label = { Text(category.label) }
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Destaques da loja",
                    style = MaterialTheme.typography.titleMedium
                )
                OutlinedButton(onClick = { onOpenCatalogWithCategory(VehicleCategory.ALL) }) {
                    Text("Ver todos (${uiState.totalCatalogCount})")
                }
            }

            val featuredList = uiState.featuredVehicles
            if (featuredList.isEmpty()) {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Nenhum veículo em destaque no momento", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Acesse o catálogo completo ou entre como operador na aba Atendimento para cadastrar novos veículos.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                featuredList.forEach { vehicle ->
                    StoreVehicleShowcaseCard(
                        vehicle = vehicle,
                        showMileage = prefs.showMileageInCards,
                        onOpenDetails = { onOpenDetails(vehicle.id) },
                        onToggleFavorite = { onToggleFavorite(vehicle.id) }
                    )
                }
            }

            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Quer avaliar seu usado ou agendar uma visita?",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = if (cfg.isContactChannelConfigured) {
                            "Canal oficial configurado: ${cfg.contactChannelType.label} (${cfg.contactDestination})."
                        } else {
                            "Nossa equipe responde solicitações de avaliação e visitas diretamente pela área de Atendimento."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FilledTonalButton(
                        onClick = onOpenContact,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(VehicleShowcaseRepository.CONTACT_ATTENDANT_CTA)
                    }
                }
            }
        }
    }
}

@Composable
internal fun StoreVehicleShowcaseCard(
    vehicle: VehicleListing,
    showMileage: Boolean,
    onOpenDetails: () -> Unit,
    onToggleFavorite: () -> Unit,
    trailingAction: (@Composable () -> Unit)? = null
) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column {
            VehicleShowroomArtwork(
                vehicle = vehicle,
                angleLabel = vehicle.photoGalleryLabels.firstOrNull() ?: "Vista frontal 3/4",
                localPhotoPath = vehicle.localPhotoPaths.firstOrNull(),
                height = 152.dp
            )
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = vehicle.headline,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (showMileage) {
                                "Ano ${vehicle.year} • ${vehicle.mileageKm}"
                            } else {
                                "Ano ${vehicle.year}"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onToggleFavorite) {
                        Icon(
                            imageVector = if (vehicle.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = "Favoritar"
                        )
                    }
                }

                Text(
                    text = vehicle.priceDisplay,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    text = vehicle.fuelAndTransmission,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (vehicle.features.isNotEmpty()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        vehicle.features.take(4).forEach { feature ->
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = MaterialTheme.shapes.small
                            ) {
                                Text(
                                    text = feature,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onOpenDetails,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Ver detalhes")
                    }
                    if (trailingAction != null) {
                        trailingAction()
                    }
                }
            }
        }
    }
}
