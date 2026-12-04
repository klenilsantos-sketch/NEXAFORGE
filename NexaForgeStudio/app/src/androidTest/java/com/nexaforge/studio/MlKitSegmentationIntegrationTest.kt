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
import com.nexaforge.studio.domain.usecase.RunSelectionUseCase
import com.nexaforge.studio.engine.orchestration.EngineResourceManager
import com.nexaforge.studio.engine.segmentation.MlKitSegmentationEngine
import com.nexaforge.studio.engine.segmentation.SegmentationRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(AndroidJUnit4::class)
class MlKitSegmentationIntegrationTest {

    private lateinit var context: Context
    private lateinit var tempDir: File
    private lateinit var database: NexaDatabase
    private lateinit var storage: PrivateImageStorage
    private lateinit var preferencesStore: AppPreferencesStore
    private lateinit var projectRepository: ProjectRepository
    private lateinit var engine: MlKitSegmentationEngine
    private lateinit var segmentationRepository: SegmentationRepository
    private lateinit var resourceManager: EngineResourceManager
    private lateinit var runSelectionUseCase: RunSelectionUseCase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        tempDir = File(context.cacheDir, "test_etapa5_${System.nanoTime()}").apply { mkdirs() }
        storage = PrivateImageStorage(File(tempDir, "projects"))
        database = Room.inMemoryDatabaseBuilder(context, NexaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        preferencesStore = AppPreferencesStore(context)
        projectRepository = ProjectRepository(
            projectDao = database.projectDao(),
            preferencesStore = preferencesStore,
            privateImageStorage = storage
        )
        engine = MlKitSegmentationEngine(context, storage)
        segmentationRepository = SegmentationRepository(engine, projectRepository)
        resourceManager = EngineResourceManager()
        runSelectionUseCase = RunSelectionUseCase(resourceManager, segmentationRepository)
    }

    @After
    fun tearDown() = runTest {
        engine.unload()
        resourceManager.releaseAll()
        database.close()
        tempDir.deleteRecursively()
    }

    @Test
    fun inspectCapabilities_exposesBundledMlKitAndMarksOptionalModelsAbsent() {
        val report = engine.inspectCapabilities()
        assertTrue(report.bundledPersonSegmentationAvailable)
        assertTrue(report.bundledPoseDetectionAvailable)
        assertTrue(report.bundledFaceDetectionAvailable)
        assertFalse(report.optionalMulticlassModelInstalled)
        assertFalse(report.optionalHairModelInstalled)
        assertFalse(report.optionalRefinerModelInstalled)
    }

    @Test
    fun analyzeEmptyBackground_flagsMissingPersonFacePoseAndOptionalModelsHonestly() = runTest {
        val bgBitmap = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(120, 175, 220))
        }
        val imageFile = savePngToPrivateStorage("proj-bg", "bg.png", bgBitmap)
        bgBitmap.recycle()

        val result = engine.analyze(
            imagePath = imageFile.absolutePath,
            projectId = "proj-bg",
            version = 1
        )

        assertTrue(result.validateContract().isEmpty())
        assertFalse(result.approved)
        assertTrue(result.masks.any { it.regionId == "person" && it.width == 512 && it.height == 512 })
        assertTrue(result.masks.any { it.regionId == "background" && it.width == 512 && it.height == 512 })
        assertTrue(result.unrecognizedRegions.any { it.regionId == "face_missing" && it.isOccluded })
        assertTrue(result.unrecognizedRegions.any { it.regionId == "pose_missing" && it.isOccluded })
        assertTrue(result.unrecognizedRegions.any { it.regionId == "hair_model_missing" && it.isMissingModel })
        assertTrue(result.unrecognizedRegions.any { it.regionId == "clothing_model_missing" && it.isMissingModel })
    }

    @Test
    fun runSelectionUseCase_standingAndPartialSilhouette_persistsUnapprovedPackageAndApproves() = runTest {
        val project = projectRepository.createProject("Teste IA 1 Pose")
        val fullFigureFile = savePngToPrivateStorage(
            project.id,
            "standing.png",
            createSyntheticSilhouetteBitmap(width = 512, height = 640, partialCutOff = false)
        )
        val savedProject = projectRepository.saveProject(
            project.copy(originalImagePath = fullFigureFile.absolutePath)
        )

        val firstRun = runSelectionUseCase.execute(savedProject).getOrThrow()
        assertFalse(firstRun.approved)
        assertEquals(512, firstRun.imageWidth)
        assertEquals(640, firstRun.imageHeight)
        assertTrue(firstRun.validateContract().isEmpty())
        firstRun.masks.forEach { mask ->
            assertTrue("Máscara não encontrada: ${mask.maskPath}", File(mask.maskPath).exists())
        }

        val partialFile = savePngToPrivateStorage(
            project.id,
            "partial.png",
            createSyntheticSilhouetteBitmap(width = 512, height = 640, partialCutOff = true)
        )
        val projectAfterPartial = projectRepository.saveProject(
            savedProject.copy(originalImagePath = partialFile.absolutePath)
        )
        val partialRun = runSelectionUseCase.execute(projectAfterPartial).getOrThrow()
        assertTrue(partialRun.validateContract().isEmpty())
        assertTrue(partialRun.unrecognizedRegions.isNotEmpty())

        val reloadedBeforeApprove = projectRepository.openProject(project.id)
        assertNotNull(reloadedBeforeApprove?.maskBundleJson)
        assertFalse(reloadedBeforeApprove?.isSelectionApproved ?: true)

        val approved = runSelectionUseCase.approve(reloadedBeforeApprove!!, partialRun)
        assertTrue(approved.approved)
        val reloadedAfterApprove = projectRepository.openProject(project.id)
        assertTrue(reloadedAfterApprove?.isSelectionApproved ?: false)
    }

    @Test
    fun runSelectionUseCase_rejectsProjectWithoutImportedImage() = runTest {
        val emptyProject = projectRepository.createProject("Sem Foto")
        val result = runSelectionUseCase.execute(emptyProject)
        assertTrue(result.isFailure)
    }

    @Test
    fun analyze_respectsCoroutineCancellation() = runTest {
        val imgFile = savePngToPrivateStorage(
            "proj-cancel",
            "cancel.png",
            createSyntheticSilhouetteBitmap(width = 512, height = 640, partialCutOff = false)
        )

        val job = async {
            engine.analyze(imagePath = imgFile.absolutePath, projectId = "proj-cancel", version = 1)
        }
        job.cancelAndJoin()
        assertTrue(job.isCancelled)
    }

    private fun savePngToPrivateStorage(projectId: String, fileName: String, bitmap: Bitmap): File {
        val baos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, baos)
        return storage.savePrivateBytes(
            projectId = projectId,
            folderName = "input",
            fileName = fileName,
            bytes = baos.toByteArray()
        )
    }

    private fun createSyntheticSilhouetteBitmap(
        width: Int,
        height: Int,
        partialCutOff: Boolean
    ): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.rgb(225, 232, 240))

        val skinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(210, 165, 135) }
        val clothPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(40, 62, 110) }

        val offsetX = if (partialCutOff) width * 0.25f else 0f
        // Cabeça
        canvas.drawCircle(width * 0.5f + offsetX, height * 0.18f, width * 0.10f, skinPaint)
        // Tronco
        canvas.drawRect(
            width * 0.36f + offsetX,
            height * 0.28f,
            width * 0.64f + offsetX,
            if (partialCutOff) height * 0.98f else height * 0.58f,
            clothPaint
        )
        if (!partialCutOff) {
            // Braços e pernas completos dentro do quadro
            canvas.drawRect(width * 0.25f, height * 0.30f, width * 0.35f, height * 0.56f, skinPaint)
            canvas.drawRect(width * 0.65f, height * 0.30f, width * 0.75f, height * 0.56f, skinPaint)
            canvas.drawRect(width * 0.38f, height * 0.59f, width * 0.48f, height * 0.90f, clothPaint)
            canvas.drawRect(width * 0.52f, height * 0.59f, width * 0.62f, height * 0.90f, clothPaint)
        }
        return bmp
    }
}
