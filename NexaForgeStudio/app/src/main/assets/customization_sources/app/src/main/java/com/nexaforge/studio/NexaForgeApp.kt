package com.nexaforge.studio

import android.app.Application
import com.nexaforge.studio.core.diagnostics.AppDiagnosticsCenter
import com.nexaforge.studio.core.storage.PrivateImageStorage
import com.nexaforge.studio.customization.PatchRepository
import com.nexaforge.studio.customization.RestrictionsAccessGuard
import com.nexaforge.studio.data.db.NexaDatabase
import com.nexaforge.studio.data.preferences.AppPreferencesStore
import com.nexaforge.studio.data.repository.ProjectRepository
import com.nexaforge.studio.domain.usecase.GenerateImageUseCase
import com.nexaforge.studio.domain.usecase.RefineSelectionUseCase
import com.nexaforge.studio.domain.usecase.RunSelectionUseCase
import com.nexaforge.studio.engine.core.MotorCentralGeracaoEdicao
import com.nexaforge.studio.engine.generation.GenerationRequestMapper
import com.nexaforge.studio.engine.generation.ImageGenerationEngine
import com.nexaforge.studio.engine.generation.InpaintBlendUtils
import com.nexaforge.studio.engine.generation.MnnGenerationAdapter
import com.nexaforge.studio.engine.generation.MnnModelDownloader
import com.nexaforge.studio.engine.generation.MnnModelStore
import com.nexaforge.studio.engine.orchestration.AiPipelineCoordinator
import com.nexaforge.studio.engine.orchestration.EngineResourceManager
import com.nexaforge.studio.engine.orchestration.Ia2PostGenerationEvaluator
import com.nexaforge.studio.engine.restrictions.GenerationRestrictionsEngine
import com.nexaforge.studio.engine.restrictions.MaskRestrictionsEngine
import com.nexaforge.studio.engine.segmentation.LocalEdgeMattingRefiner
import com.nexaforge.studio.engine.segmentation.MlKitSegmentationEngine
import com.nexaforge.studio.engine.segmentation.SegmentationRepository
import com.nexaforge.studio.feature.vehicles.VehicleShowcaseRepository
import com.nexaforge.studio.prompt.PromptWeightEditor

class NexaForgeApp : Application() {

    @Volatile
    var isNativeLoaded: Boolean = false
        private set

    @Volatile
    var nativeStatusMessage: String = "Não inicializado"
        private set

    val database: NexaDatabase by lazy { NexaDatabase.getInstance(this) }
    val preferencesStore: AppPreferencesStore by lazy { AppPreferencesStore(this) }
    val privateImageStorage: PrivateImageStorage by lazy { PrivateImageStorage(this) }
    val patchRepository: PatchRepository by lazy { PatchRepository(this) }
    val restrictionsAccessGuard: RestrictionsAccessGuard by lazy {
        RestrictionsAccessGuard(
            historyFile = java.io.File(patchRepository.getWorkspaceRoot(), "restrictions_access_log.json")
        )
    }
    val vehicleShowcaseRepository: VehicleShowcaseRepository by lazy { VehicleShowcaseRepository(this) }
    val generationRestrictionsEngine: GenerationRestrictionsEngine by lazy {
        GenerationRestrictionsEngine()
    }
    val maskRestrictionsEngine: MaskRestrictionsEngine by lazy {
        MaskRestrictionsEngine()
    }
    val engineResourceManager: EngineResourceManager by lazy { EngineResourceManager() }
    val aiPipelineCoordinator: AiPipelineCoordinator by lazy {
        AiPipelineCoordinator(
            resourceManager = engineResourceManager,
            maskRestrictionsEngine = maskRestrictionsEngine
        )
    }

    val projectRepository: ProjectRepository by lazy {
        ProjectRepository(
            projectDao = database.projectDao(),
            preferencesStore = preferencesStore,
            privateImageStorage = privateImageStorage
        )
    }

    val segmentationEngine: MlKitSegmentationEngine by lazy {
        MlKitSegmentationEngine(
            context = this,
            privateImageStorage = privateImageStorage
        )
    }

    val maskRefinementEngine: LocalEdgeMattingRefiner by lazy {
        LocalEdgeMattingRefiner(
            context = this,
            privateImageStorage = privateImageStorage
        )
    }

    val segmentationRepository: SegmentationRepository by lazy {
        SegmentationRepository(
            segmentationEngine = segmentationEngine,
            projectRepository = projectRepository,
            maskRefinementEngine = maskRefinementEngine,
            privateImageStorage = privateImageStorage,
            maskRestrictionsEngine = maskRestrictionsEngine,
            profileStateProvider = { motorCentral.getSnapshot().activeProfileState },
            workspacePolicyProvider = { motorCentral.getWorkspaceRulesPolicy() }
        )
    }

    val runSelectionUseCase: RunSelectionUseCase by lazy {
        RunSelectionUseCase(
            resourceManager = engineResourceManager,
            segmentationRepository = segmentationRepository
        )
    }

    val refineSelectionUseCase: RefineSelectionUseCase by lazy {
        RefineSelectionUseCase(
            resourceManager = engineResourceManager,
            segmentationRepository = segmentationRepository
        )
    }

    val mnnModelStore: MnnModelStore by lazy {
        MnnModelStore(context = this)
    }

    val mnnModelDownloader: MnnModelDownloader by lazy {
        MnnModelDownloader(
            context = this,
            modelStore = mnnModelStore
        )
    }

    val generationRequestMapper: GenerationRequestMapper by lazy {
        GenerationRequestMapper(maskRestrictionsEngine = maskRestrictionsEngine)
    }

    val imageGenerationEngine: ImageGenerationEngine by lazy {
        MnnGenerationAdapter(
            context = this,
            modelStore = mnnModelStore,
            privateImageStorage = privateImageStorage,
            maskRestrictionsEngine = maskRestrictionsEngine
        )
    }

    val motorCentral: MotorCentralGeracaoEdicao by lazy {
        MotorCentralGeracaoEdicao(
            context = this,
            coordinator = aiPipelineCoordinator,
            generator = imageGenerationEngine,
            modelStore = mnnModelStore,
            requestMapper = generationRequestMapper,
            segmentationRepository = segmentationRepository,
            privateImageStorage = privateImageStorage,
            generationRestrictionsEngine = generationRestrictionsEngine,
            maskRestrictionsEngine = maskRestrictionsEngine
        )
    }

    val generateImageUseCase: GenerateImageUseCase by lazy {
        GenerateImageUseCase(
            coordinator = aiPipelineCoordinator,
            generator = imageGenerationEngine,
            motorCentral = motorCentral
        )
    }

    val ia2PostGenerationEvaluator: Ia2PostGenerationEvaluator by lazy {
        Ia2PostGenerationEvaluator(
            generateImageUseCase = generateImageUseCase,
            requestMapper = generationRequestMapper
        )
    }

    external fun nativeAbiInfo(): String
    external fun nativeParseWeightedPrompt(prompt: String): String
    external fun nativeComputeChamferDistance(maskPixels: IntArray, width: Int, height: Int): IntArray?
    external fun nativeSdCoreAbiInfo(): String

    override fun onCreate() {
        super.onCreate()
        AppDiagnosticsCenter.init(this)
        AppDiagnosticsCenter.installUncaughtExceptionHandler()
        motorCentral.getWorkspaceRulesPolicy()
        loadNativeBridge()
    }

    private fun loadNativeBridge() {
        // Quando compilado via fallback c++_shared no Termux, garante o carregamento prévio da STL
        // sem falhar em builds c++_static (CI/NDK).
        runCatching { System.loadLibrary("c++_shared") }

        var jniLoaded = false
        var abi = "desconhecida"
        try {
            System.loadLibrary("nexaforge_native")
            abi = nativeAbiInfo()
            PromptWeightEditor.nativePromptParser = { prompt -> nativeParseWeightedPrompt(prompt) }
            InpaintBlendUtils.nativeChamferDistanceProvider = { pixels, width, height ->
                nativeComputeChamferDistance(pixels, width, height)
            }
            jniLoaded = true
        } catch (error: UnsatisfiedLinkError) {
            PromptWeightEditor.nativePromptParser = null
            InpaintBlendUtils.nativeChamferDistanceProvider = null
            isNativeLoaded = false
            nativeStatusMessage = "Biblioteca nativa ausente: ${error.message ?: "UnsatisfiedLinkError"}"
            AppDiagnosticsCenter.reportError(
                title = "Falha ao carregar biblioteca C++/JNI nativa",
                whereHappened = "NexaForgeApp.loadNativeBridge (app/src/main/cpp/nexaforge_jni.cpp)",
                moment = "Inicialização do aplicativo (Application.onCreate)",
                whatCaused = "UnsatisfiedLinkError: ${error.message ?: "libnexaforge_native.so ausente para a ABI atual"}",
                triggeringCall = "NexaForgeApp.onCreate() -> loadNativeBridge() -> System.loadLibrary(\"nexaforge_native\")",
                throwable = error
            )
            return
        }

        try {
            System.loadLibrary("stable_diffusion_core")
            val sdCoreAbi = nativeSdCoreAbiInfo()
            isNativeLoaded = jniLoaded
            nativeStatusMessage = "Bibliotecas nativas carregadas ($abi • $sdCoreAbi)"
        } catch (error: UnsatisfiedLinkError) {
            isNativeLoaded = false
            nativeStatusMessage = "Motor nativo libstable_diffusion_core.so ausente: ${error.message ?: "UnsatisfiedLinkError"}"
            AppDiagnosticsCenter.reportError(
                title = "Falha ao carregar biblioteca nativa Stable Diffusion",
                whereHappened = "NexaForgeApp.loadNativeBridge (app/src/main/cpp/stable_diffusion_core.cpp)",
                moment = "Inicialização do aplicativo (Application.onCreate)",
                whatCaused = "UnsatisfiedLinkError: ${error.message ?: "libstable_diffusion_core.so ausente para a ABI atual"}",
                triggeringCall = "NexaForgeApp.onCreate() -> loadNativeBridge() -> System.loadLibrary(\"stable_diffusion_core\")",
                throwable = error
            )
        }
    }
}
