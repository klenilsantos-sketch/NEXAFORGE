package com.nexaforge.studio.feature.vehicles

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nexaforge.studio.core.diagnostics.AppDiagnosticsCenter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class VehicleShowcaseUiState(
    val storeConfig: StoreShowcaseConfig = StoreShowcaseConfig(),
    val searchQuery: String = "",
    val selectedCategory: VehicleCategory = VehicleCategory.ALL,
    val favoritesOnly: Boolean = false,
    val vehicles: List<VehicleListing> = emptyList(),
    val featuredVehicles: List<VehicleListing> = emptyList(),
    val totalCatalogCount: Int = 0,
    val selectedVehicle: VehicleListing? = null,
    val requests: List<VehicleCommercialRequest> = emptyList(),
    val storeBackups: List<StoreBackupRecord> = emptyList(),
    val lastStoreBackup: StoreBackupRecord? = null,
    val internalStudioUnlocked: Boolean = false,
    val pendingExternalContactUri: String? = null,
    val statusMessage: String? = null
)

class VehicleShowcaseViewModel(
    private val repository: VehicleShowcaseRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(VehicleShowcaseUiState())
    val uiState: StateFlow<VehicleShowcaseUiState> = _uiState.asStateFlow()

    init {
        refreshAll()
    }

    fun refreshAll(notice: String? = null) {
        viewModelScope.launch {
            val current = _uiState.value
            val loaded = withContext(Dispatchers.IO) {
                val cfg = repository.getStoreConfig()
                val allItems = repository.listVehicles()
                val filteredItems = repository.listVehicles(
                    query = current.searchQuery,
                    category = current.selectedCategory,
                    favoritesOnly = current.favoritesOnly
                )
                val reqs = repository.listCommercialRequests()
                val backups = repository.listStoreBackups()
                StoreLoadedSnapshot(
                    config = cfg,
                    allItems = allItems,
                    filteredItems = filteredItems,
                    requests = reqs,
                    backups = backups
                )
            }
            val preservedSelection = current.selectedVehicle?.let { prev ->
                loaded.allItems.firstOrNull { it.id == prev.id }
            } ?: loaded.filteredItems.firstOrNull() ?: loaded.allItems.firstOrNull()

            val featured = loaded.allItems.filter { it.isFeatured }.ifEmpty { loaded.allItems.take(2) }

            _uiState.update {
                it.copy(
                    storeConfig = loaded.config,
                    vehicles = loaded.filteredItems,
                    featuredVehicles = featured,
                    totalCatalogCount = loaded.allItems.size,
                    selectedVehicle = preservedSelection,
                    requests = loaded.requests,
                    storeBackups = loaded.backups,
                    lastStoreBackup = loaded.backups.firstOrNull() ?: it.lastStoreBackup,
                    statusMessage = notice ?: it.statusMessage
                )
            }
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        refreshAll()
    }

    fun selectCategory(category: VehicleCategory) {
        _uiState.update { it.copy(selectedCategory = category) }
        refreshAll()
    }

    fun toggleFavoritesFilter() {
        _uiState.update { it.copy(favoritesOnly = !it.favoritesOnly) }
        refreshAll()
    }

    fun selectVehicle(vehicleId: String?) {
        val chosen = if (vehicleId == null) {
            null
        } else {
            _uiState.value.vehicles.firstOrNull { it.id == vehicleId }
                ?: _uiState.value.featuredVehicles.firstOrNull { it.id == vehicleId }
        }
        _uiState.update { it.copy(selectedVehicle = chosen, statusMessage = null) }
    }

    fun updateStoreUiPreferences(preferences: StoreUiPreferences) {
        viewModelScope.launch {
            val cfg = withContext(Dispatchers.IO) {
                repository.updateStoreUiPreferences(preferences)
            }
            _uiState.update {
                it.copy(
                    storeConfig = cfg,
                    statusMessage = "Configurações visuais da loja atualizadas."
                )
            }
        }
    }

    fun configureStoreAndChannel(
        storeName: String,
        operatorIdentifier: String,
        password: String?,
        channelType: StoreContactChannelType,
        destination: String
    ) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                repository.configureStoreOperatorAndChannel(
                    storeName = storeName,
                    operatorIdentifier = operatorIdentifier,
                    operatorPassword = password,
                    channelType = channelType,
                    contactDestination = destination
                )
            }
            res.onSuccess { cfg ->
                _uiState.update {
                    it.copy(
                        storeConfig = cfg,
                        statusMessage = "Configuração da loja salva e acesso autenticado."
                    )
                }
            }.onFailure { err ->
                val msg = err.message ?: "Falha ao configurar dados da loja."
                AppDiagnosticsCenter.reportError(
                    title = "Erro ao salvar configuração da loja",
                    whereHappened = "VehicleShowcaseViewModel.configureStoreAndChannel",
                    moment = "Configuração do canal '${channelType.label}' na Loja",
                    whatCaused = msg,
                    triggeringCall = "VehicleShowcaseViewModel.configureStoreAndChannel()",
                    throwable = err
                )
                _uiState.update {
                    it.copy(statusMessage = msg)
                }
            }
        }
    }

    fun signInOperator(identifier: String, password: String) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                repository.signInOperator(identifier, password)
            }
            res.onSuccess { cfg ->
                _uiState.update {
                    it.copy(
                        storeConfig = cfg,
                        statusMessage = "Sessão autenticada na loja (${cfg.storeName})."
                    )
                }
            }.onFailure { err ->
                val msg = err.message ?: "Credenciais inválidas."
                AppDiagnosticsCenter.reportError(
                    title = "Falha de autenticação do operador",
                    whereHappened = "VehicleShowcaseViewModel.signInOperator",
                    moment = "Login na aba Atendimento",
                    whatCaused = msg,
                    triggeringCall = "VehicleShowcaseViewModel.signInOperator()",
                    throwable = err
                )
                _uiState.update {
                    it.copy(statusMessage = msg)
                }
            }
        }
    }

    fun signOutOperator() {
        viewModelScope.launch {
            val cfg = withContext(Dispatchers.IO) { repository.signOutOperator() }
            _uiState.update {
                it.copy(
                    storeConfig = cfg,
                    statusMessage = "Sessão do operador encerrada."
                )
            }
        }
    }

    fun addVehicleListing(
        brand: String,
        model: String,
        year: String,
        mileageKm: String,
        priceDisplay: String,
        fuelAndTransmission: String,
        category: VehicleCategory = VehicleCategory.SUV,
        colorName: String = "Prata",
        featuresCsv: String = "",
        description: String
    ) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                repository.addVehicle(
                    brand = brand,
                    model = model,
                    year = year,
                    mileageKm = mileageKm,
                    priceDisplay = priceDisplay,
                    fuelAndTransmission = fuelAndTransmission,
                    category = category,
                    colorName = colorName,
                    featuresCsv = featuresCsv,
                    description = description
                )
            }
            res.onSuccess { created ->
                _uiState.update { it.copy(selectedVehicle = created) }
                refreshAll(notice = "Veículo '${created.headline}' adicionado ao catálogo da loja.")
            }.onFailure { err ->
                val msg = err.message ?: "Dados do veículo inválidos."
                AppDiagnosticsCenter.reportError(
                    title = "Erro ao cadastrar veículo no catálogo",
                    whereHappened = "VehicleShowcaseViewModel.addVehicleListing",
                    moment = "Validação/gravação do veículo '$brand $model'",
                    whatCaused = msg,
                    triggeringCall = "VehicleShowcaseViewModel.addVehicleListing()",
                    throwable = err
                )
                _uiState.update { it.copy(statusMessage = msg) }
            }
        }
    }

    fun attachVehiclePhoto(context: Context, vehicleId: String, uri: Uri) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                repository.attachVehiclePhotoFromUri(context, vehicleId, uri)
            }
            res.onSuccess { updatedVehicle ->
                _uiState.update { it.copy(selectedVehicle = updatedVehicle) }
                refreshAll(notice = "Foto adicionada à galeria de ${updatedVehicle.headline}.")
            }.onFailure { err ->
                val msg = err.message ?: "Falha ao anexar foto do veículo."
                AppDiagnosticsCenter.reportError(
                    title = "Erro ao anexar foto do veículo",
                    whereHappened = "VehicleShowcaseViewModel.attachVehiclePhoto",
                    moment = "Importação de foto da galeria para veículo '$vehicleId'",
                    whatCaused = msg,
                    triggeringCall = "VehicleShowcaseViewModel.attachVehiclePhoto(vehicleId=$vehicleId)",
                    throwable = err
                )
                _uiState.update { it.copy(statusMessage = msg) }
            }
        }
    }

    fun toggleFavorite(vehicleId: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repository.toggleFavorite(vehicleId) }
            refreshAll()
        }
    }

    fun deleteVehicle(vehicleId: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repository.deleteVehicle(vehicleId) }
            refreshAll(notice = "Veículo removido do catálogo da loja.")
        }
    }

    fun requestContactWithAttendant() {
        val state = _uiState.value
        val cfg = state.storeConfig
        val headline = state.selectedVehicle?.headline ?: "Veículo da vitrine"
        val uri = repository.buildContactUriString(cfg, headline)
        if (uri == null) {
            _uiState.update {
                it.copy(
                    pendingExternalContactUri = null,
                    statusMessage = "Nenhum canal real configurado pelo proprietário ainda (configure na aba Atendimento > Acesso do Operador)."
                )
            }
        } else {
            _uiState.update {
                it.copy(
                    pendingExternalContactUri = uri,
                    statusMessage = "Abrindo canal configurado (${cfg.contactChannelType.label})."
                )
            }
        }
    }

    fun consumePendingExternalContactUri() {
        _uiState.update { it.copy(pendingExternalContactUri = null) }
    }

    fun submitLeadRequest(
        type: VehicleLeadRequestType,
        requesterName: String,
        requesterContact: String,
        details: String
    ) {
        val selected = _uiState.value.selectedVehicle
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                repository.submitCommercialRequest(
                    type = type,
                    vehicleId = selected?.id ?: "sem_veiculo",
                    vehicleHeadline = selected?.headline ?: "Consulta geral da vitrine",
                    requesterName = requesterName,
                    requesterContact = requesterContact,
                    details = details
                )
            }
            res.onSuccess { req ->
                refreshAll(notice = "${req.type.label} registrada: ${req.confirmationStatus}.")
            }.onFailure { err ->
                val msg = err.message ?: "Preencha os campos obrigatórios."
                AppDiagnosticsCenter.reportError(
                    title = "Erro ao registrar solicitação comercial",
                    whereHappened = "VehicleShowcaseViewModel.submitLeadRequest",
                    moment = "Envio de '${type.label}' na vitrine",
                    whatCaused = msg,
                    triggeringCall = "VehicleShowcaseViewModel.submitLeadRequest(type=$type)",
                    throwable = err
                )
                _uiState.update { it.copy(statusMessage = msg) }
            }
        }
    }

    /**
     * Único portão autorizado para transição da loja comercial para a Área Interna do NexaForge Studio:
     * Configurações da loja -> Fazer Backup -> Área Interna.
     */
    fun executeStoreBackupAndUnlockInternalStudio(onUnlocked: () -> Unit) {
        viewModelScope.launch {
            val backupResult = withContext(Dispatchers.IO) {
                runCatching { repository.createStoreBackupSnapshot() }
            }
            backupResult.onSuccess { record ->
                val allBackups = withContext(Dispatchers.IO) { repository.listStoreBackups() }
                _uiState.update {
                    it.copy(
                        lastStoreBackup = record,
                        storeBackups = allBackups,
                        internalStudioUnlocked = true,
                        statusMessage = "Backup da loja salvo (SHA-256 ${record.sha256.take(10)}...). Abrindo NexaForge Studio."
                    )
                }
                onUnlocked()
            }.onFailure { err ->
                val msg = err.message ?: "Falha ao executar backup da loja."
                AppDiagnosticsCenter.reportError(
                    title = "Falha ao criar backup da loja",
                    whereHappened = "VehicleShowcaseViewModel.executeStoreBackupAndUnlockInternalStudio",
                    moment = "Execução do backup preventivo SHA-256",
                    whatCaused = msg,
                    triggeringCall = "VehicleShowcaseViewModel.executeStoreBackupAndUnlockInternalStudio()",
                    throwable = err
                )
                _uiState.update {
                    it.copy(
                        internalStudioUnlocked = false,
                        statusMessage = msg
                    )
                }
            }
        }
    }

    fun lockAndReturnToStore() {
        _uiState.update {
            it.copy(
                internalStudioUnlocked = false,
                statusMessage = null
            )
        }
    }

    private data class StoreLoadedSnapshot(
        val config: StoreShowcaseConfig,
        val allItems: List<VehicleListing>,
        val filteredItems: List<VehicleListing>,
        val requests: List<VehicleCommercialRequest>,
        val backups: List<StoreBackupRecord>
    )

    class Factory(
        private val repository: VehicleShowcaseRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return VehicleShowcaseViewModel(repository) as T
        }
    }
}
