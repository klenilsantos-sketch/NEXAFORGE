package com.nexaforge.studio

import com.nexaforge.studio.domain.model.Landmark
import com.nexaforge.studio.domain.model.MaskEdit
import com.nexaforge.studio.domain.model.MaskEditOperation
import com.nexaforge.studio.domain.model.RegionCategory
import com.nexaforge.studio.domain.model.RegionMask
import com.nexaforge.studio.domain.model.SelectionPackage
import com.nexaforge.studio.domain.model.UnrecognizedRegion
import com.nexaforge.studio.engine.orchestration.EngineResourceManager
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectionContractTest {

    @Test
    fun selectionPackage_jsonRoundTrip_preservesAllFieldsAndPassesContract() {
        val original = SelectionPackage(
            projectId = "proj-101",
            originalImagePath = "/data/user/0/com.nexaforge.studio/files/projects/proj-101/working.png",
            imageWidth = 1080,
            imageHeight = 1440,
            exifOrientationCorrected = true,
            masks = listOf(
                RegionMask(
                    regionId = "person",
                    label = "Pessoa",
                    category = RegionCategory.PERSON,
                    maskPath = "/data/.../mask_person.png",
                    width = 1080,
                    height = 1440,
                    confidence = 0.91f,
                    coverageFraction = 0.44f,
                    editable = true,
                    locked = false
                ),
                RegionMask(
                    regionId = "face",
                    label = "Rosto",
                    category = RegionCategory.FACE,
                    maskPath = "/data/.../mask_face.png",
                    width = 1080,
                    height = 1440,
                    confidence = 0.90f,
                    coverageFraction = 0.08f,
                    editable = true,
                    locked = true
                )
            ),
            landmarks = listOf(
                Landmark(
                    id = "pose_0",
                    name = "Nariz",
                    xNormalized = 0.51f,
                    yNormalized = 0.22f,
                    inFrameLikelihood = 0.96f,
                    occluded = false
                ),
                Landmark(
                    id = "pose_15",
                    name = "Pulso Esq.",
                    xNormalized = 0.99f,
                    yNormalized = 0.68f,
                    inFrameLikelihood = 0.25f,
                    occluded = true
                )
            ),
            confidenceByRegion = mapOf("person" to 0.91f, "face" to 0.90f),
            unrecognizedRegions = listOf(
                UnrecognizedRegion(
                    regionId = "partial_body_occlusion",
                    label = "Partes corporais cortadas/ocultas",
                    reason = "1 ponto articular fora da borda.",
                    isCutOff = true,
                    isOccluded = true,
                    isMissingModel = false
                ),
                UnrecognizedRegion(
                    regionId = "hair_model_missing",
                    label = "Cabelo",
                    reason = "Modelo opcional hair_segmenter.tflite não instalado.",
                    isMissingModel = true
                )
            ),
            manualEdits = listOf(
                MaskEdit(
                    editId = "edit-1",
                    regionId = "person",
                    operation = MaskEditOperation.BRUSH_ADD,
                    radiusPx = 24f,
                    timestampMillis = 1700000000000L
                )
            ),
            version = 1,
            approved = false,
            engineSummary = "ML Kit Selfie + Pose + Face (offline bundled)"
        )

        assertTrue(original.validateContract().isEmpty())

        val json = original.toJsonString()
        val decoded = SelectionPackage.fromJsonString(json)

        assertEquals(original, decoded)
        assertFalse(decoded.approved)
        assertTrue(decoded.validateContract().isEmpty())
    }

    @Test
    fun selectionPackage_validateContract_rejectsMisalignedMasksAndInvalidConfidence() {
        val broken = SelectionPackage(
            projectId = "",
            originalImagePath = "",
            imageWidth = 1024,
            imageHeight = 1024,
            exifOrientationCorrected = false,
            masks = listOf(
                RegionMask(
                    regionId = "person",
                    label = "Pessoa",
                    category = RegionCategory.PERSON,
                    maskPath = "/tmp/mask.png",
                    width = 512,
                    height = 512,
                    confidence = 1.4f,
                    coverageFraction = 0.5f
                )
            ),
            landmarks = emptyList(),
            confidenceByRegion = emptyMap(),
            unrecognizedRegions = emptyList(),
            manualEdits = emptyList(),
            version = 0,
            approved = false,
            engineSummary = ""
        )

        val errors = broken.validateContract()
        assertTrue(errors.any { it.contains("projectId") })
        assertTrue(errors.any { it.contains("originalImagePath") })
        assertTrue(errors.any { it.contains("Versão de seleção inválida") })
        assertTrue(errors.any { it.contains("desalinhada") })
        assertTrue(errors.any { it.contains("Confiança inválida") })
    }

    @Test
    fun engineResourceManager_unloadsPreviousHeavyEngineBeforeStartingAnother() = runTest {
        val manager = EngineResourceManager()
        val events = mutableListOf<String>()

        manager.withHeavyEngine(
            engineId = "segmentation_ia1",
            onUnload = { events += "unload_ia1" }
        ) {
            events += "run_ia1"
        }

        manager.withHeavyEngine(
            engineId = "generation_sd15",
            onUnload = { events += "unload_sd15" }
        ) {
            events += "run_sd15"
        }

        manager.releaseAll()

        assertEquals(
            listOf("run_ia1", "unload_ia1", "run_sd15", "unload_sd15"),
            events
        )
    }

    @Test
    fun selectionPackage_withSafeApproval_sealsMetadataAndDetectsTampering() {
        val base = SelectionPackage(
            projectId = "proj-seal",
            originalImagePath = "/tmp/working.png",
            imageWidth = 512,
            imageHeight = 512,
            exifOrientationCorrected = true,
            masks = listOf(
                RegionMask(
                    regionId = "person",
                    label = "Pessoa",
                    category = RegionCategory.PERSON,
                    maskPath = "/tmp/mask_person.png",
                    width = 512,
                    height = 512,
                    confidence = 0.92f,
                    coverageFraction = 0.42f,
                    editable = true,
                    locked = false
                )
            ),
            landmarks = emptyList(),
            confidenceByRegion = mapOf("person" to 0.92f),
            unrecognizedRegions = emptyList(),
            manualEdits = emptyList(),
            version = 2,
            approved = false,
            engineSummary = "ML Kit + TFLite"
        )

        val sealed = base.withSafeApproval(nowMillis = 1710000000000L, includeDiskFileHashes = false)
        assertTrue(sealed.approved)
        assertEquals(1710000000000L, sealed.approvedAtMillis)
        assertEquals(64, sealed.approvalSealSha256.length)
        assertTrue(sealed.verifySafeApproval(requireFilesOnDisk = false).isEmpty())

        val decoded = SelectionPackage.fromJsonString(sealed.toJsonString())
        assertEquals(sealed, decoded)
        assertTrue(decoded.verifySafeApproval(requireFilesOnDisk = false).isEmpty())

        val tamperedVersion = decoded.copy(version = 3)
        assertTrue(tamperedVersion.verifySafeApproval(requireFilesOnDisk = false).any { it.contains("Selo") })

        val tamperedLock = decoded.copy(
            masks = decoded.masks.map { it.copy(locked = true) }
        )
        assertTrue(tamperedLock.verifySafeApproval(requireFilesOnDisk = false).any { it.contains("Selo") })

        val missingSeal = base.copy(approved = true)
        assertTrue(missingSeal.verifySafeApproval(requireFilesOnDisk = false).any { it.contains("ausente") })
    }
}

