package com.nexaforge.studio.feature.vehicles

enum class StoreContactChannelType(val label: String) {
    UNCONFIGURED("Não configurado"),
    WHATSAPP("WhatsApp da loja"),
    PHONE("Telefone"),
    EMAIL("E-mail"),
    WEB_LINK("Link oficial de atendimento")
}

enum class VehicleLeadRequestType(val label: String) {
    EVALUATION("Avaliação do veículo"),
    VISIT("Agendamento de visita")
}

enum class VehicleCategory(val label: String) {
    ALL("Todos"),
    SUV("SUV"),
    SEDAN("Sedan"),
    HATCH("Hatch"),
    PICAPE("Picape")
}

data class StoreUiPreferences(
    val showMileageInCards: Boolean = true,
    val highlightFeaturedBanner: Boolean = true,
    val storeTagline: String = "Showroom multimarcas com atendimento direto e avaliação transparente."
)

data class StoreShowcaseConfig(
    val storeName: String = "Vitrine Automotiva",
    val operatorIdentifier: String = "",
    val hasConfiguredPassword: Boolean = false,
    val contactChannelType: StoreContactChannelType = StoreContactChannelType.UNCONFIGURED,
    val contactDestination: String = "",
    val isSignedIn: Boolean = false,
    val uiPreferences: StoreUiPreferences = StoreUiPreferences()
) {
    val isContactChannelConfigured: Boolean
        get() = contactChannelType != StoreContactChannelType.UNCONFIGURED && contactDestination.isNotBlank()
}

data class VehicleListing(
    val id: String,
    val brand: String,
    val model: String,
    val year: String,
    val mileageKm: String,
    val priceDisplay: String,
    val fuelAndTransmission: String,
    val category: VehicleCategory = VehicleCategory.SUV,
    val colorName: String = "Prata",
    val features: List<String> = emptyList(),
    val photoGalleryLabels: List<String> = listOf("Vista frontal 3/4", "Perfil lateral", "Cabine e painel", "Traseira"),
    val localPhotoPaths: List<String> = emptyList(),
    val isFeatured: Boolean = false,
    val description: String,
    val isFavorite: Boolean = false,
    val createdAtMillis: Long = System.currentTimeMillis()
) {
    val headline: String
        get() = listOf(brand, model).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "Veículo" }
}

data class VehicleCommercialRequest(
    val id: String,
    val type: VehicleLeadRequestType,
    val vehicleId: String,
    val vehicleHeadline: String,
    val requesterName: String,
    val requesterContact: String,
    val details: String,
    val createdAtMillis: Long,
    val confirmationStatus: String = "Registrado localmente (aguardando atendimento real da loja)"
)

data class StoreBackupRecord(
    val backupId: String,
    val createdAtMillis: Long,
    val sha256: String,
    val itemCount: Int,
    val targetPath: String
)
