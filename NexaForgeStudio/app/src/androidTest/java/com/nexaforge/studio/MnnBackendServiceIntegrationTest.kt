package com.nexaforge.studio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nexaforge.studio.core.storage.PrivateImageStorage
import com.nexaforge.studio.domain.model.BackendRuntimeState
import com.nexaforge.studio.domain.model.GenerationMode
import com.nexaforge.studio.domain.model.GenerationProgress
import com.nexaforge.studio.domain.model.GenerationRequest
import com.nexaforge.studio.domain.model.GenerationWireFormat
import com.nexaforge.studio.domain.model.RegionCategory
import com.nexaforge.studio.domain.model.RegionMask
import com.nexaforge.studio.domain.model.SelectionPackage
import com.nexaforge.studio.engine.core.MotorCentralGeracaoEdicao
import com.nexaforge.studio.engine.generation.GenerationRequestMapper
import com.nexaforge.studio.engine.generation.MnnGenerationAdapter
import com.nexaforge.studio.engine.generation.MnnModelStore
import com.nexaforge.studio.engine.segmentation.BitmapMaskCodec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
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
import java.net.ServerSocket
import java.util.concurrent.Executors

@RunWith(AndroidJUnit4::class)
class MnnBackendServiceIntegrationTest {

    private lateinit var context: Context
    private lateinit var tempDir: File
    private lateinit var modelsRoot: File
    private lateinit var modelStore: MnnModelStore
    private lateinit var storage: PrivateImageStorage

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        tempDir = File(context.cacheDir, "test_etapa8_${System.nanoTime()}").apply { mkdirs() }
        modelsRoot = File(tempDir, "models/sd15").apply { mkdirs() }
        modelStore = MnnModelStore(context, modelsRoot)
        storage = PrivateImageStorage(File(tempDir, "projects"))
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    fun modelStore_preventsPathTraversal_reportsMissingWeights_andChecksVaeEncoder() {
        var blockedTraversal = false
        try {
            modelStore.getModelDir("../escape")
        } catch (_: IllegalArgumentException) {
            blockedTraversal = true
        }
        assertTrue("Path traversal deve ser bloqueado", blockedTraversal)

        val missingStatus = modelStore.inspectModelDirectory("sd15-cpu-default")
        assertFalse(missingStatus.isReady)
        assertFalse(missingStatus.supportsImg2Img)
        assertTrue(missingStatus.missingFiles.any { it.contains("unet.mnn") })
        assertTrue(missingStatus.missingImg2ImgFiles.contains("vae_encoder.mnn"))

        val txtOnlyDir = File(modelsRoot, "txt-only").apply { mkdirs() }
        File(txtOnlyDir, "unet.mnn").writeBytes(byteArrayOf(1))
        File(txtOnlyDir, "clip.mnn").writeBytes(byteArrayOf(1))
        File(txtOnlyDir, "vae_decoder.mnn").writeBytes(byteArrayOf(1))
        assertTrue(modelStore.isTokenizerAssetPresent())
        assertTrue(modelStore.ensureTokenizerInModelDir("txt-only"))

        val txtOnlyStatus = modelStore.inspectModelDirectory("txt-only")
        assertTrue(txtOnlyStatus.isReady)
        assertFalse(txtOnlyStatus.supportsImg2Img)
        assertTrue(modelStore.listInstalledModelIds().contains("txt-only"))
        assertFalse(modelStore.listImg2ImgReadyModelIds().contains("txt-only"))

        File(txtOnlyDir, "vae_encoder.mnn").writeBytes(byteArrayOf(1))
        val fullStatus = modelStore.inspectModelDirectory("txt-only")
        assertTrue(fullStatus.supportsImg2Img)
        assertTrue(modelStore.listImg2ImgReadyModelIds().contains("txt-only"))
    }

    @Test
    fun adapterAndMapper_handleTxt2ImgImg2ImgInpaintApprovedSelectionAndCancellation() = runTest {
        val samplePngBase64 = createTinyPngBase64(Color.rgb(40, 120, 200))
        val inpaintResultPngBase64 = createHalfEditedHalfPreservedPngBase64()
        val capturedRequestBodies = mutableListOf<String>()

        val server = ServerSocket(0)
        val executor = Executors.newCachedThreadPool()
        val slowStreamStarted = CompletableDeferred<Unit>()
        var slowMode = false

        val acceptThread = Thread {
            while (!server.isClosed) {
                val client = runCatching { server.accept() }.getOrNull() ?: break
                executor.execute {
                    client.use { socket ->
                        val reader = socket.getInputStream().bufferedReader()
                        val requestLine = reader.readLine().orEmpty()
                        var contentLength = 0
                        while (true) {
                            val header = reader.readLine() ?: break
                            if (header.isEmpty()) break
                            if (header.startsWith("Content-Length:", ignoreCase = true)) {
                                contentLength = header.substringAfter(":").trim().toIntOrNull() ?: 0
                            }
                        }
                        val body = if (contentLength > 0) {
                            val buf = CharArray(contentLength)
                            var readTotal = 0
                            while (readTotal < contentLength) {
                                val count = reader.read(buf, readTotal, contentLength - readTotal)
                                if (count <= 0) break
                                readTotal += count
                            }
                            String(buf, 0, readTotal)
                        } else {
                            ""
                        }
                        if (body.isNotBlank()) capturedRequestBodies += body

                        val out = socket.getOutputStream()
                        when {
                            requestLine.startsWith("GET /health") -> {
                                out.write(
                                    ("HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\nok")
                                        .toByteArray(Charsets.UTF_8)
                                )
                                out.flush()
                            }
                            requestLine.startsWith("POST /generate") -> {
                                out.write(
                                    ("HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nCache-Control: no-cache\r\nConnection: close\r\n\r\n")
                                        .toByteArray(Charsets.UTF_8)
                                )
                                out.flush()
                                if (!slowMode) {
                                    out.write(
                                        ("event: progress\ndata: {\"step\":1,\"total_steps\":2}\n\n")
                                            .toByteArray(Charsets.UTF_8)
                                    )
                                    out.flush()
                                    val reqJson = runCatching { JSONObject(body) }.getOrNull()
                                    val responseImg = if (reqJson?.has("mask") == true) {
                                        inpaintResultPngBase64
                                    } else {
                                        samplePngBase64
                                    }
                                    out.write(
                                        ("event: complete\ndata: {\"image\":\"$responseImg\",\"format\":\"png\",\"generation_time_ms\":850,\"width\":128,\"height\":128}\n\n")
                                            .toByteArray(Charsets.UTF_8)
                                    )
                                    out.flush()
                                } else {
                                    out.write(
                                        ("event: progress\ndata: {\"step\":1,\"total_steps\":10}\n\n")
                                            .toByteArray(Charsets.UTF_8)
                                    )
                                    out.flush()
                                    slowStreamStarted.complete(Unit)
                                    runCatching { Thread.sleep(5_000) }
                                }
                            }
                        }
                    }
                }
            }
        }
        acceptThread.start()

        try {
            val adapter = MnnGenerationAdapter(
                context = context,
                modelStore = modelStore,
                privateImageStorage = storage,
                port = server.localPort,
                manageForegroundService = false
            )
            val mapper = GenerationRequestMapper()

            // Cria projeto + imagem original 128x128 + máscara editável (metade esquerda) + máscara bloqueada (metade direita)
            val baseBmp = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.rgb(40, 120, 200))
            }
            val baseBytes = ByteArrayOutputStream().also { baseBmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
            val baseFile = storage.savePrivateBytes("proj_etapa8", "input", "base.png", baseBytes)

            val editMaskAlpha = IntArray(128 * 128) { idx -> if ((idx % 128) < 64) 255 else 0 }
            val lockMaskAlpha = IntArray(128 * 128) { idx -> if ((idx % 128) >= 64) 255 else 0 }
            val editMaskFile = BitmapMaskCodec.saveAlphaMaskPng(storage, "proj_etapa8", "masks", "edit.png", editMaskAlpha, 128, 128)
            val lockMaskFile = BitmapMaskCodec.saveAlphaMaskPng(storage, "proj_etapa8", "masks", "lock.png", lockMaskAlpha, 128, 128)

            val unapprovedSelection = SelectionPackage(
                projectId = "proj_etapa8",
                originalImagePath = baseFile.absolutePath,
                imageWidth = 128,
                imageHeight = 128,
                exifOrientationCorrected = true,
                masks = listOf(
                    RegionMask("edit_left", "Editar", RegionCategory.CLOTHING, editMaskFile.absolutePath, 128, 128, 0.9f, 0.5f, editable = true, locked = false),
                    RegionMask("face_right", "Rosto", RegionCategory.FACE, lockMaskFile.absolutePath, 128, 128, 0.95f, 0.5f, editable = true, locked = true)
                ),
                landmarks = emptyList(),
                confidenceByRegion = mapOf("edit_left" to 0.9f, "face_right" to 0.95f),
                unrecognizedRegions = emptyList(),
                manualEdits = emptyList(),
                version = 2,
                approved = false,
                engineSummary = "Teste Etapa 8"
            )

            // 1. Mapper puro não realiza verificação paralela; o bloqueio ocorre exclusivamente via Módulo 2 no Motor Central
            val unapprovedMapped = mapper.map(
                projectId = "proj_etapa8",
                modelId = "txt-only",
                mode = GenerationMode.INPAINT,
                promptPositive = "red jacket",
                promptNegative = "",
                inputImagePath = baseFile.absolutePath,
                selection = unapprovedSelection,
                width = 128,
                height = 128,
                steps = 4,
                cfg = 7.0f,
                seed = 42L,
                scheduler = "dpm",
                denoiseStrength = 0.6f
            )
            val motorCentral = MotorCentralGeracaoEdicao(
                restrictionsRootDir = File(tempDir, "restrictions_central"),
                generator = adapter,
                modelStore = modelStore,
                requestMapper = mapper,
                privateImageStorage = storage
            )
            val blockedResult = motorCentral.executeGeneration(unapprovedMapped.request)
            assertFalse("Seleção não aprovada deve ser bloqueada pelo Módulo 2 no Motor Central", blockedResult.success)
            assertTrue("Nenhuma chamada HTTP /generate pode ocorrer quando bloqueada", capturedRequestBodies.isEmpty())

            // 2. Com seleção aprovada, mapper produz INPAINT válido preservando região bloqueada
            val approvedSelection = unapprovedSelection.withSafeApproval(includeDiskFileHashes = false)
            val mappedInpaint = mapper.map(
                projectId = "proj_etapa8",
                modelId = "txt-only",
                mode = GenerationMode.INPAINT,
                promptPositive = "red jacket",
                promptNegative = "blurry",
                inputImagePath = baseFile.absolutePath,
                selection = approvedSelection,
                width = 128,
                height = 128,
                steps = 4,
                cfg = 7.0f,
                seed = 42L,
                scheduler = "dpm",
                denoiseStrength = 0.65f
            )
            assertTrue(mappedInpaint.request.inputImageBase64.isNotBlank())
            assertTrue(mappedInpaint.request.maskBase64.isNotBlank())
            assertEquals(1, mappedInpaint.lockedPreservedCount)

            val progressList = mutableListOf<GenerationProgress>()
            val inpaintResult = adapter.generate(mappedInpaint.request) { progressList += it }
            assertTrue("inpaint deve concluir com sucesso: ${inpaintResult.errorMessage}", inpaintResult.success)
            assertEquals(1, progressList.size)
            assertNotNull(inpaintResult.outputImagePath)
            val outFile = File(inpaintResult.outputImagePath!!)
            assertTrue(outFile.isFile && outFile.length() > 0L)

            val wireSent = JSONObject(capturedRequestBodies.last())
            assertTrue(wireSent.has("image"))
            assertTrue(wireSent.has("mask"))

            // 3. Comparar áreas preservadas vs editadas
            val outBmp = android.graphics.BitmapFactory.decodeFile(outFile.absolutePath)
            val cmp = GenerationRequestMapper.compareBitmapsByMask(baseBmp, outBmp, mappedInpaint.combinedMaskAlpha)
            assertTrue("Área preservada deve manter alta fidelidade (${cmp.preservationScorePercent}%)", cmp.preservationScorePercent > 95f)
            assertTrue("Área editada deve refletir alteração (${cmp.meanEditedDelta})", cmp.meanEditedDelta > 0.25f)
            outBmp.recycle()
            baseBmp.recycle()

            // 4. IMG2IMG também conclui com payload image sem mask
            val mappedImg2Img = mapper.map(
                projectId = "proj_etapa8",
                modelId = "txt-only",
                mode = GenerationMode.IMG2IMG,
                promptPositive = "cinematic tone",
                promptNegative = "",
                inputImagePath = baseFile.absolutePath,
                selection = approvedSelection,
                width = 128,
                height = 128,
                steps = 4,
                cfg = 7.0f,
                seed = 7L,
                scheduler = "dpm",
                denoiseStrength = 0.5f
            )
            val img2imgResult = adapter.generate(mappedImg2Img.request) {}
            assertTrue(img2imgResult.success)
            val img2imgWire = JSONObject(capturedRequestBodies.last())
            assertTrue(img2imgWire.has("image"))
            assertFalse(img2imgWire.has("mask"))

            // 5. Cancelamento ativo interrompe stream SSE sem travar
            slowMode = true
            var cancelled = false
            val job = launch {
                try {
                    adapter.generate(
                        GenerationRequest(
                            projectId = "proj_etapa8",
                            mode = GenerationMode.TXT2IMG,
                            promptPositive = "slow test",
                            width = 256,
                            height = 256,
                            steps = 10
                        )
                    ) {}
                } catch (_: CancellationException) {
                    cancelled = true
                }
            }
            slowStreamStarted.await()
            adapter.cancelActiveGeneration()
            job.cancel()
            job.join()
            assertTrue("Cancelamento de geração SSE deve propagar/encerrar limpo", cancelled)
            assertEquals(BackendRuntimeState.READY, adapter.backendState.value)
        } finally {
            server.close()
            executor.shutdownNow()
        }
    }

    private fun createTinyPngBase64(color: Int): String {
        val bmp = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        val baos = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, baos)
        bmp.recycle()
        return Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
    }

    private fun createHalfEditedHalfPreservedPngBase64(): String {
        val bmp = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
        Canvas(bmp).apply {
            drawColor(Color.rgb(40, 120, 200)) // metade direita preservada
            drawRect(0f, 0f, 64f, 128f, Paint().apply { color = Color.rgb(230, 50, 40) }) // metade esquerda editada
        }
        val baos = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, baos)
        bmp.recycle()
        return Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
    }
}
