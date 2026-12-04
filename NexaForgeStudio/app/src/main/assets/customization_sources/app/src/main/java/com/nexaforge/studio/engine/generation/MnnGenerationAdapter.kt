package com.nexaforge.studio.engine.generation

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.os.SystemClock
import android.util.Base64
import androidx.core.content.ContextCompat
import com.nexaforge.studio.core.diagnostics.AppDiagnosticsCenter
import com.nexaforge.studio.core.diagnostics.DiagnosticSeverity
import com.nexaforge.studio.core.storage.PrivateImageStorage
import com.nexaforge.studio.domain.model.BackendRuntimeState
import com.nexaforge.studio.domain.model.EngineCapabilities
import com.nexaforge.studio.domain.model.GenerationMode
import com.nexaforge.studio.domain.model.GenerationProgress
import com.nexaforge.studio.domain.model.GenerationRequest
import com.nexaforge.studio.domain.model.GenerationResult
import com.nexaforge.studio.domain.model.LoadResult
import com.nexaforge.studio.domain.model.LocalDreamWireProtocol
import com.nexaforge.studio.domain.model.SseEventParsed
import com.nexaforge.studio.engine.core.RestrictionProfileId
import com.nexaforge.studio.engine.core.RestrictionProfileState
import com.nexaforge.studio.engine.core.WorkspaceRulesPolicy
import com.nexaforge.studio.engine.restrictions.MaskRestrictionStage
import com.nexaforge.studio.engine.restrictions.MaskRestrictionsEngine
import com.nexaforge.studio.service.BackendRuntimeBus
import com.nexaforge.studio.service.ImageBackendService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

/**
 * Para que serve: Adaptador Kotlin do motor de geração MNN/SD 1.5 que comunica com o processo
 * nativo via loopback HTTP/SSE local (127.0.0.1), delegando validações de máscara exclusivamente ao Módulo 2.
 */
class MnnGenerationAdapter(
    private val context: Context,
    private val modelStore: MnnModelStore,
    private val privateImageStorage: PrivateImageStorage,
    private val port: Int = ImageBackendService.DEFAULT_PORT,
    private val manageForegroundService: Boolean = true,
    private val maskRestrictionsEngine: MaskRestrictionsEngine = MaskRestrictionsEngine()
) : ImageGenerationEngine {

    private val _backendState = MutableStateFlow(BackendRuntimeState.STOPPED)
    override val backendState: StateFlow<BackendRuntimeState> = _backendState.asStateFlow()

    @Volatile
    private var activeConnection: HttpURLConnection? = null

    @Volatile
    private var activeModelId: String? = null

    @Volatile
    private var activeSupportsImg2Img: Boolean = false

    override suspend fun inspectCapabilities(): EngineCapabilities = withContext(Dispatchers.IO) {
        val executablePresent = modelStore.isNativeExecutablePresent()
        val tokenizerPresent = modelStore.isTokenizerAssetPresent()
        val installedModels = modelStore.listInstalledModelIds()
        val img2ImgModels = modelStore.listImg2ImgReadyModelIds()
        val supportsImg2Img = img2ImgModels.isNotEmpty()

        val missing = mutableListOf<String>()
        if (!executablePresent) missing += "Binário nativo libstable_diffusion_core.so ausente"
        if (installedModels.isEmpty()) {
            missing += "Nenhum pacote SD 1.5 MNN completo em files/models/sd15/<id>/ (unet.mnn, clip_v2.mnn, vae_decoder.mnn, tokenizer.json, pos_emb.bin, token_emb.bin)"
        } else if (!tokenizerPresent) {
            missing += "Tokenizador tokenizer.json ausente"
        }

        val missingImg2Img = if (supportsImg2Img) {
            emptyList()
        } else {
            listOf("vae_encoder.mnn ausente (necessário para img2img e inpaint)")
        }

        val modes = if (supportsImg2Img) {
            listOf(GenerationMode.TXT2IMG, GenerationMode.IMG2IMG, GenerationMode.INPAINT)
        } else {
            listOf(GenerationMode.TXT2IMG)
        }

        EngineCapabilities(
            backendName = "MNN SD 1.5 CPU (isolado)",
            supportedModes = modes,
            supportedSchedulers = LocalDreamWireProtocol.SUPPORTED_SCHEDULERS,
            maxWidth = 512,
            maxHeight = 512,
            cpuOnly = true,
            nativeExecutablePresent = executablePresent,
            tokenizerAssetPresent = tokenizerPresent,
            installedModelIds = installedModels,
            missingRequirements = missing,
            supportsImg2Img = supportsImg2Img,
            missingImg2ImgRequirements = missingImg2Img
        )
    }

    override suspend fun loadModel(modelId: String): LoadResult = withContext(Dispatchers.IO) {
        val status = modelStore.inspectModelDirectory(modelId)
        if (!status.isReady) {
            val msg = "Modelo '$modelId' incompleto. Arquivos ausentes: ${status.missingFiles.joinToString(", ")}"
            _backendState.value = BackendRuntimeState.STOPPED
            BackendRuntimeBus.update(BackendRuntimeState.STOPPED, null, msg)
            AppDiagnosticsCenter.reportError(
                title = "Modelo SD 1.5 MNN incompleto ou ausente",
                whereHappened = "MnnGenerationAdapter.loadModel -> MnnModelStore.inspectModelDirectory",
                moment = "Carregamento do modelo '$modelId'",
                whatCaused = msg,
                triggeringCall = "MnnGenerationAdapter.loadModel(modelId=$modelId)",
                recentLogs = BackendRuntimeBus.status.value.recentLogs
            )
            return@withContext LoadResult(false, modelId, BackendRuntimeState.STOPPED, msg)
        }

        if (!modelStore.isNativeExecutablePresent()) {
            val msg = "Executável nativo libstable_diffusion_core.so não encontrado no APK."
            _backendState.value = BackendRuntimeState.ERROR
            AppDiagnosticsCenter.reportError(
                title = "Binário nativo de inferência ausente",
                whereHappened = "MnnGenerationAdapter.loadModel -> MnnModelStore.isNativeExecutablePresent",
                moment = "Verificação do executável C++ antes de iniciar '$modelId'",
                whatCaused = msg,
                triggeringCall = "MnnGenerationAdapter.loadModel(modelId=$modelId)",
                recentLogs = BackendRuntimeBus.status.value.recentLogs
            )
            return@withContext LoadResult(false, modelId, BackendRuntimeState.ERROR, msg)
        }

        if (!modelStore.ensureTokenizerInModelDir(modelId)) {
            val msg = "Falha ao preparar tokenizer.json em ${status.directory.absolutePath}"
            _backendState.value = BackendRuntimeState.ERROR
            AppDiagnosticsCenter.reportError(
                title = "Falha ao preparar tokenizador MNN",
                whereHappened = "MnnGenerationAdapter.loadModel -> MnnModelStore.ensureTokenizerInModelDir",
                moment = "Preparação dos assets do modelo '$modelId'",
                whatCaused = msg,
                triggeringCall = "MnnGenerationAdapter.loadModel(modelId=$modelId)",
                recentLogs = BackendRuntimeBus.status.value.recentLogs
            )
            return@withContext LoadResult(false, modelId, BackendRuntimeState.ERROR, msg)
        }

        _backendState.value = BackendRuntimeState.STARTING
        if (manageForegroundService) {
            BackendRuntimeBus.update(
                BackendRuntimeState.STARTING,
                modelId,
                "Iniciando backend MNN para '$modelId'..."
            )
            ContextCompat.startForegroundService(
                context,
                ImageBackendService.createStartIntent(
                    context = context,
                    modelId = modelId,
                    modelDir = status.directory.absolutePath,
                    port = port,
                    enableImg2Img = status.vaeEncoderPresent
                )
            )
            val terminal = withTimeoutOrNull(65_000L) {
                BackendRuntimeBus.status.first {
                    (it.state == BackendRuntimeState.READY && it.activeModelId == modelId) ||
                        it.state == BackendRuntimeState.ERROR ||
                        (it.state == BackendRuntimeState.STOPPED && it.activeModelId == null)
                }
            }
            if (terminal == null || terminal.state != BackendRuntimeState.READY) {
                val errMsg = terminal?.message ?: "Timeout aguardando backend MNN ficar pronto."
                _backendState.value = BackendRuntimeState.ERROR
                AppDiagnosticsCenter.reportError(
                    title = "Backend MNN não ficou pronto",
                    whereHappened = "MnnGenerationAdapter.loadModel -> BackendRuntimeBus.status",
                    moment = "Inicialização do serviço foreground para '$modelId'",
                    whatCaused = errMsg,
                    triggeringCall = "MnnGenerationAdapter.loadModel(modelId=$modelId) -> wait READY",
                    recentLogs = BackendRuntimeBus.status.value.recentLogs
                )
                return@withContext LoadResult(false, modelId, BackendRuntimeState.ERROR, errMsg)
            }
        } else {
            if (!checkLoopbackHealth()) {
                val errMsg = "Endpoint /health indisponível na porta $port."
                _backendState.value = BackendRuntimeState.ERROR
                AppDiagnosticsCenter.reportError(
                    title = "Endpoint local /health inacessível",
                    whereHappened = "MnnGenerationAdapter.loadModel -> checkLoopbackHealth",
                    moment = "Conexão HTTP com backend na porta $port",
                    whatCaused = errMsg,
                    triggeringCall = "MnnGenerationAdapter.loadModel(modelId=$modelId) -> GET /health",
                    recentLogs = BackendRuntimeBus.status.value.recentLogs
                )
                return@withContext LoadResult(false, modelId, BackendRuntimeState.ERROR, errMsg)
            }
        }

        activeModelId = modelId
        activeSupportsImg2Img = status.vaeEncoderPresent
        _backendState.value = BackendRuntimeState.READY
        val modeNote = if (status.vaeEncoderPresent) {
            "txt2img, img2img e inpaint ativos"
        } else {
            "apenas txt2img ativo (vae_encoder.mnn ausente)"
        }
        LoadResult(true, modelId, BackendRuntimeState.READY, "Modelo '$modelId' pronto ($modeNote).")
    }

    override suspend fun unloadModel() = withContext(Dispatchers.IO) {
        cancelActiveGeneration()
        if (manageForegroundService) {
            context.startService(ImageBackendService.createStopIntent(context))
        }
        activeModelId = null
        activeSupportsImg2Img = false
        _backendState.value = BackendRuntimeState.STOPPED
        BackendRuntimeBus.update(BackendRuntimeState.STOPPED, null, "Modelo descarregado e RAM liberada.")
    }

    override suspend fun generate(
        request: GenerationRequest,
        onProgress: (GenerationProgress) -> Unit
    ): GenerationResult = withContext(Dispatchers.IO) {
        coroutineContext.ensureActive()

        // Para que serve: garante que toda execução direta no adaptador passe pelo Módulo 2 (Motor de Máscaras);
        // se o módulo falhar internamente sem reprovar regra, registra no relatório e continua a geração.
        if (request.selection != null || request.mode == GenerationMode.INPAINT) {
            val maskEval = try {
                maskRestrictionsEngine.evaluate(
                    stage = MaskRestrictionStage.PRE_INPAINT_OR_GENERATION,
                    mode = request.mode,
                    selection = request.selection,
                    originalImagePath = request.inputImagePath ?: request.selection?.originalImagePath,
                    promptPositive = request.promptPositive,
                    promptNegative = request.promptNegative,
                    activeProfile = RestrictionProfileState(
                        profileId = RestrictionProfileId.FAMILIAR,
                        rules = emptyList()
                    ),
                    workspacePolicy = WorkspaceRulesPolicy(
                        activeProfileId = RestrictionProfileId.FAMILIAR,
                        requireExifOrientationFix = false
                    ),
                    requireFilesOnDisk = false,
                    hasPreEncodedMask = request.maskBase64.isNotBlank(),
                    requireApprovalSeal = (request.selection?.approvalSealSha256?.isNotBlank() == true)
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                AppDiagnosticsCenter.reportError(
                    title = "Falha interna no Motor de Máscaras (adaptador MNN)",
                    whereHappened = "MnnGenerationAdapter.generate -> MaskRestrictionsEngine.evaluate",
                    moment = "Pré-validação de máscara para modo ${request.mode.wireValue}",
                    whatCaused = t.message ?: t.javaClass.simpleName,
                    triggeringCall = "MnnGenerationAdapter.generate(mode=${request.mode.wireValue}, modelId=${request.modelId})",
                    throwable = t,
                    whyOverride = "O módulo de máscaras falhou ao executar e foi registrado no relatório sem bloquear a operação.",
                    severity = DiagnosticSeverity.ERROR,
                    showPopup = false
                )
                null
            }
            if (maskEval != null && !maskEval.allowed) {
                val msg = maskEval.blockingReason ?: "Seleção ou máscara recusada pelo Motor de Máscaras (Módulo 2)."
                AppDiagnosticsCenter.reportRuleBlock(
                    title = "Geração bloqueada pelo Motor de Máscaras (Módulo 2)",
                    whereHappened = "MnnGenerationAdapter.generate -> MaskRestrictionsEngine",
                    moment = "Pré-validação de máscara para modo ${request.mode.wireValue}",
                    blockingReason = msg,
                    triggeringCall = "MnnGenerationAdapter.generate(mode=${request.mode.wireValue}, modelId=${request.modelId})",
                    ruleId = maskEval.triggeredRuleId
                )
                return@withContext GenerationResult(success = false, errorMessage = msg)
            }
        }

        val validationError = request.validate(maxCpuEdgePx = 512)
        if (validationError != null) {
            AppDiagnosticsCenter.reportError(
                title = "Parâmetros inválidos na requisição de geração",
                whereHappened = "MnnGenerationAdapter.generate -> GenerationRequest.validate",
                moment = "Validação de entrada ${request.mode.wireValue} (${request.width}x${request.height}, ${request.steps} steps)",
                whatCaused = validationError,
                triggeringCall = "MnnGenerationAdapter.generate(modelId=${request.modelId})"
            )
            return@withContext GenerationResult(success = false, errorMessage = validationError)
        }

        if (request.mode != GenerationMode.TXT2IMG && manageForegroundService) {
            val status = modelStore.inspectModelDirectory(request.modelId)
            if (!status.vaeEncoderPresent) {
                val msg = "Modo ${request.mode.wireValue} exige vae_encoder.mnn instalado em ${status.directory.absolutePath}."
                AppDiagnosticsCenter.reportError(
                    title = "Codificador VAE ausente para ${request.mode.wireValue}",
                    whereHappened = "MnnGenerationAdapter.generate -> MnnModelStore.inspectModelDirectory",
                    moment = "Verificação de pré-requisitos para ${request.mode.wireValue}",
                    whatCaused = msg,
                    triggeringCall = "MnnGenerationAdapter.generate(mode=${request.mode.wireValue}, modelId=${request.modelId})"
                )
                return@withContext GenerationResult(success = false, errorMessage = msg)
            }
        }

        val needsReload = if (manageForegroundService) {
            activeModelId != request.modelId ||
                (request.mode != GenerationMode.TXT2IMG && !activeSupportsImg2Img) ||
                (_backendState.value != BackendRuntimeState.READY && !checkLoopbackHealth())
        } else {
            _backendState.value != BackendRuntimeState.READY && !checkLoopbackHealth()
        }
        if (needsReload) {
            val loadRes = loadModel(request.modelId)
            if (!loadRes.success) {
                return@withContext GenerationResult(success = false, errorMessage = loadRes.message)
            }
        }

        val startedAt = SystemClock.elapsedRealtime()
        _backendState.value = BackendRuntimeState.GENERATING
        BackendRuntimeBus.update(
            BackendRuntimeState.GENERATING,
            request.modelId,
            "Executando ${request.mode.wireValue} (${request.width}x${request.height}, ${request.steps} steps)..."
        )

        val payload = LocalDreamWireProtocol.buildGeneratePayload(request)
        val url = URL("http://127.0.0.1:$port/generate")
        val conn = (url.openConnection() as HttpURLConnection)
        activeConnection = conn

        try {
            conn.connectTimeout = 4_000
            conn.readTimeout = 30 * 60 * 1000
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.setRequestProperty("Accept", "text/event-stream")
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }

            val statusCode = conn.responseCode
            if (statusCode !in 200..299) {
                val errBody = conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                throw IllegalStateException("Backend retornou HTTP $statusCode: $errBody")
            }

            var currentEvent = ""
            var finalResult: GenerationResult? = null

            conn.inputStream.bufferedReader().use { reader ->
                while (true) {
                    coroutineContext.ensureActive()
                    val line = reader.readLine() ?: break
                    when {
                        line.isBlank() -> {
                            currentEvent = ""
                        }
                        line.startsWith("event:") -> {
                            currentEvent = line.substringAfter("event:").trim()
                        }
                        line.startsWith("data:") -> {
                            val dataJson = line.substringAfter("data:").trim()
                            when (val parsed = LocalDreamWireProtocol.parseSseEvent(currentEvent, dataJson)) {
                                is SseEventParsed.Progress -> {
                                    onProgress(
                                        GenerationProgress(
                                            step = parsed.step,
                                            totalSteps = parsed.totalSteps,
                                            fraction = parsed.fraction,
                                            statusMessage = "Passo ${parsed.step}/${parsed.totalSteps}"
                                        )
                                    )
                                }
                                is SseEventParsed.Complete -> {
                                    val savedFile = decodeAndSaveOutputImage(request, parsed)
                                    val elapsed = if (parsed.durationMillis > 0L) {
                                        parsed.durationMillis
                                    } else {
                                        SystemClock.elapsedRealtime() - startedAt
                                    }
                                    finalResult = GenerationResult(
                                        success = true,
                                        outputImagePath = savedFile.absolutePath,
                                        durationMillis = elapsed,
                                        usedSeed = request.seed
                                    )
                                    break
                                }
                                is SseEventParsed.Error -> {
                                    throw IllegalStateException(parsed.message)
                                }
                                null -> Unit
                            }
                            currentEvent = ""
                        }
                    }
                }
            }

            val result = finalResult ?: throw IllegalStateException("Stream SSE encerrou sem evento complete.")
            val savedPath = result.outputImagePath
            if (savedPath.isNullOrBlank() || !File(savedPath).isFile || File(savedPath).length() == 0L) {
                AppDiagnosticsCenter.reportExecutionMismatch(
                    title = "Geração não produziu arquivo de imagem válido",
                    whereHappened = "MnnGenerationAdapter.generate -> decodeAndSaveOutputImage",
                    moment = "Finalização da inferência ${request.mode.wireValue} com '${request.modelId}'",
                    expectedOutcome = "Arquivo PNG/JPEG gravado em disco com bytes da imagem gerada",
                    actualOutcome = "Arquivo ausente ou vazio em '$savedPath'",
                    triggeringCall = "MnnGenerationAdapter.generate(mode=${request.mode.wireValue}, modelId=${request.modelId})",
                    recentLogs = BackendRuntimeBus.status.value.recentLogs
                )
                return@withContext GenerationResult(
                    success = false,
                    durationMillis = result.durationMillis,
                    usedSeed = request.seed,
                    errorMessage = "Falha de integridade: arquivo de saída não foi gravado em disco."
                )
            }
            _backendState.value = BackendRuntimeState.READY
            BackendRuntimeBus.update(
                BackendRuntimeState.READY,
                request.modelId,
                "Imagem gerada em ${result.durationMillis} ms."
            )
            result
        } catch (e: CancellationException) {
            _backendState.value = if (checkLoopbackHealth()) BackendRuntimeState.READY else BackendRuntimeState.STOPPED
            BackendRuntimeBus.update(_backendState.value, activeModelId, "Geração cancelada pelo usuário.")
            throw e
        } catch (e: Exception) {
            val msg = e.message ?: "Falha durante geração local."
            _backendState.value = BackendRuntimeState.ERROR
            BackendRuntimeBus.update(BackendRuntimeState.ERROR, activeModelId, msg)
            AppDiagnosticsCenter.reportError(
                title = "Erro na geração de imagem (${request.mode.wireValue})",
                whereHappened = "MnnGenerationAdapter.generate -> HTTP POST 127.0.0.1:$port/generate",
                moment = "Execução da inferência local para modelo '${request.modelId}' (${request.width}x${request.height}, ${request.steps} steps)",
                whatCaused = msg,
                triggeringCall = "MnnGenerationAdapter.generate(mode=${request.mode.wireValue}, modelId=${request.modelId}, seed=${request.seed})",
                throwable = e,
                recentLogs = BackendRuntimeBus.status.value.recentLogs
            )
            GenerationResult(success = false, durationMillis = SystemClock.elapsedRealtime() - startedAt, errorMessage = msg)
        } finally {
            activeConnection = null
            conn.disconnect()
        }
    }

    override fun cancelActiveGeneration() {
        runCatching { activeConnection?.disconnect() }
        activeConnection = null
    }

    private fun decodeAndSaveOutputImage(
        request: GenerationRequest,
        complete: SseEventParsed.Complete
    ): File {
        require(complete.imageBase64.isNotBlank()) { "Evento complete não trouxe imagem codificada." }
        val bytes = Base64.decode(complete.imageBase64, Base64.DEFAULT)
        val projectId = request.projectId.ifBlank { "quick_gen" }
        val fileName = "gen_${System.currentTimeMillis()}.${if (complete.format == "jpeg") "jpg" else "png"}"

        val rawDecodedBytes = if (complete.format.equals("raw", ignoreCase = true)) {
            val w = complete.width.coerceAtLeast(1)
            val h = complete.height.coerceAtLeast(1)
            val pixels = IntArray(w * h)
            val maxCount = minOf(pixels.size, bytes.size / 3)
            for (i in 0 until maxCount) {
                val idx = i * 3
                val r = bytes[idx].toInt() and 0xFF
                val g = bytes[idx + 1].toInt() and 0xFF
                val b = bytes[idx + 2].toInt() and 0xFF
                pixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
            val bmp = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
            val baos = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.PNG, 100, baos)
            bmp.recycle()
            baos.toByteArray()
        } else {
            bytes
        }

        val finalBytes = if (
            request.mode == GenerationMode.INPAINT &&
            (!request.inputImagePath.isNullOrBlank() || request.inputImageBase64.isNotBlank()) &&
            request.maskBase64.isNotBlank()
        ) {
            val maxDecodeEdge = maxOf(request.width, request.height, 1024)
            val origFile = request.inputImagePath?.takeIf { it.isNotBlank() }?.let { File(it) }
            val origBmp = if (origFile != null && origFile.isFile) {
                GenerationRequestMapper.decodeOrientedBitmap(origFile, maxEdge = maxDecodeEdge)
            } else {
                val baseBytes = Base64.decode(request.inputImageBase64, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(baseBytes, 0, baseBytes.size)
                    ?: throw IllegalStateException("Não foi possível decodificar imagem base para composição de inpaint.")
            }
            val genBmp = BitmapFactory.decodeByteArray(rawDecodedBytes, 0, rawDecodedBytes.size)
            val maskBytes = Base64.decode(request.maskBase64, Base64.DEFAULT)
            val maskBmp = BitmapFactory.decodeByteArray(maskBytes, 0, maskBytes.size)
            try {
                require(genBmp != null && maskBmp != null) {
                    "Não foi possível decodificar imagem gerada ou máscara para composição final de inpaint."
                }
                val blended = InpaintBlendUtils.blendInpaintResult(
                    originalBitmap = origBmp,
                    cropRect = Rect(0, 0, origBmp.width, origBmp.height),
                    maskBitmap = maskBmp,
                    resultBitmap = genBmp
                )
                try {
                    val baos = ByteArrayOutputStream()
                    blended.compress(Bitmap.CompressFormat.PNG, 100, baos)
                    baos.toByteArray()
                } finally {
                    blended.recycle()
                }
            } finally {
                origBmp.recycle()
                genBmp?.recycle()
                maskBmp?.recycle()
            }
        } else {
            rawDecodedBytes
        }

        return privateImageStorage.savePrivateBytes(
            projectId = projectId,
            folderName = "generated",
            fileName = fileName,
            bytes = finalBytes
        )
    }

    private fun checkLoopbackHealth(): Boolean {
        val conn = (URL("http://127.0.0.1:$port/health").openConnection() as HttpURLConnection)
        return try {
            conn.connectTimeout = 400
            conn.readTimeout = 400
            conn.requestMethod = "GET"
            conn.responseCode == HttpURLConnection.HTTP_OK
        } catch (_: Exception) {
            false
        } finally {
            conn.disconnect()
        }
    }
}
