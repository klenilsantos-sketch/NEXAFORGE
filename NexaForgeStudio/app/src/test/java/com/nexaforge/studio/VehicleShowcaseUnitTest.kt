package com.nexaforge.studio

import com.nexaforge.studio.feature.vehicles.StoreContactChannelType
import com.nexaforge.studio.feature.vehicles.StoreUiPreferences
import com.nexaforge.studio.feature.vehicles.VehicleCategory
import com.nexaforge.studio.feature.vehicles.VehicleLeadRequestType
import com.nexaforge.studio.feature.vehicles.VehicleShowcaseRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class VehicleShowcaseUnitTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun showcaseRepository_bootsWithCommercialShowroomCatalogWithoutFabricatedContact() {
        val repo = VehicleShowcaseRepository(tempFolder.newFolder("veh_starter"))
        val cfg = repo.getStoreConfig()
        assertFalse(cfg.isContactChannelConfigured)
        assertEquals("", cfg.contactDestination)
        assertNull(repo.buildContactUriString(cfg, "SUV"))

        val allVehicles = repo.listVehicles()
        assertEquals(4, allVehicles.size)
        assertEquals(1, repo.listVehicles(category = VehicleCategory.SUV).size)
        assertEquals(1, repo.listVehicles(category = VehicleCategory.SEDAN).size)
        assertEquals(1, repo.listVehicles(category = VehicleCategory.HATCH).size)
        assertEquals(1, repo.listVehicles(category = VehicleCategory.PICAPE).size)
    }

    @Test
    fun showcaseRepository_createsRealSha256StoreBackupAndUpdatesUiPreferences() {
        val repo = VehicleShowcaseRepository(tempFolder.newFolder("veh_backup"))
        val updatedCfg = repo.updateStoreUiPreferences(
            StoreUiPreferences(
                showMileageInCards = false,
                highlightFeaturedBanner = true,
                storeTagline = "Loja comercial verificada"
            )
        )
        assertFalse(updatedCfg.uiPreferences.showMileageInCards)
        assertEquals("Loja comercial verificada", updatedCfg.uiPreferences.storeTagline)

        val backup = repo.createStoreBackupSnapshot()
        assertEquals(64, backup.sha256.length)
        assertTrue(File(backup.targetPath).exists())
        assertEquals(1, repo.listStoreBackups().size)
    }

    @Test
    fun showcaseRepository_enforcesRequiredCtasAndIsolatesStoreOperations() {
        assertEquals("Falar com um de nossos atendentes", VehicleShowcaseRepository.CONTACT_ATTENDANT_CTA)
        assertEquals("Solicitar avaliação do veículo", VehicleShowcaseRepository.REQUEST_EVALUATION_CTA)
        assertEquals("Agendar visita", VehicleShowcaseRepository.SCHEDULE_VISIT_CTA)
        assertFalse(
            VehicleShowcaseRepository.CONTACT_ATTENDANT_CTA.lowercase().contains("falar com a loja")
        )

        val repo = VehicleShowcaseRepository(tempFolder.newFolder("veh_ops"))
        val cfgRes = repo.configureStoreOperatorAndChannel(
            storeName = "Concessionária Exemplo",
            operatorIdentifier = "operador@loja.local",
            operatorPassword = "segredo_teste",
            channelType = StoreContactChannelType.EMAIL,
            contactDestination = "atendimento@loja.local"
        )
        assertTrue(cfgRes.isSuccess)
        val cfg = cfgRes.getOrThrow()
        assertTrue(cfg.isSignedIn)
        assertTrue(cfg.isContactChannelConfigured)

        // Sair e validar login com senha correta vs incorreta
        val signedOut = repo.signOutOperator()
        assertFalse(signedOut.isSignedIn)
        assertTrue(repo.signInOperator("operador@loja.local", "senha_errada").isFailure)
        assertTrue(repo.signInOperator("operador@loja.local", "segredo_teste").isSuccess)

        // Cadastrar veículo e registrar avaliação + visita
        val veh = repo.addVehicle(
            brand = "Marca Teste",
            model = "Modelo X",
            year = "2023",
            mileageKm = "25.000 km",
            priceDisplay = "R$ 89.000",
            fuelAndTransmission = "Flex • Automático",
            category = VehicleCategory.SEDAN,
            colorName = "Azul",
            featuresCsv = "Ar digital, Câmera de ré",
            description = "Veículo cadastrado em teste unitário"
        ).getOrThrow()

        assertTrue(repo.buildContactUriString(cfg, veh.headline)?.startsWith("mailto:atendimento@loja.local") == true)

        val evalReq = repo.submitCommercialRequest(
            type = VehicleLeadRequestType.EVALUATION,
            vehicleId = veh.id,
            vehicleHeadline = veh.headline,
            requesterName = "Cliente Teste",
            requesterContact = "cliente@teste.local",
            details = "Usado 2020 para troca"
        )
        val visitReq = repo.submitCommercialRequest(
            type = VehicleLeadRequestType.VISIT,
            vehicleId = veh.id,
            vehicleHeadline = veh.headline,
            requesterName = "Cliente Teste",
            requesterContact = "cliente@teste.local",
            details = "Sábado 10h"
        )
        assertTrue(evalReq.isSuccess)
        assertTrue(visitReq.isSuccess)
        assertEquals(2, repo.listCommercialRequests().size)
    }
}
