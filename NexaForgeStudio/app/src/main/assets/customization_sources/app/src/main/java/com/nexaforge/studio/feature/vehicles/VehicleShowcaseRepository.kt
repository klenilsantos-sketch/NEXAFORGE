package com.nexaforge.studio.feature.vehicles

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.UUID

/**
 * Repositório totalmente isolado da Vitrine / Loja Comercial de Veículos.
 * Mantém separação estrita em relação a projetos pessoais e motores de IA.
 */
class VehicleShowcaseRepository(private val rootDir: File) {

    constructor(context: Context) : this(File(context.filesDir, "nexaforge_vehicles_showcase"))

    private val configFile = File(rootDir, "showcase_config.json")
    private val catalogFile = File(rootDir, "showcase_catalog.json")
    private val requestsFile = File(rootDir, "showcase_requests.json")
    private val photosDir = File(rootDir, "photos")
    private val storeBackupsDir = File(rootDir, "store_backups")
    private val storeBackupsIndexFile = File(storeBackupsDir, "index.json")

    companion object {
        const val CONTACT_ATTENDANT_CTA = "Falar com um de nossos atendentes"
        const val REQUEST_EVALUATION_CTA = "Solicitar avaliação do veículo"
        const val SCHEDULE_VISIT_CTA = "Agendar visita"
    }

    init {
        rootDir.mkdirs()
        photosDir.mkdirs()
        storeBackupsDir.mkdirs()
        ensureStarterShowcaseCatalogIfAbsent()
    }

    @Synchronized
    fun getStoreConfig(): StoreShowcaseConfig {
        val raw = loadConfigJson() ?: return StoreShowcaseConfig()
        val channel = StoreContactChannelType.entries.firstOrNull {
            it.name == raw.optString("contactChannelType")
        } ?: StoreContactChannelType.UNCONFIGURED
        val prefsObj = raw.optJSONObject("uiPreferences")
        val uiPrefs = if (prefsObj != null) {
            StoreUiPreferences(
                showMileageInCards = prefsObj.optBoolean("showMileageInCards", true),
                highlightFeaturedBanner = prefsObj.optBoolean("highlightFeaturedBanner", true),
                storeTagline = prefsObj.optString("storeTagline").ifBlank {
                    StoreUiPreferences().storeTagline
                }
            )
        } else {
            StoreUiPreferences()
        }
        return StoreShowcaseConfig(
            storeName = raw.optString("storeName").ifBlank { "Vitrine Automotiva" },
            operatorIdentifier = raw.optString("operatorIdentifier"),
            hasConfiguredPassword = raw.optString("passwordSha256").isNotBlank(),
            contactChannelType = channel,
            contactDestination = raw.optString("contactDestination"),
            isSignedIn = raw.optBoolean("isSignedIn", false),
            uiPreferences = uiPrefs
        )
    }

    @Synchronized
    fun updateStoreUiPreferences(preferences: StoreUiPreferences): StoreShowcaseConfig {
        val json = loadConfigJson() ?: JSONObject().apply {
            put("storeName", "Vitrine Automotiva")
            put("contactChannelType", StoreContactChannelType.UNCONFIGURED.name)
        }
        json.put(
            "uiPreferences",
            JSONObject().apply {
                put("showMileageInCards", preferences.showMileageInCards)
                put("highlightFeaturedBanner", preferences.highlightFeaturedBanner)
                put("storeTagline", preferences.storeTagline.trim().ifBlank { StoreUiPreferences().storeTagline })
            }
        )
        configFile.writeText(json.toString(2), Charsets.UTF_8)
        return getStoreConfig()
    }

    @Synchronized
    fun configureStoreOperatorAndChannel(
        storeName: String,
        operatorIdentifier: String,
        operatorPassword: String?,
        channelType: StoreContactChannelType,
        contactDestination: String
    ): Result<StoreShowcaseConfig> = runCatching {
        val cleanStore = storeName.trim()
        val cleanOp = operatorIdentifier.trim()
        val cleanDest = contactDestination.trim()
        require(cleanStore.isNotBlank()) { "Informe o nome da loja." }
        require(cleanOp.isNotBlank()) { "Informe o e-mail ou identificador do operador." }
        if (channelType != StoreContactChannelType.UNCONFIGURED) {
            require(cleanDest.isNotBlank()) { "Informe o destino real do canal selecionado." }
        }

        val existing = loadConfigJson()
        val existingHash = existing?.optString("passwordSha256").orEmpty()
        val existingSalt = existing?.optString("passwordSalt").orEmpty()

        val (salt, hash) = if (!operatorPassword.isNullOrBlank()) {
            val newSalt = UUID.randomUUID().toString().take(12)
            newSalt to sha256Hex("$newSalt:$operatorPassword")
        } else {
            require(existingHash.isNotBlank()) { "Defina uma senha inicial para o acesso da loja." }
            existingSalt to existingHash
        }

        val json = (existing ?: JSONObject()).apply {
            put("storeName", cleanStore)
            put("operatorIdentifier", cleanOp)
            put("passwordSalt", salt)
            put("passwordSha256", hash)
            put("contactChannelType", channelType.name)
            put("contactDestination", cleanDest)
            put("isSignedIn", true)
        }
        configFile.writeText(json.toString(2), Charsets.UTF_8)
        getStoreConfig()
    }

    @Synchronized
    fun signInOperator(identifier: String, password: String): Result<StoreShowcaseConfig> = runCatching {
        val raw = loadConfigJson()
            ?: throw IllegalStateException("Acesso da loja ainda não configurado pelo proprietário.")
        val storedOp = raw.optString("operatorIdentifier")
        val salt = raw.optString("passwordSalt")
        val storedHash = raw.optString("passwordSha256")
        require(storedHash.isNotBlank()) {
            "Defina uma senha inicial em Configurar loja."
        }
        require(identifier.trim().equals(storedOp, ignoreCase = true)) {
            "Identificador do operador não corresponde ao cadastro da loja."
        }
        val candidateHash = sha256Hex("$salt:$password")
        require(candidateHash == storedHash) {
            "Senha incorreta."
        }
        raw.put("isSignedIn", true)
        configFile.writeText(raw.toString(2), Charsets.UTF_8)
        getStoreConfig()
    }

    @Synchronized
    fun signOutOperator(): StoreShowcaseConfig {
        val raw = loadConfigJson() ?: return StoreShowcaseConfig()
        raw.put("isSignedIn", false)
        configFile.writeText(raw.toString(2), Charsets.UTF_8)
        return getStoreConfig()
    }

    @Synchronized
    fun listVehicles(
        query: String = "",
        category: VehicleCategory = VehicleCategory.ALL,
        favoritesOnly: Boolean = false
    ): List<VehicleListing> {
        if (!catalogFile.exists()) return emptyList()
        val arr = runCatching { JSONArray(catalogFile.readText(Charsets.UTF_8)) }.getOrNull() ?: return emptyList()
        val list = mutableListOf<VehicleListing>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val cat = VehicleCategory.entries.firstOrNull { it.name == o.optString("category") }
                ?: VehicleCategory.SUV
            val item = VehicleListing(
                id = o.optString("id"),
                brand = o.optString("brand"),
                model = o.optString("model"),
                year = o.optString("year"),
                mileageKm = o.optString("mileageKm"),
                priceDisplay = o.optString("priceDisplay"),
                fuelAndTransmission = o.optString("fuelAndTransmission"),
                category = cat,
                colorName = o.optString("colorName").ifBlank { "Prata" },
                features = decodeStringArray(o.optJSONArray("features")),
                photoGalleryLabels = decodeStringArray(o.optJSONArray("photoGalleryLabels"))
                    .ifEmpty { listOf("Vista frontal 3/4", "Perfil lateral", "Cabine e painel", "Traseira") },
                localPhotoPaths = decodeStringArray(o.optJSONArray("localPhotoPaths")),
                isFeatured = o.optBoolean("isFeatured", false),
                description = o.optString("description"),
                isFavorite = o.optBoolean("isFavorite", false),
                createdAtMillis = o.optLong("createdAtMillis", 0L)
            )
            val matchesQuery = query.isBlank() ||
                item.brand.contains(query, ignoreCase = true) ||
                item.model.contains(query, ignoreCase = true) ||
                item.year.contains(query, ignoreCase = true)
            val matchesCategory = category == VehicleCategory.ALL || item.category == category
            val matchesFav = !favoritesOnly || item.isFavorite
            if (matchesQuery && matchesCategory && matchesFav) {
                list += item
            }
        }
        return list.sortedByDescending { it.createdAtMillis }
    }

    @Synchronized
    fun addVehicle(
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
    ): Result<VehicleListing> = runCatching {
        val cleanBrand = brand.trim()
        val cleanModel = model.trim()
        require(cleanBrand.isNotBlank() && cleanModel.isNotBlank()) {
            "Informe marca e modelo do veículo."
        }
        val parsedFeatures = featuresCsv.split(',').map { it.trim() }.filter { it.isNotBlank() }
        val listing = VehicleListing(
            id = "veh_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}",
            brand = cleanBrand,
            model = cleanModel,
            year = year.trim().ifBlank { "A informar" },
            mileageKm = mileageKm.trim().ifBlank { "A informar" },
            priceDisplay = priceDisplay.trim().ifBlank { "Sob consulta" },
            fuelAndTransmission = fuelAndTransmission.trim().ifBlank { "Especificação a informar" },
            category = if (category == VehicleCategory.ALL) VehicleCategory.SUV else category,
            colorName = colorName.trim().ifBlank { "Prata" },
            features = parsedFeatures.ifEmpty { listOf("Revisão em dia", "Manual e chave reserva") },
            isFeatured = false,
            description = description.trim().ifBlank { "Veículo cadastrado no showroom da loja." },
            isFavorite = false,
            createdAtMillis = System.currentTimeMillis()
        )
        val all = listVehicles().toMutableList()
        all.add(0, listing)
        saveVehicles(all)
        listing
    }

    @Synchronized
    fun attachVehiclePhotoFromUri(
        context: Context,
        vehicleId: String,
        sourceUri: Uri
    ): Result<VehicleListing> = runCatching {
        val currentList = listVehicles()
        require(currentList.any { it.id == vehicleId }) {
            "Veículo não encontrado: $vehicleId"
        }
        val destFile = File(photosDir, "${vehicleId}_${System.currentTimeMillis()}.jpg")
        val resolver = context.contentResolver
        val stream = runCatching { resolver.openInputStream(sourceUri) }.getOrNull()
        if (stream != null) {
            stream.use { input ->
                destFile.outputStream().use { out -> input.copyTo(out) }
            }
        } else {
            val pfd = runCatching { resolver.openFileDescriptor(sourceUri, "r") }.getOrNull()
                ?: throw IllegalStateException("Não foi possível ler a imagem selecionada.")
            pfd.use { descriptor ->
                java.io.FileInputStream(descriptor.fileDescriptor).use { input ->
                    destFile.outputStream().use { out -> input.copyTo(out) }
                }
            }
        }
        require(destFile.exists() && destFile.length() > 0L) {
            "Arquivo de imagem vazio ou ilegível."
        }

        val updated = currentList.map {
            if (it.id == vehicleId) it.copy(localPhotoPaths = it.localPhotoPaths + destFile.absolutePath)
            else it
        }
        saveVehicles(updated)
        updated.first { it.id == vehicleId }
    }

    @Synchronized
    fun toggleFavorite(vehicleId: String): List<VehicleListing> {
        val updated = listVehicles().map {
            if (it.id == vehicleId) it.copy(isFavorite = !it.isFavorite) else it
        }
        saveVehicles(updated)
        return updated
    }

    @Synchronized
    fun deleteVehicle(vehicleId: String): List<VehicleListing> {
        val updated = listVehicles().filterNot { it.id == vehicleId }
        saveVehicles(updated)
        return updated
    }

    @Synchronized
    fun submitCommercialRequest(
        type: VehicleLeadRequestType,
        vehicleId: String,
        vehicleHeadline: String,
        requesterName: String,
        requesterContact: String,
        details: String
    ): Result<VehicleCommercialRequest> = runCatching {
        val cleanName = requesterName.trim()
        val cleanContact = requesterContact.trim()
        require(cleanName.isNotBlank()) { "Informe seu nome." }
        require(cleanContact.isNotBlank()) { "Informe telefone ou e-mail para retorno da loja." }

        val req = VehicleCommercialRequest(
            id = "req_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}",
            type = type,
            vehicleId = vehicleId,
            vehicleHeadline = vehicleHeadline.ifBlank { "Veículo da vitrine" },
            requesterName = cleanName,
            requesterContact = cleanContact,
            details = details.trim().ifBlank { type.label },
            createdAtMillis = System.currentTimeMillis()
        )
        val all = listCommercialRequests().toMutableList()
        all.add(0, req)
        saveRequests(all)
        req
    }

    @Synchronized
    fun listCommercialRequests(): List<VehicleCommercialRequest> {
        if (!requestsFile.exists()) return emptyList()
        val arr = runCatching { JSONArray(requestsFile.readText(Charsets.UTF_8)) }.getOrNull() ?: return emptyList()
        val list = mutableListOf<VehicleCommercialRequest>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val type = VehicleLeadRequestType.entries.firstOrNull {
                it.name == o.optString("type")
            } ?: VehicleLeadRequestType.EVALUATION
            list += VehicleCommercialRequest(
                id = o.optString("id"),
                type = type,
                vehicleId = o.optString("vehicleId"),
                vehicleHeadline = o.optString("vehicleHeadline"),
                requesterName = o.optString("requesterName"),
                requesterContact = o.optString("requesterContact"),
                details = o.optString("details"),
                createdAtMillis = o.optLong("createdAtMillis"),
                confirmationStatus = o.optString("confirmationStatus")
            )
        }
        return list
    }

    /**
     * Executa backup real versionado dos dados comerciais da loja (configuração, catálogo e solicitações)
     * com hash SHA-256 antes de abrir a área interna do NexaForge Studio.
     */
    @Synchronized
    fun createStoreBackupSnapshot(): StoreBackupRecord {
        val now = System.currentTimeMillis()
        val backupId = "store_bkp_${now}_${UUID.randomUUID().toString().take(5)}"
        val bundle = JSONObject().apply {
            put("backupId", backupId)
            put("createdAtMillis", now)
            put("config", loadConfigJson() ?: JSONObject())
            put("catalog", if (catalogFile.exists()) JSONArray(catalogFile.readText(Charsets.UTF_8)) else JSONArray())
            put("requests", if (requestsFile.exists()) JSONArray(requestsFile.readText(Charsets.UTF_8)) else JSONArray())
        }
        val payloadText = bundle.toString(2)
        val hash = sha256Hex(payloadText)
        val target = File(storeBackupsDir, "$backupId.json")
        target.writeText(payloadText, Charsets.UTF_8)

        val record = StoreBackupRecord(
            backupId = backupId,
            createdAtMillis = now,
            sha256 = hash,
            itemCount = listVehicles().size + listCommercialRequests().size,
            targetPath = target.absolutePath
        )

        val idxArr = if (storeBackupsIndexFile.exists()) {
            runCatching { JSONArray(storeBackupsIndexFile.readText(Charsets.UTF_8)) }.getOrElse { JSONArray() }
        } else {
            JSONArray()
        }
        idxArr.put(
            JSONObject().apply {
                put("backupId", record.backupId)
                put("createdAtMillis", record.createdAtMillis)
                put("sha256", record.sha256)
                put("itemCount", record.itemCount)
                put("targetPath", record.targetPath)
            }
        )
        storeBackupsIndexFile.writeText(idxArr.toString(2), Charsets.UTF_8)
        return record
    }

    @Synchronized
    fun listStoreBackups(): List<StoreBackupRecord> {
        if (!storeBackupsIndexFile.exists()) return emptyList()
        val arr = runCatching { JSONArray(storeBackupsIndexFile.readText(Charsets.UTF_8)) }.getOrNull() ?: return emptyList()
        val list = mutableListOf<StoreBackupRecord>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            list += StoreBackupRecord(
                backupId = o.optString("backupId"),
                createdAtMillis = o.optLong("createdAtMillis"),
                sha256 = o.optString("sha256"),
                itemCount = o.optInt("itemCount"),
                targetPath = o.optString("targetPath")
            )
        }
        return list.sortedByDescending { it.createdAtMillis }
    }

    fun buildContactUriString(config: StoreShowcaseConfig, vehicleHeadline: String): String? {
        if (!config.isContactChannelConfigured) return null
        val rawDest = config.contactDestination.trim()
        return when (config.contactChannelType) {
            StoreContactChannelType.UNCONFIGURED -> null
            StoreContactChannelType.PHONE -> {
                val digits = rawDest.filter { it.isDigit() || it == '+' }
                if (digits.isBlank()) null else "tel:$digits"
            }
            StoreContactChannelType.EMAIL -> {
                if (!rawDest.contains("@")) null else "mailto:$rawDest?subject=Atendimento%20Vitrine"
            }
            StoreContactChannelType.WHATSAPP -> {
                val digits = rawDest.filter { it.isDigit() }
                if (digits.isBlank()) null else "https://wa.me/$digits?text=Ola,%20tenho%20interesse%20em%20$vehicleHeadline"
            }
            StoreContactChannelType.WEB_LINK -> {
                if (rawDest.startsWith("https://") || rawDest.startsWith("http://")) rawDest else "https://$rawDest"
            }
        }
    }

    private fun ensureStarterShowcaseCatalogIfAbsent() {
        if (catalogFile.exists()) return
        val baseTime = 1_764_800_000_000L
        val starter = listOf(
            VehicleListing(
                id = "veh_showroom_suv_01",
                brand = "Corolla Cross",
                model = "XRE 2.0 Flex",
                year = "2024/2024",
                mileageKm = "18.400 km",
                priceDisplay = "R$ 158.900",
                fuelAndTransmission = "Flex • Automático CVT 10 marchas",
                category = VehicleCategory.SUV,
                colorName = "Prata Lua",
                features = listOf("7 airbags", "Multimídia 9\"", "Controle de cruzeiro adaptativo", "Câmera de ré", "Bancos em couro"),
                isFeatured = true,
                description = "SUV urbano com revisões registradas na concessionária, laudo cautelar aprovado e pacote completo de assistência ao motorista.",
                createdAtMillis = baseTime + 4000L
            ),
            VehicleListing(
                id = "veh_showroom_sedan_02",
                brand = "Civic",
                model = "Touring 1.5 Turbo",
                year = "2021/2021",
                mileageKm = "42.100 km",
                priceDisplay = "R$ 144.500",
                fuelAndTransmission = "Gasolina • Automático CVT",
                category = VehicleCategory.SEDAN,
                colorName = "Preto Cristal",
                features = listOf("Teto solar elétrico", "Faróis Full LED", "Carregador por indução", "Sensor de ponto cego"),
                isFeatured = true,
                description = "Sedã médio com conjunto turbo eficiente, cabine silenciosa e histórico completo de manutenção preventiva.",
                createdAtMillis = baseTime + 3000L
            ),
            VehicleListing(
                id = "veh_showroom_hatch_03",
                brand = "Polo",
                model = "Highline 200 TSI",
                year = "2023/2024",
                mileageKm = "14.200 km",
                priceDisplay = "R$ 106.900",
                fuelAndTransmission = "Flex • Automático 6 marchas",
                category = VehicleCategory.HATCH,
                colorName = "Cinza Platinum",
                features = listOf("Painel digital 10,25\"", "Ar-condicionado digital", "Chave presencial", "Frenagem autônoma"),
                isFeatured = false,
                description = "Compacto ágil para uso urbano e rodoviário com baixo consumo e pacote tecnológico atualizado.",
                createdAtMillis = baseTime + 2000L
            ),
            VehicleListing(
                id = "veh_showroom_picape_04",
                brand = "Toro",
                model = "Volcano 2.0 Diesel 4x4",
                year = "2022/2023",
                mileageKm = "36.800 km",
                priceDisplay = "R$ 152.000",
                fuelAndTransmission = "Diesel • Automático 9 marchas 4x4",
                category = VehicleCategory.PICAPE,
                colorName = "Branco Polar",
                features = listOf("Tração 4x4", "Capota marítima", "Central multimídia vertical", "Controle de descida"),
                isFeatured = false,
                description = "Picape versátil com tração integral, caçamba protegida e capacidade para estrada e cidade.",
                createdAtMillis = baseTime + 1000L
            )
        )
        saveVehicles(starter)
    }

    private fun loadConfigJson(): JSONObject? {
        if (!configFile.exists()) return null
        return runCatching { JSONObject(configFile.readText(Charsets.UTF_8)) }.getOrNull()
    }

    private fun decodeStringArray(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val v = arr.optString(i).trim()
                if (v.isNotEmpty()) add(v)
            }
        }
    }

    private fun saveVehicles(items: List<VehicleListing>) {
        val arr = JSONArray()
        items.forEach { v ->
            arr.put(
                JSONObject().apply {
                    put("id", v.id)
                    put("brand", v.brand)
                    put("model", v.model)
                    put("year", v.year)
                    put("mileageKm", v.mileageKm)
                    put("priceDisplay", v.priceDisplay)
                    put("fuelAndTransmission", v.fuelAndTransmission)
                    put("category", v.category.name)
                    put("colorName", v.colorName)
                    put("features", JSONArray(v.features))
                    put("photoGalleryLabels", JSONArray(v.photoGalleryLabels))
                    put("localPhotoPaths", JSONArray(v.localPhotoPaths))
                    put("isFeatured", v.isFeatured)
                    put("description", v.description)
                    put("isFavorite", v.isFavorite)
                    put("createdAtMillis", v.createdAtMillis)
                }
            )
        }
        catalogFile.writeText(arr.toString(2), Charsets.UTF_8)
    }

    private fun saveRequests(items: List<VehicleCommercialRequest>) {
        val arr = JSONArray()
        items.forEach { r ->
            arr.put(
                JSONObject().apply {
                    put("id", r.id)
                    put("type", r.type.name)
                    put("vehicleId", r.vehicleId)
                    put("vehicleHeadline", r.vehicleHeadline)
                    put("requesterName", r.requesterName)
                    put("requesterContact", r.requesterContact)
                    put("details", r.details)
                    put("createdAtMillis", r.createdAtMillis)
                    put("confirmationStatus", r.confirmationStatus)
                }
            )
        }
        requestsFile.writeText(arr.toString(2), Charsets.UTF_8)
    }

    private fun sha256Hex(value: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
