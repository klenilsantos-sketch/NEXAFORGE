package com.nexaforge.studio.feature.generation

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nexaforge.studio.core.diagnostics.AppDiagnosticsCenter
import com.nexaforge.studio.data.repository.ProjectRepository
import com.nexaforge.studio.domain.model.BackendParameterLimits
import com.nexaforge.studio.domain.model.BackendRuntimeState
import com.nexaforge.studio.domain.model.EngineCapabilities
import com.nexaforge.studio.domain.model.GenerationHistoryRecord
import com.nexaforge.studio.domain.model.GenerationMode
import com.nexaforge.studio.domain.model.GenerationRequest
import com.nexaforge.studio.domain.model.MeasuredProfileBenchmark
import com.nexaforge.studio.domain.model.PreservedVsEditedComparison
import com.nexaforge.studio.domain.model.ProjectRecord
import com.nexaforge.studio.domain.model.QualityProfileId
import com.nexaforge.studio.domain.model.QualityProfilePreset
import com.nexaforge.studio.domain.model.SelectableAiProfile
import com.nexaforge.studio.domain.model.SelectionPackage
import com.nexaforge.studio.domain.usecase.GenerateImageUseCase
import com.nexaforge.studio.engine.core.MotorCentralGeracaoEdicao
import com.nexaforge.studio.engine.core.RestrictionProfileId
import com.nexaforge.studio.engine.generation.DownloadableModelSpec
import com.nexaforge.studio.engine.generation.GenerationRequestMapper
import com.nexaforge.studio.engine.generation.ImageGenerationEngine
import com.nexaforge.studio.engine.generation.MnnModelDownloader
import com.nexaforge.studio.engine.generation.ModelDownloadProgress
import com.nexaforge.studio.engine.orchestration.AiPipelineCoordinator
import com.nexaforge.studio.engine.orchestration.Ia2Decision
import com.nexaforge.studio.engine.orchestration.Ia2PostGenerationEvaluator
import com.nexaforge.studio.prompt.PromptWeightEditor
import com.nexaforge.studio.service.BackendRuntimeBus
import com.nexaforge.studio.ui.components.TaskVisualState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.random.Random

enum class GenerationCompareMode(val label: String) {
    RESULT("Resultado"),
    ORIGINAL("Original"),
    MASK("Máscara"),
    SIDE_BY_SIDE("Lado a lado"),
    FIRST_VS_SECOND("1ª vs 2ª IA")
}

data class GenerationUiState(
    val activeProject: ProjectRecord? = null,
    val activeSelection: SelectionPackage? = null,
    val selectedRegionIds: Set<String> = emptySet(),
    val baseImageBitmap: Bitmap? = null,
    val combinedMaskBitmap: Bitmap? = null,
    val combinedMaskAlpha: IntArray? = null,
    val selectedMode: GenerationMode = GenerationMode.TXT2IMG,
    val selectedProfileId: QualityProfileId = QualityProfileId.LEVE_CPU,
    val availableProfiles: List<QualityProfilePreset> = BackendParameterLimits.DEFAULT_PROFILES,
    val activeRestrictionProfileName: String = RestrictionProfileId.FAMILIAR.displayName,
    val measuredBenchmarks: Map<String, MeasuredProfileBenchmark> = emptyMap(),
    val parameterLimits: BackendParameterLimits? = null,
    val physicalTotalRamMb: Long? = null,
    val physicalAvailRamMb: Long? = null,
    val promptPositive: String = "",
    val promptNegative: String = "",
    val width: Int = 256,
    val height: Int = 256,
    val steps: Int = 8,
    val cfg: Float = 6.5f,
    val seed: Long = 42L,
    val seedInputText: String = "42",
    val denoiseStrength: Float = 0.55f,
    val scheduler: String = "dpm",
    val selectedModelId: String = GenerationRequest.DEFAULT_SD15_MODEL_ID,
    val availableAiProfiles: List<SelectableAiProfile> = SelectableAiProfile.REGISTERED_SIX_AIS,
    val selectedAiProfileId: String = "epicrealism_cpu",
    val capabilities: EngineCapabilities? = null,
    val backendState: BackendRuntimeState = BackendRuntimeState.STOPPED,
    val backendMessage: String = "Backend MNN parado",
    val backendLogs: List<String> = emptyList(),
    val progressFraction: Float = 0f,
    val resultBitmap: Bitmap? = null,
    val lastOutputPath: String? = null,
    val lastDurationMillis: Long? = null,
    val compareMode: GenerationCompareMode = GenerationCompareMode.RESULT,
    val preservedComparison: PreservedVsEditedComparison? = null,
    val firstPassBitmap: Bitmap? = null,
    val firstPassOutputPath: String? = null,
    val firstPassRequest: GenerationRequest? = null,
    val firstPassMaskAlpha: IntArray? = null,
    val firstPassMaskWidth: Int = 0,
    val firstPassMaskHeight: Int = 0,
    val secondPassBitmap: Bitmap? = null,
    val secondPassDecision: Ia2Decision? = null,
    val secondPassExecutedLocalPass: Boolean = false,
    val secondPassModelId: String? = null,
    val secondPassDurationMillis: Long? = null,
    val secondPassObservations: List<String> = emptyList(),
    val downloadCatalog: List<DownloadableModelSpec> = MnnModelDownloader.OFFICIAL_FREE_CATALOG.filter { it.targetSubdir.startsWith("sd15/") },
    val activeDownload: ModelDownloadProgress? = null,
    val taskState: TaskVisualState = TaskVisualState.AGUARDANDO,
    val statusDetail: String = "Aguardando carregamento do modelo MNN",
    val feedbackMessage: String? = null
) {
    fun currentBenchmarkKey(): String = "${width}x${height}_${steps}_${scheduler}"
}

class GenerationViewModel(
    private val appContext: Context,
    private val generationEngine: ImageGenerationEngine,
    private val generateImageUseCase: GenerateImageUseCase,
    private val coordinator: AiPipelineCoordinator,
    private val requestMapper: GenerationRequestMapper,
    private val projectRepository: ProjectRepository,
    private val motorCentral: MotorCentralGeracaoEdicao? = null,
    private val mnnModelDownloader: MnnModelDownloader? = null,
    private val ia2Evaluator: Ia2PostGenerationEvaluator? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(GenerationUiState())
    val uiState: StateFlow<GenerationUiState> = _uiState.asStateFlow()

    private var activeJob: Job? = null
    private var lastSyncedSavedPositive: String = ""
    private var lastSyncedSavedNegative: String = ""

    init {
        refreshCapabilities()
        refreshPhysicalRamSnapshot()
        viewModelScope.launch {
            BackendRuntimeBus.status.collect { bus ->
                _uiState.update {
                    it.copy(
                        backendState = bus.state,
                        backendMessage = bus.message,
                        backendLogs = bus.recentLogs
                    )
                }
            }
        }
        viewModelScope.launch {
            projectRepository.preferencesFlow.collect { prefs ->
                val changed = prefs.savedPositivePrompt != lastSyncedSavedPositive ||
                    prefs.savedNegativePrompt != lastSyncedSavedNegative
                if (changed) {
                    lastSyncedSavedPositive = prefs.savedPositivePrompt
                    lastSyncedSavedNegative = prefs.savedNegativePrompt
                    _uiState.update { current ->
                        current.copy(
                            promptPositive = if (prefs.savedPositivePrompt.isNotBlank()) prefs.savedPositivePrompt else current.promptPositive,
                            promptNegative = if (prefs.savedNegativePrompt.isNotBlank()) prefs.savedNegativePrompt else current.promptNegative
                        )
                    }
                }
            }
        }
    }

    fun syncWithProject(project: ProjectRecord?) {
        val parsedSelection = project?.maskBundleJson
            ?.takeIf { it.isNotBlank() }
            ?.let { runCatching { SelectionPackage.fromJsonString(it) }.getOrNull() }

        val defaultTargets = parsedSelection?.masks
            ?.filter { !it.locked && it.editable }
            ?.map { it.regionId }
            ?.toSet()
            ?: emptySet()

        viewModelScope.launch {
            val baseBmp = project?.originalImagePath
                ?.takeIf { it.isNotBlank() }
                ?.let { loadSampledBitmap(it, 512) }

            _uiState.update {
                it.copy(
                    activeProject = project,
                    activeSelection = parsedSelection,
                    selectedRegionIds = defaultTargets,
                    baseImageBitmap = baseBmp,
                    preservedComparison = null,
                    activeRestrictionProfileName = motorCentral?.getSnapshot()?.activeProfileId?.displayName
                        ?: it.activeRestrictionProfileName
                )
            }
        }
    }

    fun refreshCapabilities() {
        viewModelScope.launch {
            val caps = generationEngine.inspectCapabilities()
            val limits = BackendParameterLimits.fromCapabilities(caps)
            val chosenModel = caps.installedModelIds.firstOrNull() ?: GenerationRequest.DEFAULT_SD15_MODEL_ID
            refreshPhysicalRamSnapshot()
            _uiState.update { current ->
                val clampedWidth = current.width.coerceIn(limits.minWidth, limits.maxWidth)
                val clampedHeight = current.height.coerceIn(limits.minHeight, limits.maxHeight)
                val clampedSteps = current.steps.coerceIn(limits.minSteps, limits.maxSteps)
                val clampedCfg = current.cfg.coerceIn(limits.minCfg, limits.maxCfg)
                val validScheduler = if (current.scheduler in limits.supportedSchedulers) {
                    current.scheduler
                } else {
                    limits.supportedSchedulers.firstOrNull() ?: "dpm"
                }

                current.copy(
                    capabilities = caps,
                    parameterLimits = limits,
                    selectedModelId = chosenModel,
                    width = clampedWidth,
                    height = clampedHeight,
                    steps = clampedSteps,
                    cfg = clampedCfg,
                    scheduler = validScheduler,
                    activeRestrictionProfileName = motorCentral?.getSnapshot()?.activeProfileId?.displayName
                        ?: current.activeRestrictionProfileName,
                    statusDetail = if (caps.canGenerateNow) {
                        val img2imgLabel = if (caps.supportsImg2Img) " + img2img/inpaint" else " (txt2img; vae_encoder.mnn ausente)"
                        "Modelo $chosenModel detectado$img2imgLabel"
                    } else {
                        "Pesos SD 1.5 MNN ausentes (binário nativo ${if (caps.nativeExecutablePresent) "OK" else "ausente"})"
                    }
                )
            }
        }
    }

    fun selectModel(modelId: String) {
        _uiState.update {
            it.copy(
                selectedModelId = modelId,
                feedbackMessage = "Modelo selecionado: $modelId"
            )
        }
    }

    fun selectAiProfile(profile: SelectableAiProfile) {
        _uiState.update { current ->
            val installed = current.capabilities?.installedModelIds.orEmpty()
            val limits = current.parameterLimits
            val nextModelId = if (profile.mnnModelId in installed) {
                profile.mnnModelId
            } else {
                current.selectedModelId
            }
            val nextSteps = if (limits != null) {
                profile.recommendedSteps.coerceIn(limits.minSteps, limits.maxSteps)
            } else {
                profile.recommendedSteps
            }
            val nextCfg = if (limits != null) {
                profile.recommendedCfg.coerceIn(limits.minCfg, limits.maxCfg)
            } else {
                profile.recommendedCfg
            }
            val nextSched = if (limits != null && profile.recommendedScheduler !in limits.supportedSchedulers) {
                current.scheduler
            } else {
                profile.recommendedScheduler
            }
            current.copy(
                selectedAiProfileId = profile.id,
                selectedModelId = nextModelId,
                steps = nextSteps,
                cfg = nextCfg,
                scheduler = nextSched,
                feedbackMessage = "IA selecionada: ${profile.name} (${profile.definition})"
            )
        }
    }

    fun downloadModel(spec: DownloadableModelSpec) {
        val downloader = mnnModelDownloader ?: run {
            _uiState.update {
                it.copy(feedbackMessage = "MnnModelDownloader indisponível neste contexto.")
            }
            return
        }
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    taskState = TaskVisualState.CARREGANDO_MODELO,
                    activeDownload = ModelDownloadProgress(spec.id, 0L, spec.approximateSizeMb * 1024L * 1024L, "Conectando fonte gratuita..."),
                    statusDetail = "Baixando ${spec.displayName} (~${spec.approximateSizeMb} MB)...",
                    feedbackMessage = null
                )
            }
            val dlResult = downloader.downloadModel(spec) { progress ->
                _uiState.update {
                    it.copy(
                        activeDownload = progress,
                        progressFraction = progress.fraction,
                        statusDetail = progress.phaseLabel
                    )
                }
            }
            refreshCapabilities()
            if (!dlResult.success) {
                AppDiagnosticsCenter.reportError(
                    title = "Falha no download do modelo '${spec.displayName}'",
                    whereHappened = "GenerationViewModel.downloadModel -> MnnModelDownloader.downloadModel",
                    moment = "Download de pesos gratuitos SD 1.5 (${spec.id})",
                    whatCaused = dlResult.message,
                    triggeringCall = "GenerationViewModel.downloadModel(spec=${spec.id})"
                )
            }
            _uiState.update {
                it.copy(
                    activeDownload = null,
                    progressFraction = if (dlResult.success) 1f else 0f,
                    selectedModelId = if (dlResult.success) spec.id else it.selectedModelId,
                    taskState = if (dlResult.success) TaskVisualState.CONCLUIDO else TaskVisualState.ERRO,
                    statusDetail = dlResult.message,
                    feedbackMessage = dlResult.message
                )
            }
        }
    }

    fun selectQualityProfile(preset: QualityProfilePreset) {
        val limits = _uiState.value.parameterLimits
        val safeW = if (limits != null) preset.width.coerceIn(limits.minWidth, limits.maxWidth) else preset.width
        val safeH = if (limits != null) preset.height.coerceIn(limits.minHeight, limits.maxHeight) else preset.height
        val safeSteps = if (limits != null) preset.steps.coerceIn(limits.minSteps, limits.maxSteps) else preset.steps
        val safeCfg = if (limits != null) preset.cfg.coerceIn(limits.minCfg, limits.maxCfg) else preset.cfg
        val safeSched = if (limits != null && preset.scheduler !in limits.supportedSchedulers) {
            limits.supportedSchedulers.firstOrNull() ?: "dpm"
        } else {
            preset.scheduler
        }

        _uiState.update {
            it.copy(
                selectedProfileId = preset.id,
                width = safeW,
                height = safeH,
                steps = safeSteps,
                cfg = safeCfg,
                scheduler = safeSched,
                feedbackMessage = "${preset.id.displayName}: ${preset.honestyNotice}"
            )
        }
    }

    fun updatePromptPositive(value: String) {
        _uiState.update { it.copy(promptPositive = value) }
    }

    fun updatePromptNegative(value: String) {
        _uiState.update { it.copy(promptNegative = value) }
    }

    fun selectResolution(edgePx: Int) {
        val limits = _uiState.value.parameterLimits
        val minW = limits?.minWidth ?: 128
        val maxW = limits?.maxWidth ?: 512
        val safe = edgePx.coerceIn(minW, maxW)
        val aligned = (safe / 8) * 8
        _uiState.update { it.copy(width = aligned, height = aligned) }
    }

    fun updateSteps(steps: Int) {
        val limits = _uiState.value.parameterLimits
        val minS = limits?.minSteps ?: 4
        val maxS = limits?.maxSteps ?: 25
        _uiState.update { it.copy(steps = steps.coerceIn(minS, maxS)) }
    }

    fun updateCfg(cfg: Float) {
        val limits = _uiState.value.parameterLimits
        val minC = limits?.minCfg ?: 1.0f
        val maxC = limits?.maxCfg ?: 15.0f
        val snapped = ((cfg.coerceIn(minC, maxC)) * 2f).toInt() / 2f
        _uiState.update { it.copy(cfg = snapped) }
    }

    fun updateSeedInput(raw: String) {
        val parsed = raw.trim().toLongOrNull()?.coerceAtLeast(1L)
        _uiState.update {
            it.copy(
                seedInputText = raw,
                seed = parsed ?: it.seed
            )
        }
    }

    fun randomizeSeed() {
        val next = Random.nextLong(1L, 999_999L)
        _uiState.update { it.copy(seed = next, seedInputText = next.toString()) }
    }

    fun updateDenoiseStrength(strength: Float) {
        val limits = _uiState.value.parameterLimits
        val minD = limits?.minDenoise ?: 0.10f
        val maxD = limits?.maxDenoise ?: 0.95f
        _uiState.update { it.copy(denoiseStrength = strength.coerceIn(minD, maxD)) }
    }

    fun selectScheduler(scheduler: String) {
        val limits = _uiState.value.parameterLimits
        if (limits != null && scheduler !in limits.supportedSchedulers) {
            _uiState.update {
                it.copy(feedbackMessage = "Scheduler '$scheduler' não suportado pelo backend ativo.")
            }
            return
        }
        _uiState.update { it.copy(scheduler = scheduler) }
    }

    fun selectCompareMode(mode: GenerationCompareMode) {
        _uiState.update { it.copy(compareMode = mode) }
    }

    fun toggleTargetRegion(regionId: String) {
        val region = _uiState.value.activeSelection?.masks?.firstOrNull { it.regionId == regionId } ?: return
        if (region.locked) {
            _uiState.update {
                it.copy(feedbackMessage = "Região '${region.label}' está bloqueada e será preservada no inpaint.")
            }
            return
        }
        _uiState.update { current ->
            val updated = current.selectedRegionIds.toMutableSet()
            if (!updated.add(regionId)) {
                updated.remove(regionId)
            }
            current.copy(selectedRegionIds = updated, feedbackMessage = null)
        }
    }

    fun selectMode(mode: GenerationMode) {
        val current = _uiState.value
        val warning = when (mode) {
            GenerationMode.TXT2IMG -> null
            GenerationMode.IMG2IMG -> when {
                current.activeProject?.originalImagePath.isNullOrBlank() ->
                    "Importe uma foto no Editor de Imagem para usar img2img."
                current.capabilities?.supportsImg2Img == false ->
                    "img2img selecionado; requer vae_encoder.mnn instalado no modelo."
                else -> null
            }
            GenerationMode.INPAINT -> when {
                current.activeProject?.originalImagePath.isNullOrBlank() ->
                    "Importe uma foto e gere a seleção para usar inpaint."
                current.capabilities?.supportsImg2Img == false ->
                    "inpaint selecionado; requer vae_encoder.mnn instalado no modelo."
                else -> null
            }
        }
        _uiState.update {
            it.copy(
                selectedMode = mode,
                feedbackMessage = warning
            )
        }
    }

    fun loadSelectedBackend() {
        val modelId = _uiState.value.selectedModelId
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    taskState = TaskVisualState.CARREGANDO_MODELO,
                    statusDetail = "Liberando motores anteriores e iniciando $modelId...",
                    feedbackMessage = null
                )
            }
            try {
                val loadRes = coordinator.withGenerationLock(
                    onUnload = { generationEngine.unloadModel() }
                ) {
                    generationEngine.loadModel(modelId)
                }
                if (!loadRes.success) {
                    AppDiagnosticsCenter.reportError(
                        title = "Falha ao carregar modelo MNN '$modelId'",
                        whereHappened = "GenerationViewModel.loadSelectedBackend -> ImageGenerationEngine.loadModel",
                        moment = "Inicialização manual do backend MNN",
                        whatCaused = loadRes.message,
                        triggeringCall = "GenerationViewModel.loadSelectedBackend(modelId=$modelId)",
                        recentLogs = BackendRuntimeBus.status.value.recentLogs
                    )
                }
                _uiState.update {
                    it.copy(
                        taskState = if (loadRes.success) TaskVisualState.CONCLUIDO else TaskVisualState.ERRO,
                        statusDetail = loadRes.message,
                        feedbackMessage = loadRes.message
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.message ?: "Falha ao carregar modelo."
                AppDiagnosticsCenter.reportError(
                    title = "Exceção ao carregar backend MNN",
                    whereHappened = "GenerationViewModel.loadSelectedBackend",
                    moment = "Carregamento do modelo '$modelId'",
                    whatCaused = msg,
                    triggeringCall = "GenerationViewModel.loadSelectedBackend(modelId=$modelId)",
                    throwable = e,
                    recentLogs = BackendRuntimeBus.status.value.recentLogs
                )
                _uiState.update {
                    it.copy(
                        taskState = TaskVisualState.ERRO,
                        statusDetail = "Erro ao carregar backend MNN",
                        feedbackMessage = msg
                    )
                }
            }
        }
    }

    fun unloadBackend() {
        activeJob?.cancel()
        viewModelScope.launch {
            generateImageUseCase.releaseGenerator()
            refreshPhysicalRamSnapshot()
            _uiState.update {
                it.copy(
                    progressFraction = 0f,
                    taskState = TaskVisualState.AGUARDANDO,
                    statusDetail = "Backend MNN descarregado (RAM liberada)",
                    feedbackMessage = "Modelo descarregado com segurança."
                )
            }
        }
    }

    fun generate() {
        val snapshot = _uiState.value
        val ramBeforeMb = readPhysicalRamMb().second
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    taskState = TaskVisualState.PROCESSANDO,
                    progressFraction = 0f,
                    preservedComparison = null,
                    activeRestrictionProfileName = motorCentral?.getSnapshot()?.activeProfileId?.displayName
                        ?: it.activeRestrictionProfileName,
                    statusDetail = "Validando limites do backend e preparação ${snapshot.selectedMode.wireValue}...",
                    feedbackMessage = null
                )
            }

            val mappedResult = withContext(Dispatchers.Default) {
                runCatching {
                    val activeAi = snapshot.availableAiProfiles.firstOrNull {
                        it.id == snapshot.selectedAiProfileId
                    }
                    val weightedSummaryList = PromptWeightEditor
                        .extractWeightedSegmentsNativeAware(snapshot.promptPositive)
                        .map { "${it.text}:${PromptWeightEditor.formatWeight(it.weight)}" }
                    val conditionedPositive = if (
                        activeAi != null &&
                        activeAi.styleTriggerTokens.isNotBlank() &&
                        snapshot.promptPositive.isNotBlank() &&
                        !snapshot.promptPositive.contains(activeAi.styleTriggerTokens.substringBefore(","), ignoreCase = true)
                    ) {
                        "${snapshot.promptPositive.trim()}, ${activeAi.styleTriggerTokens}"
                    } else {
                        snapshot.promptPositive
                    }
                    val maxEdge = snapshot.parameterLimits?.maxWidth ?: 512
                    requestMapper.map(
                        projectId = snapshot.activeProject?.id.orEmpty(),
                        modelId = snapshot.selectedModelId,
                        mode = snapshot.selectedMode,
                        promptPositive = conditionedPositive,
                        promptNegative = snapshot.promptNegative,
                        weightedSegments = weightedSummaryList,
                        inputImagePath = snapshot.activeProject?.originalImagePath,
                        selection = snapshot.activeSelection,
                        targetRegionIds = snapshot.selectedRegionIds,
                        width = snapshot.width,
                        height = snapshot.height,
                        steps = snapshot.steps,
                        cfg = snapshot.cfg,
                        seed = snapshot.seed,
                        scheduler = snapshot.scheduler,
                        denoiseStrength = snapshot.denoiseStrength,
                        maxCpuEdgePx = maxEdge
                    )
                }
            }

            val mapped = mappedResult.getOrElse { error ->
                val msg = error.message ?: "Parâmetros ou seleção inválidos."
                AppDiagnosticsCenter.reportError(
                    title = "Preparação da geração bloqueada",
                    whereHappened = "GenerationViewModel.generate -> GenerationRequestMapper.map",
                    moment = "Mapeamento pré-geração (${snapshot.selectedMode.wireValue})",
                    whatCaused = msg,
                    triggeringCall = "GenerationViewModel.generate(mode=${snapshot.selectedMode.wireValue}, modelId=${snapshot.selectedModelId})",
                    throwable = error
                )
                _uiState.update {
                    it.copy(
                        taskState = TaskVisualState.ERRO,
                        statusDetail = "Validação pré-geração bloqueou",
                        feedbackMessage = msg
                    )
                }
                return@launch
            }

            _uiState.update {
                it.copy(
                    baseImageBitmap = mapped.basePreviewBitmap ?: it.baseImageBitmap,
                    combinedMaskBitmap = mapped.maskPreviewBitmap,
                    combinedMaskAlpha = mapped.combinedMaskAlpha,
                    statusDetail = "Executando ${mapped.request.mode.wireValue} (${mapped.request.width}x${mapped.request.height})..."
                )
            }

            try {
                val result = generateImageUseCase.execute(mapped.request) { progress ->
                    _uiState.update {
                        it.copy(
                            progressFraction = progress.fraction,
                            statusDetail = "${progress.statusMessage} (${(progress.fraction * 100).toInt()}%)"
                        )
                    }
                }

                val ramAfterMb = readPhysicalRamMb().second
                refreshPhysicalRamSnapshot()

                if (result.success && !result.outputImagePath.isNullOrBlank()) {
                    val generatedBmp = loadBitmap(result.outputImagePath)
                    if (generatedBmp == null) {
                        AppDiagnosticsCenter.reportExecutionMismatch(
                            title = "Arquivo gerado não pôde ser decodificado como imagem",
                            whereHappened = "GenerationViewModel.generate -> BitmapFactory.decodeFile",
                            moment = "Leitura da saída gerada em '${result.outputImagePath}'",
                            expectedOutcome = "Bitmap válido decodificado para exibição na tela Geração",
                            actualOutcome = "BitmapFactory.decodeFile retornou nulo para '${result.outputImagePath}'",
                            triggeringCall = "GenerationViewModel.generate() -> loadBitmap(${result.outputImagePath})"
                        )
                        _uiState.update {
                            it.copy(
                                progressFraction = 0f,
                                taskState = TaskVisualState.ERRO,
                                statusDetail = "Saída gerada inválida ou corrompida",
                                feedbackMessage = "Arquivo salvo em ${result.outputImagePath}, porém não foi possível decodificá-lo."
                            )
                        }
                        return@launch
                    }
                    val baseBmp = mapped.basePreviewBitmap ?: _uiState.value.baseImageBitmap
                    val comparison = if (baseBmp != null) {
                        withContext(Dispatchers.Default) {
                            GenerationRequestMapper.compareBitmapsByMask(
                                original = baseBmp,
                                generated = generatedBmp,
                                maskAlpha = mapped.combinedMaskAlpha,
                                maskWidth = mapped.maskWidth.takeIf { it > 0 },
                                maskHeight = mapped.maskHeight.takeIf { it > 0 }
                            )
                        }
                    } else {
                        null
                    }
                    recordHistory(mapped.request, result.outputImagePath, result.usedSeed)

                    val benchKey = "${mapped.request.width}x${mapped.request.height}_${mapped.request.steps}_${mapped.request.scheduler}"
                    val benchmark = MeasuredProfileBenchmark(
                        profileKey = benchKey,
                        durationMillis = result.durationMillis,
                        availableRamMbBefore = ramBeforeMb,
                        availableRamMbAfter = ramAfterMb,
                        recordedAtMillis = System.currentTimeMillis()
                    )

                    val reportNotice = result.adminReportId?.let {
                        " Relatório de falha dos módulos salvo na Área de Relatórios do Admin ($it)."
                    }.orEmpty()
                    _uiState.update { current ->
                        current.copy(
                            resultBitmap = generatedBmp,
                            firstPassBitmap = generatedBmp,
                            firstPassOutputPath = result.outputImagePath,
                            firstPassRequest = mapped.request,
                            firstPassMaskAlpha = mapped.combinedMaskAlpha,
                            firstPassMaskWidth = mapped.maskWidth,
                            firstPassMaskHeight = mapped.maskHeight,
                            secondPassBitmap = null,
                            secondPassDecision = null,
                            secondPassExecutedLocalPass = false,
                            secondPassModelId = null,
                            secondPassDurationMillis = null,
                            secondPassObservations = emptyList(),
                            lastOutputPath = result.outputImagePath,
                            lastDurationMillis = result.durationMillis,
                            measuredBenchmarks = current.measuredBenchmarks + (benchKey to benchmark),
                            preservedComparison = comparison,
                            compareMode = if (comparison != null) {
                                GenerationCompareMode.SIDE_BY_SIDE
                            } else {
                                GenerationCompareMode.RESULT
                            },
                            progressFraction = 1f,
                            taskState = TaskVisualState.CONCLUIDO,
                            statusDetail = "Concluído (${mapped.request.mode.wireValue}) em ${result.durationMillis} ms",
                            feedbackMessage = "1ª IA concluiu ($benchKey: ${result.durationMillis} ms). Você pode passar o resultado com os mesmos prompts para a 2ª IA.$reportNotice"
                        )
                    }
                } else {
                    val errMsg = result.errorMessage ?: "Erro desconhecido na geração."
                    AppDiagnosticsCenter.reportError(
                        title = "Falha na geração (${mapped.request.mode.wireValue})",
                        whereHappened = "GenerationViewModel.generate -> GenerateImageUseCase.execute",
                        moment = "Execução da 1ª passagem de geração (${mapped.request.modelId})",
                        whatCaused = errMsg,
                        triggeringCall = "GenerationViewModel.generate(mode=${mapped.request.mode.wireValue}, modelId=${mapped.request.modelId})",
                        recentLogs = BackendRuntimeBus.status.value.recentLogs
                    )
                    _uiState.update {
                        it.copy(
                            progressFraction = 0f,
                            taskState = TaskVisualState.ERRO,
                            statusDetail = "Falha na geração",
                            feedbackMessage = errMsg
                        )
                    }
                }
            } catch (_: CancellationException) {
                generationEngine.cancelActiveGeneration()
                _uiState.update {
                    it.copy(
                        progressFraction = 0f,
                        taskState = TaskVisualState.AGUARDANDO,
                        statusDetail = "Geração cancelada pelo usuário",
                        feedbackMessage = "Inferência interrompida."
                    )
                }
            } catch (e: IllegalArgumentException) {
                val msg = e.message ?: "Seleção não aprovada ou parâmetros incompatíveis."
                AppDiagnosticsCenter.reportRuleBlock(
                    title = "Regra do pipeline bloqueou geração",
                    whereHappened = "GenerationViewModel.generate -> GenerateImageUseCase.execute",
                    moment = "Validação pré-execução",
                    blockingReason = msg,
                    triggeringCall = "GenerationViewModel.generate()",
                    throwable = e
                )
                _uiState.update {
                    it.copy(
                        progressFraction = 0f,
                        taskState = TaskVisualState.ERRO,
                        statusDetail = "Regra do pipeline bloqueou execução",
                        feedbackMessage = msg
                    )
                }
            }
        }
    }

    fun runSecondAiPass(forceSecondPass: Boolean = false) {
        val evaluator = ia2Evaluator ?: run {
            val msg = "Avaliador sequencial da 2ª IA não inicializado."
            AppDiagnosticsCenter.reportError(
                title = "2ª IA não conectada",
                whereHappened = "GenerationViewModel.runSecondAiPass",
                moment = "Tentativa de iniciar avaliação/refino pós-geração",
                whatCaused = msg,
                triggeringCall = "GenerationViewModel.runSecondAiPass(forceSecondPass=$forceSecondPass)"
            )
            _uiState.update { it.copy(feedbackMessage = msg) }
            return
        }
        val snapshot = _uiState.value
        val firstPath = snapshot.firstPassOutputPath
        val baseReq = snapshot.firstPassRequest
        if (firstPath.isNullOrBlank() || baseReq == null) {
            val msg = "Execute a 1ª IA antes de avaliar na 2ª IA."
            AppDiagnosticsCenter.reportRuleBlock(
                title = "Pré-requisito ausente para a 2ª IA",
                whereHappened = "GenerationViewModel.runSecondAiPass",
                moment = "Verificação da saída da 1ª IA",
                blockingReason = msg,
                triggeringCall = "GenerationViewModel.runSecondAiPass(forceSecondPass=$forceSecondPass)"
            )
            _uiState.update { it.copy(feedbackMessage = msg) }
            return
        }
        val installed = snapshot.capabilities?.installedModelIds.orEmpty()
        val secondModelId = installed.firstOrNull { it != baseReq.modelId } ?: baseReq.modelId

        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    taskState = TaskVisualState.PROCESSANDO,
                    progressFraction = 0.05f,
                    statusDetail = if (forceSecondPass) {
                        "Descarregando 1ª IA e executando 2ª IA ($secondModelId)..."
                    } else {
                        "2ª IA avaliando imagem original, 1ª saída, prompts e máscaras..."
                    },
                    feedbackMessage = null
                )
            }
            try {
                val report = evaluator.evaluateAndRefineIfNeeded(
                    originalImagePath = baseReq.inputImagePath ?: snapshot.activeProject?.originalImagePath,
                    firstPassImagePath = firstPath,
                    baseRequest = baseReq,
                    secondPassModelId = secondModelId,
                    maskAlpha = snapshot.firstPassMaskAlpha,
                    maskWidth = snapshot.firstPassMaskWidth.takeIf { it > 0 } ?: baseReq.width,
                    maskHeight = snapshot.firstPassMaskHeight.takeIf { it > 0 } ?: baseReq.height,
                    editContextNote = "${baseReq.mode.wireValue} • perfil ${snapshot.activeRestrictionProfileName}",
                    forceSecondPass = forceSecondPass
                ) { prog ->
                    _uiState.update {
                        it.copy(
                            progressFraction = prog.fraction,
                            statusDetail = "2ª IA ($secondModelId): ${prog.statusMessage}"
                        )
                    }
                }
                val secondBmp = if (report.executedLocalModelPass) {
                    loadBitmap(report.refinedImagePath)
                } else {
                    snapshot.firstPassBitmap ?: loadBitmap(report.refinedImagePath)
                }
                if (report.executedLocalModelPass && secondBmp == null) {
                    AppDiagnosticsCenter.reportExecutionMismatch(
                        title = "2ª IA concluiu sem gerar bitmap legível",
                        whereHappened = "GenerationViewModel.runSecondAiPass -> loadBitmap",
                        moment = "Carregamento do arquivo refinado '${report.refinedImagePath}'",
                        expectedOutcome = "Bitmap válido após 2ª passagem em '$secondModelId'",
                        actualOutcome = "Bitmap nulo ao ler '${report.refinedImagePath}'",
                        triggeringCall = "GenerationViewModel.runSecondAiPass(forceSecondPass=$forceSecondPass)"
                    )
                }
                if (report.executedLocalModelPass) {
                    recordHistory(
                        baseReq.copy(modelId = secondModelId, seed = baseReq.seed + 1L),
                        report.refinedImagePath,
                        baseReq.seed + 1L
                    )
                }
                refreshPhysicalRamSnapshot()
                _uiState.update {
                    it.copy(
                        resultBitmap = secondBmp ?: it.resultBitmap,
                        secondPassBitmap = secondBmp,
                        secondPassDecision = report.decision,
                        secondPassExecutedLocalPass = report.executedLocalModelPass,
                        secondPassModelId = report.usedModelId,
                        secondPassDurationMillis = report.durationMillis,
                        secondPassObservations = report.observations,
                        preservedComparison = report.comparison ?: it.preservedComparison,
                        lastOutputPath = report.refinedImagePath,
                        lastDurationMillis = if (report.executedLocalModelPass) report.durationMillis else it.lastDurationMillis,
                        compareMode = if (report.executedLocalModelPass && secondBmp != null) {
                            GenerationCompareMode.FIRST_VS_SECOND
                        } else {
                            it.compareMode
                        },
                        progressFraction = 1f,
                        taskState = TaskVisualState.CONCLUIDO,
                        statusDetail = if (report.executedLocalModelPass) {
                            "2ª IA refinou localmente (${report.durationMillis} ms)"
                        } else {
                            "2ª IA aprovou resultado da 1ª passagem sem alterações"
                        },
                        feedbackMessage = report.observations.joinToString(" ")
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.message ?: "Erro desconhecido na 2ª IA."
                AppDiagnosticsCenter.reportError(
                    title = "Falha na 2ª IA pós-geração",
                    whereHappened = "GenerationViewModel.runSecondAiPass -> Ia2PostGenerationEvaluator.evaluateAndRefineIfNeeded",
                    moment = "Avaliação/refinamento pós-geração no modelo '$secondModelId'",
                    whatCaused = msg,
                    triggeringCall = "GenerationViewModel.runSecondAiPass(forceSecondPass=$forceSecondPass, model=$secondModelId)",
                    throwable = e,
                    recentLogs = BackendRuntimeBus.status.value.recentLogs
                )
                _uiState.update {
                    it.copy(
                        progressFraction = 0f,
                        taskState = TaskVisualState.ERRO,
                        statusDetail = "Falha na avaliação/execução da 2ª IA",
                        feedbackMessage = msg
                    )
                }
            }
        }
    }

    fun cancelGeneration() {
        generationEngine.cancelActiveGeneration()
        activeJob?.cancel()
        activeJob = null
    }

    private fun refreshPhysicalRamSnapshot() {
        val (totalMb, availMb) = readPhysicalRamMb()
        _uiState.update {
            it.copy(
                physicalTotalRamMb = totalMb,
                physicalAvailRamMb = availMb
            )
        }
    }

    private fun readPhysicalRamMb(): Pair<Long?, Long?> {
        return runCatching {
            val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            if (am == null) {
                null to null
            } else {
                val info = ActivityManager.MemoryInfo()
                am.getMemoryInfo(info)
                val totalMb = info.totalMem / (1024L * 1024L)
                val availMb = info.availMem / (1024L * 1024L)
                totalMb to availMb
            }
        }.getOrDefault(null to null)
    }

    private suspend fun recordHistory(
        request: GenerationRequest,
        outputPath: String,
        usedSeed: Long
    ) {
        projectRepository.recordHistoryIfAllowed(
            GenerationHistoryRecord(
                id = UUID.randomUUID().toString(),
                projectId = request.projectId.ifBlank { null },
                promptPositive = request.promptPositive.trim(),
                promptNegative = request.promptNegative.trim(),
                weightsSummary = PromptWeightEditor.formatWeightsSummary(request.promptPositive),
                modelId = request.modelId,
                parametersJson = String.format(
                    Locale.US,
                    "{\"width\":%d,\"height\":%d,\"steps\":%d,\"cfg\":%.2f,\"denoise\":%.2f,\"scheduler\":\"%s\"}",
                    request.width,
                    request.height,
                    request.steps,
                    request.cfg,
                    request.denoiseStrength,
                    request.scheduler
                ),
                seed = usedSeed,
                mode = request.mode.wireValue,
                outputImageUri = outputPath,
                createdAtMillis = System.currentTimeMillis()
            )
        )
    }

    private suspend fun loadBitmap(path: String): Bitmap? = withContext(Dispatchers.IO) {
        val f = File(path)
        if (!f.exists() || !f.isFile) return@withContext null
        BitmapFactory.decodeFile(f.absolutePath)
    }

    private suspend fun loadSampledBitmap(path: String, maxEdge: Int): Bitmap? = withContext(Dispatchers.IO) {
        val f = File(path)
        if (!f.exists() || !f.isFile) return@withContext null
        runCatching {
            GenerationRequestMapper.decodeOrientedBitmap(f, maxEdge)
        }.getOrElse {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.absolutePath, opts)
            var sample = 1
            while (opts.outWidth / sample > maxEdge * 2 || opts.outHeight / sample > maxEdge * 2) {
                sample *= 2
            }
            BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    }

    override fun onCleared() {
        super.onCleared()
        activeJob?.cancel()
    }

    class Factory(
        private val appContext: Context,
        private val generationEngine: ImageGenerationEngine,
        private val generateImageUseCase: GenerateImageUseCase,
        private val coordinator: AiPipelineCoordinator,
        private val requestMapper: GenerationRequestMapper,
        private val projectRepository: ProjectRepository,
        private val motorCentral: MotorCentralGeracaoEdicao? = null,
        private val mnnModelDownloader: MnnModelDownloader? = null,
        private val ia2Evaluator: Ia2PostGenerationEvaluator? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(GenerationViewModel::class.java)) {
                return GenerationViewModel(
                    appContext = appContext,
                    generationEngine = generationEngine,
                    generateImageUseCase = generateImageUseCase,
                    coordinator = coordinator,
                    requestMapper = requestMapper,
                    projectRepository = projectRepository,
                    motorCentral = motorCentral,
                    mnnModelDownloader = mnnModelDownloader,
                    ia2Evaluator = ia2Evaluator
                ) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
