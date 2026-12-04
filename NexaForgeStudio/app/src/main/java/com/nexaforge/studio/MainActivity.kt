package com.nexaforge.studio

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nexaforge.studio.core.data.StudioDataViewModel
import com.nexaforge.studio.feature.customization.CustomizationViewModel
import com.nexaforge.studio.feature.editor.ImageEditorViewModel
import com.nexaforge.studio.feature.generation.GenerationViewModel
import com.nexaforge.studio.feature.prompt.PromptStudioViewModel
import com.nexaforge.studio.feature.refinement.RefinementViewModel
import com.nexaforge.studio.feature.selection.SelectionViewModel
import com.nexaforge.studio.feature.vehicles.VehicleShowcaseViewModel
import com.nexaforge.studio.navigation.AppNavHost
import com.nexaforge.studio.ui.theme.NexaForgeTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as NexaForgeApp
        val nativeStatus = app.nativeStatusMessage

        setContent {
            val dataViewModel: StudioDataViewModel = viewModel(
                factory = StudioDataViewModel.Factory(
                    projectRepository = app.projectRepository,
                    preferencesStore = app.preferencesStore
                )
            )
            val editorViewModel: ImageEditorViewModel = viewModel(
                factory = ImageEditorViewModel.Factory(
                    projectRepository = app.projectRepository,
                    privateImageStorage = app.privateImageStorage
                )
            )
            val selectionViewModel: SelectionViewModel = viewModel(
                factory = SelectionViewModel.Factory(
                    runSelectionUseCase = app.runSelectionUseCase,
                    segmentationRepository = app.segmentationRepository,
                    projectRepository = app.projectRepository
                )
            )
            val refinementViewModel: RefinementViewModel = viewModel(
                factory = RefinementViewModel.Factory(
                    refineSelectionUseCase = app.refineSelectionUseCase,
                    segmentationRepository = app.segmentationRepository
                )
            )
            val generationViewModel: GenerationViewModel = viewModel(
                factory = GenerationViewModel.Factory(
                    appContext = applicationContext,
                    generationEngine = app.imageGenerationEngine,
                    generateImageUseCase = app.generateImageUseCase,
                    coordinator = app.aiPipelineCoordinator,
                    requestMapper = app.generationRequestMapper,
                    projectRepository = app.projectRepository,
                    motorCentral = app.motorCentral,
                    mnnModelDownloader = app.mnnModelDownloader,
                    ia2Evaluator = app.ia2PostGenerationEvaluator
                )
            )
            val promptStudioViewModel: PromptStudioViewModel = viewModel(
                factory = PromptStudioViewModel.Factory(
                    projectRepository = app.projectRepository
                )
            )
            val customizationViewModel: CustomizationViewModel = viewModel(
                factory = CustomizationViewModel.Factory(
                    patchRepository = app.patchRepository,
                    projectRepository = app.projectRepository,
                    motorCentral = app.motorCentral,
                    restrictionsAccessGuard = app.restrictionsAccessGuard
                )
            )
            val vehicleShowcaseViewModel: VehicleShowcaseViewModel = viewModel(
                factory = VehicleShowcaseViewModel.Factory(
                    repository = app.vehicleShowcaseRepository
                )
            )
            NexaForgeTheme {
                AppNavHost(
                    nativeStatusMessage = nativeStatus,
                    dataViewModel = dataViewModel,
                    editorViewModel = editorViewModel,
                    selectionViewModel = selectionViewModel,
                    refinementViewModel = refinementViewModel,
                    generationViewModel = generationViewModel,
                    promptStudioViewModel = promptStudioViewModel,
                    customizationViewModel = customizationViewModel,
                    vehicleShowcaseViewModel = vehicleShowcaseViewModel
                )
            }
        }
    }
}
