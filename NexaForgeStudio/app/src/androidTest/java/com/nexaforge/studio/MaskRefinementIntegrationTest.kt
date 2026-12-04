package com.nexaforge.studio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nexaforge.studio.core.storage.PrivateImageStorage
import com.nexaforge.studio.data.db.NexaDatabase
import com.nexaforge.studio.data.preferences.AppPreferencesStore
import com.nexaforge.studio.data.repository.ProjectRepository
import com.nexaforge.studio.domain.model.MaskEditOperation
import com.nexaforge.studio.domain.model.RegionCategory
import com.nexaforge.studio.domain.model.RegionMask
import com.nexaforge.studio.domain.model.SelectionPackage
import com.nexaforge.studio.domain.usecase.RefineSelectionUseCase
import com.nexaforge.studio.engine.orchestration.EngineResourceManager
import com.nexaforge.studio.engine.segmentation.BrushStrokePoint
import com.nexaforge.studio.engine.segmentation.LocalEdgeMattingRefiner
import com.nexaforge.studio.engine.segmentation.MlKitSegmentationEngine
import com.nexaforge.studio.engine.segmentation.SegmentationRepository
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(AndroidJUnit4::class)
class MaskRefinementIntegrationTest {

    private lateinit var context: Context
    private lateinit var tempDir: File
    private lateinit var database: NexaDatabase
    private lateinit var storage: PrivateImageStorage
    private lateinit var projectRepository: ProjectRepository
    private lateinit var segmentationRepository: SegmentationRepository
    private lateinit var resourceManager: EngineResourceManager
    private lateinit var refineSelectionUseCase: RefineSelectionUseCase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        tempDir = File(context.cacheDir, "test_etapa6_${System.nanoTime()}").apply { mkdirs() }
        storage = PrivateImageStorage(File(tempDir, "projects"))
        database = Room.inMemoryDatabaseBuilder(context, NexaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        projectRepository = ProjectRepository(
            projectDao = database.projectDao(),
            preferencesStore = AppPreferencesStore(context),
            privateImageStorage = storage
        )
        val ia1Engine = MlKitSegmentationEngine(context, storage)
        val ia2Refiner = LocalEdgeMattingRefiner(context, storage)
        segmentationRepository = SegmentationRepository(
            segmentationEngine = ia1Engine,
            projectRepository = projectRepository,
            maskRefinementEngine = ia2Refiner,
            privateImageStorage = storage
        )
        resourceManager = EngineResourceManager()
        refineSelectionUseCase = RefineSelectionUseCase(resourceManager, segmentationRepository)
    }

    @After
    fun tearDown() = runTest {
        segmentationRepository.unloadEngine()
        segmentationRepository.unloadRefiner()
        resourceManager.releaseAll()
        database.close()
        tempDir.deleteRecursively()
    }

    @Test
    fun manualTools_lockProtection_andIa2RefinementWithoutGenerator_workEndToEnd() = runTest {
        val project = projectRepository.createProject("Teste Etapa 6")

        // Imagem base 128x128 com sujeito claro no centro
        val srcBmp = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
        val srcCanvas = Canvas(srcBmp).apply {
            drawColor(Color.rgb(30, 35, 45))
            drawRect(32f, 32f, 96f, 96f, Paint().apply { color = Color.rgb(220, 200, 185) })
        }
        val srcFile = saveBitmap(project.id, "input", "photo.png", srcBmp)
        srcBmp.recycle()

        // Máscara pessoa com furo interno e máscara rosto que será bloqueada
        val personMaskBmp = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
        Canvas(personMaskBmp).apply {
            drawColor(Color.TRANSPARENT)
            drawRect(32f, 32f, 96f, 96f, Paint().apply { color = Color.WHITE })
        }
        personMaskBmp.setPixel(64, 64, Color.TRANSPARENT) // furo 1px
        val personMaskFile = saveBitmap(project.id, "masks_v1", "person.png", personMaskBmp)
        personMaskBmp.recycle()

        val faceMaskBmp = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
        Canvas(faceMaskBmp).apply {
            drawColor(Color.TRANSPARENT)
            drawCircle(64f, 48f, 12f, Paint().apply { color = Color.WHITE })
        }
        val faceMaskFile = saveBitmap(project.id, "masks_v1", "face.png", faceMaskBmp)
        faceMaskBmp.recycle()

        val initialPkg = SelectionPackage(
            projectId = project.id,
            originalImagePath = srcFile.absolutePath,
            imageWidth = 128,
            imageHeight = 128,
            exifOrientationCorrected = true,
            masks = listOf(
                RegionMask("person", "Pessoa", RegionCategory.PERSON, personMaskFile.absolutePath, 128, 128, 0.90f, 0.25f),
                RegionMask("face", "Rosto", RegionCategory.FACE, faceMaskFile.absolutePath, 128, 128, 0.90f, 0.03f)
            ),
            landmarks = emptyList(),
            confidenceByRegion = mapOf("person" to 0.90f, "face" to 0.90f),
            unrecognizedRegions = emptyList(),
            manualEdits = emptyList(),
            version = 1,
            approved = false,
            engineSummary = "IA 1 base"
        )
        val savedProj = projectRepository.saveProject(project.copy(
            originalImagePath = srcFile.absolutePath,
            maskBundleJson = initialPkg.toJsonString(),
            approvedSelectionVersion = 1,
            isSelectionApproved = false
        ))

        // 1. Pincel manual adiciona traço e incrementa versão
        val afterBrush = segmentationRepository.applyManualEdit(
            project = savedProj,
            currentPackage = initialPkg,
            regionId = "person",
            operation = MaskEditOperation.BRUSH_ADD,
            strokes = listOf(BrushStrokePoint(0.20f, 0.20f)),
            radiusPx = 10f
        )
        assertEquals(2, afterBrush.version)
        assertFalse(afterBrush.approved)
        assertTrue(afterBrush.manualEdits.any { it.operation == MaskEditOperation.BRUSH_ADD })

        // 2. Bloqueia rosto e garante rejeição de edição manual enquanto bloqueado
        val lockedPkg = segmentationRepository.toggleRegionLock(savedProj, afterBrush, "face")
        assertTrue(lockedPkg.masks.first { it.regionId == "face" }.locked)

        var rejectedLockedEdit = false
        try {
            segmentationRepository.applyManualEdit(
                project = savedProj,
                currentPackage = lockedPkg,
                regionId = "face",
                operation = MaskEditOperation.INVERT
            )
        } catch (_: IllegalArgumentException) {
            rejectedLockedEdit = true
        }
        assertTrue("Região bloqueada deve impedir edição manual", rejectedLockedEdit)

        // 3. Executa IA 2 (sem gerador!)
        val report = refineSelectionUseCase.execute(savedProj, lockedPkg).getOrThrow()
        assertFalse(report.externalOnnxInstalled)
        assertEquals(3, report.afterPackage.version)
        assertFalse(report.afterPackage.approved)
        assertTrue(report.regionDiffs.first { it.regionId == "face" }.skippedBecauseLocked)
        val personDiff = report.regionDiffs.first { it.regionId == "person" }
        assertFalse(personDiff.skippedBecauseLocked)
        assertTrue("Deveria evitar vazamento na região travada sobreposta", personDiff.lockedBleedPreventedPixels > 0)

        // Garante que os pixels no centro da região travada (64,48) foram zerados na máscara refinada de pessoa
        val refinedPersonFile = File(report.afterPackage.masks.first { it.regionId == "person" }.maskPath)
        val refinedPersonBmp = android.graphics.BitmapFactory.decodeFile(refinedPersonFile.absolutePath)
        assertEquals(0, Color.alpha(refinedPersonBmp.getPixel(64, 48)))
        refinedPersonBmp.recycle()

        // 4. Rejeitar restaura versão anterior v2; aceitar aprova v3 com selo SHA-256 em disco
        val restored = refineSelectionUseCase.rejectAndRestore(savedProj, lockedPkg)
        assertEquals(2, restored.version)
        assertFalse(restored.approved)
        assertEquals("", restored.approvalSealSha256)

        val accepted = refineSelectionUseCase.acceptRefined(savedProj, report.afterPackage)
        assertTrue(accepted.approved)
        assertEquals(3, accepted.version)
        assertTrue(accepted.approvalSealSha256.length == 64)
        assertTrue(accepted.verifySafeApproval(requireFilesOnDisk = true).isEmpty())
        assertTrue(RefineSelectionUseCase.GENERATOR_FORBIDDEN)

        // Adulterar o arquivo PNG aprovado em disco deve invalidar o selo criptográfico
        refinedPersonFile.appendBytes(byteArrayOf(0x01, 0x02))
        assertFalse(accepted.verifySafeApproval(requireFilesOnDisk = true).isEmpty())
    }

    private fun saveBitmap(projectId: String, folder: String, fileName: String, bmp: Bitmap): File {
        val baos = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, baos)
        return storage.savePrivateBytes(projectId, folder, fileName, baos.toByteArray())
    }
}
