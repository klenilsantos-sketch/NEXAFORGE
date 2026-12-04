package com.nexaforge.studio

import android.app.Application
import com.nexaforge.studio.core.storage.PrivateImageStorage
import com.nexaforge.studio.customization.PatchRepository
import com.nexaforge.studio.data.db.NexaDatabase
import com.nexaforge.studio.data.preferences.AppPreferencesStore
import com.nexaforge.studio.data.repository.ProjectRepository
import com.nexaforge.studio.domain.usecase.GenerateImageUseCase
import com.nexaforge.studio.domain.usecase.RefineSelectionUseCase
import com.nexaforge.studio.domain.usecase.RunSelectionUseCase
import com.nexaforge.studio.engine.generation.GenerationRequestMapper
import com.nexaforge.studio.engine.generation.ImageGenerationEngine
import com.nexaforge.studio.engine.generation.MnnGenerationAdapter
import com.nexaforge.studio.engine.generation.MnnModelDownloader
import com.nexaforge.studio.engine.generation.MnnModelStore
import com.nexaforge.studio.engine.orchestration.AiPipelineCoordinator
import com.nexaforge.studio.engine.orchestration.EngineResourceManager
import com.nexaforge.studio.engine.orchestration.Ia2PostGenerationEvaluator
import com.nexaforge.studio.engine.segmentation.LocalEdgeMattingRefiner
import com.nexaforge.studio.engine.segmentation.MlKitSegmentationEngine
import com.nexaforge.studio.engine.segmentation.SegmentationRepository
import com.nexaforge.studio.feature.vehicles.VehicleShowcaseRepository
import com.nexaforge.studio.restrictions.RestrictionsManager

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
    val restrictionsManager: RestrictionsManager by lazy { RestrictionsManager(this) }
    val vehicleShowcaseRepository: VehicleShowcaseRepository by lazy { VehicleShowcaseRepository(this) }
    val engineResourceManager: EngineResourceManager by lazy { EngineResourceManager() }
    val aiPipelineCoordinator: AiPipelineCoordinator by lazy {
        AiPipelineCoordinator(engineResourceManager)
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
            privateImageStorage = privateImageStorage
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
        GenerationRequestMapper()
    }

    val imageGenerationEngine: ImageGenerationEngine by lazy {
        MnnGenerationAdapter(
            context = this,
            modelStore = mnnModelStore,
            privateImageStorage = privateImageStorage
        )
    }

    val generateImageUseCase: GenerateImageUseCase by lazy {
        GenerateImageUseCase(
            coordinator = aiPipelineCoordinator,
            generator = imageGenerationEngine,
            restrictionsManager = restrictionsManager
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

    override fun onCreate() {
        super.onCreate()
        loadNativeBridge()
    }

    private fun loadNativeBridge() {
        try {
            System.loadLibrary("nexaforge_native")
            val abi = nativeAbiInfo()
            isNativeLoaded = true
            nativeStatusMessage = "Biblioteca nativa carregada ($abi)"
        } catch (error: UnsatisfiedLinkError) {
            isNativeLoaded = false
            nativeStatusMessage = "Biblioteca nativa ausente: ${error.message ?: "UnsatisfiedLinkError"}"
        }
    }
}
