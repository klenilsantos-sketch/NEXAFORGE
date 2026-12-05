package com.nexaforge.studio.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.nexaforge.studio.core.data.StudioDataViewModel
import com.nexaforge.studio.feature.customization.CustomizationScreen
import com.nexaforge.studio.feature.customization.CustomizationViewModel
import com.nexaforge.studio.feature.editor.ImageEditorScreen
import com.nexaforge.studio.feature.editor.ImageEditorViewModel
import com.nexaforge.studio.feature.generation.GenerationScreen
import com.nexaforge.studio.feature.generation.GenerationViewModel
import com.nexaforge.studio.feature.history.HistoryScreen
import com.nexaforge.studio.feature.home.HomeScreen
import com.nexaforge.studio.feature.prompt.PromptStudioScreen
import com.nexaforge.studio.feature.prompt.PromptStudioViewModel
import com.nexaforge.studio.feature.refinement.RefinementScreen
import com.nexaforge.studio.feature.refinement.RefinementViewModel
import com.nexaforge.studio.feature.selection.SelectionScreen
import com.nexaforge.studio.feature.selection.SelectionViewModel
import com.nexaforge.studio.feature.settings.SettingsBackupsScreen
import com.nexaforge.studio.feature.settings.SettingsScreen
import com.nexaforge.studio.feature.vehicles.VehicleCatalogScreen
import com.nexaforge.studio.feature.vehicles.VehicleContactScreen
import com.nexaforge.studio.feature.vehicles.VehicleDetailsScreen
import com.nexaforge.studio.feature.vehicles.VehicleHomeScreen
import com.nexaforge.studio.feature.vehicles.VehicleSettingsScreen
import com.nexaforge.studio.feature.vehicles.VehicleShowcaseViewModel
import com.nexaforge.studio.ui.components.GlobalDiagnosticsHost
import com.nexaforge.studio.ui.components.NexaBottomBar
import com.nexaforge.studio.ui.components.StoreBottomBar

@Composable
fun AppNavHost(
    nativeStatusMessage: String,
    dataViewModel: StudioDataViewModel,
    editorViewModel: ImageEditorViewModel,
    selectionViewModel: SelectionViewModel,
    refinementViewModel: RefinementViewModel,
    generationViewModel: GenerationViewModel,
    promptStudioViewModel: PromptStudioViewModel,
    customizationViewModel: CustomizationViewModel,
    vehicleShowcaseViewModel: VehicleShowcaseViewModel,
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController()
) {
    val context = LocalContext.current
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    val activeProject by dataViewModel.activeProject.collectAsStateWithLifecycle()
    val projects by dataViewModel.projects.collectAsStateWithLifecycle()
    val history by dataViewModel.history.collectAsStateWithLifecycle()
    val preferences by dataViewModel.preferences.collectAsStateWithLifecycle()
    val editorUiState by editorViewModel.uiState.collectAsStateWithLifecycle()
    val selectionUiState by selectionViewModel.uiState.collectAsStateWithLifecycle()
    val refinementUiState by refinementViewModel.uiState.collectAsStateWithLifecycle()
    val generationUiState by generationViewModel.uiState.collectAsStateWithLifecycle()
    val promptStudioUiState by promptStudioViewModel.uiState.collectAsStateWithLifecycle()
    val customizationUiState by customizationViewModel.uiState.collectAsStateWithLifecycle()
    val vehicleUiState by vehicleShowcaseViewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(
        activeProject?.id,
        activeProject?.originalImagePath,
        activeProject?.maskBundleJson,
        activeProject?.isSelectionApproved
    ) {
        editorViewModel.syncWithActiveProject(activeProject)
        selectionViewModel.syncWithProject(activeProject)
        refinementViewModel.syncWithProject(activeProject)
        generationViewModel.syncWithProject(activeProject)
    }

    val navigateStorePrimary: (String) -> Unit = { targetRoute ->
        navController.navigate(targetRoute) {
            popUpTo(Routes.VEHICLE_HOME) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val navigateInternalPrimary: (String) -> Unit = { targetRoute ->
        navController.navigate(targetRoute) {
            popUpTo(Routes.HOME) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val returnToCommercialStore: () -> Unit = {
        vehicleShowcaseViewModel.lockAndReturnToStore()
        navController.navigate(Routes.VEHICLE_HOME) {
            popUpTo(0) { inclusive = true }
            launchSingleTop = true
        }
    }

    val storeBottomBar: @Composable () -> Unit = {
        StoreBottomBar(
            currentRoute = currentRoute,
            onNavigate = navigateStorePrimary
        )
    }

    val internalBottomBar: @Composable () -> Unit = {
        NexaBottomBar(
            currentRoute = currentRoute,
            onNavigate = navigateInternalPrimary
        )
    }

    NavHost(
        navController = navController,
        startDestination = Routes.VEHICLE_HOME,
        modifier = modifier
    ) {
        // =========================================================================
        // 1) INTERFACE COMERCIAL INICIAL — LOJA DE VEÍCULOS
        // =========================================================================
        composable(Routes.VEHICLE_HOME) {
            VehicleHomeScreen(
                uiState = vehicleUiState,
                onOpenCatalogWithCategory = { category ->
                    vehicleShowcaseViewModel.selectCategory(category)
                    navigateStorePrimary(Routes.VEHICLE_CATALOG)
                },
                onOpenDetails = { vehicleId ->
                    vehicleShowcaseViewModel.selectVehicle(vehicleId)
                    navController.navigate(Routes.VEHICLE_DETAILS)
                },
                onToggleFavorite = vehicleShowcaseViewModel::toggleFavorite,
                onOpenContact = { navigateStorePrimary(Routes.VEHICLE_CONTACT) },
                onOpenStoreSettings = { navigateStorePrimary(Routes.VEHICLE_SETTINGS) },
                bottomBar = storeBottomBar
            )
        }

        composable(Routes.VEHICLE_CATALOG) {
            VehicleCatalogScreen(
                uiState = vehicleUiState,
                onSearchQueryChange = vehicleShowcaseViewModel::updateSearchQuery,
                onSelectCategory = vehicleShowcaseViewModel::selectCategory,
                onToggleFavoritesOnly = vehicleShowcaseViewModel::toggleFavoritesFilter,
                onToggleFavorite = vehicleShowcaseViewModel::toggleFavorite,
                onOpenDetails = { vehicleId ->
                    vehicleShowcaseViewModel.selectVehicle(vehicleId)
                    navController.navigate(Routes.VEHICLE_DETAILS)
                },
                onAddVehicle = vehicleShowcaseViewModel::addVehicleListing,
                onDeleteVehicle = vehicleShowcaseViewModel::deleteVehicle,
                onOpenContact = { navigateStorePrimary(Routes.VEHICLE_CONTACT) },
                bottomBar = storeBottomBar
            )
        }

        composable(Routes.VEHICLE_DETAILS) {
            VehicleDetailsScreen(
                uiState = vehicleUiState,
                onToggleFavorite = vehicleShowcaseViewModel::toggleFavorite,
                onAttachVehiclePhoto = { vehicleId, uri ->
                    vehicleShowcaseViewModel.attachVehiclePhoto(context, vehicleId, uri)
                },
                onContactAttendant = vehicleShowcaseViewModel::requestContactWithAttendant,
                onConsumeExternalContactUri = vehicleShowcaseViewModel::consumePendingExternalContactUri,
                onSubmitLeadRequest = vehicleShowcaseViewModel::submitLeadRequest,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(Routes.VEHICLE_CONTACT) {
            VehicleContactScreen(
                uiState = vehicleUiState,
                onContactAttendant = vehicleShowcaseViewModel::requestContactWithAttendant,
                onConsumeExternalContactUri = vehicleShowcaseViewModel::consumePendingExternalContactUri,
                onSubmitLeadRequest = vehicleShowcaseViewModel::submitLeadRequest,
                onConfigureStoreAndChannel = vehicleShowcaseViewModel::configureStoreAndChannel,
                onSignIn = vehicleShowcaseViewModel::signInOperator,
                onSignOut = vehicleShowcaseViewModel::signOutOperator,
                bottomBar = storeBottomBar
            )
        }

        composable(Routes.VEHICLE_SETTINGS) {
            VehicleSettingsScreen(
                uiState = vehicleUiState,
                onUpdateStoreUiPreferences = vehicleShowcaseViewModel::updateStoreUiPreferences,
                onOpenContactPortal = { navigateStorePrimary(Routes.VEHICLE_CONTACT) },
                onExecuteBackupAndOpenInternalStudio = {
                    vehicleShowcaseViewModel.executeStoreBackupAndUnlockInternalStudio {
                        navController.navigate(Routes.IMAGE_EDITOR) {
                            launchSingleTop = true
                        }
                    }
                },
                bottomBar = storeBottomBar
            )
        }

        // =========================================================================
        // 2) ÁREA INTERNA TÉCNICA — NEXAFORGE STUDIO
        //    (Acessível somente após Configurações da loja -> Fazer Backup)
        // =========================================================================
        composable(Routes.HOME) {
            InternalAreaGate(
                unlocked = vehicleUiState.internalStudioUnlocked,
                onUnauthorized = returnToCommercialStore
            ) {
                HomeScreen(
                    nativeStatusMessage = nativeStatusMessage,
                    activeProject = activeProject,
                    projects = projects,
                    lastStoreBackup = vehicleUiState.lastStoreBackup,
                    onCreateProject = { name ->
                        dataViewModel.createProject(name) {
                            navigateInternalPrimary(Routes.IMAGE_EDITOR)
                        }
                    },
                    onOpenProject = { projectId ->
                        dataViewModel.openProject(projectId) {
                            navigateInternalPrimary(Routes.IMAGE_EDITOR)
                        }
                    },
                    onCloseProject = { dataViewModel.closeActiveProject() },
                    onOpenImageEditor = { navigateInternalPrimary(Routes.IMAGE_EDITOR) },
                    onOpenSelection = { navController.navigate(Routes.SELECTION) },
                    onOpenRefinement = { navController.navigate(Routes.REFINEMENT) },
                    onOpenGeneration = { navigateInternalPrimary(Routes.GENERATION) },
                    onOpenPromptStudio = { navController.navigate(Routes.PROMPT_STUDIO) },
                    onOpenCustomization = {
                        customizationViewModel.selectCustomizationTab("Código")
                        navController.navigate(Routes.CUSTOMIZATION)
                    },
                    onOpenRestrictionsControl = {
                        customizationViewModel.openRestrictionsControlCenter()
                        navController.navigate(Routes.CUSTOMIZATION)
                    },
                    onOpenBackups = { navController.navigate(Routes.SETTINGS_BACKUPS) },
                    onOpenSettings = { navigateInternalPrimary(Routes.SETTINGS) },
                    onOpenHistory = { navController.navigate(Routes.HISTORY) },
                    onReturnToStore = returnToCommercialStore,
                    bottomBar = internalBottomBar
                )
            }
        }

        composable(Routes.IMAGE_EDITOR) {
            InternalAreaGate(
                unlocked = vehicleUiState.internalStudioUnlocked,
                onUnauthorized = returnToCommercialStore
            ) {
                ImageEditorScreen(
                    uiState = editorUiState,
                    onImportUri = editorViewModel::importPhoto,
                    onCancelTask = editorViewModel::cancelOngoingTask,
                    onUndo = editorViewModel::undo,
                    onRedo = editorViewModel::redo,
                    onRotate90 = editorViewModel::rotate90,
                    onCropPreset = editorViewModel::cropPreset,
                    onSaveCopy = editorViewModel::saveWorkingCopy,
                    onExportGallery = editorViewModel::exportToGallery,
                    onDiscardUnsaved = editorViewModel::discardUnsavedEdits,
                    onOpenSelection = { navController.navigate(Routes.SELECTION) },
                    onOpenGeneration = { navController.navigate(Routes.GENERATION) },
                    onNavigateBack = { navigateInternalPrimary(Routes.HOME) },
                    bottomBar = internalBottomBar
                )
            }
        }

        composable(Routes.SELECTION) {
            InternalAreaGate(
                unlocked = vehicleUiState.internalStudioUnlocked,
                onUnauthorized = returnToCommercialStore
            ) {
                SelectionScreen(
                    uiState = selectionUiState,
                    onRunSegmentation = selectionViewModel::runInitialSegmentation,
                    onCancelSegmentation = selectionViewModel::cancelSegmentation,
                    onSelectRegion = selectionViewModel::selectRegion,
                    onToggleLandmarks = selectionViewModel::toggleLandmarks,
                    onSelectTool = selectionViewModel::setManualTool,
                    onBrushRadiusChange = selectionViewModel::setBrushRadius,
                    onApplyBrushBatch = selectionViewModel::applyBrushStrokeBatch,
                    onApplyMorphology = selectionViewModel::applyMaskMorphologyOperation,
                    onToggleLockRegion = selectionViewModel::toggleSelectedRegionLock,
                    onUndoManualEdit = selectionViewModel::undoLastManualEdit,
                    onApproveAndGenerate = {
                        selectionViewModel.approveSelection {
                            navController.navigate(Routes.GENERATION)
                        }
                    },
                    onNavigateBack = { navController.popBackStack() },
                    onOpenRefinement = { navController.navigate(Routes.REFINEMENT) }
                )
            }
        }

        composable(Routes.REFINEMENT) {
            InternalAreaGate(
                unlocked = vehicleUiState.internalStudioUnlocked,
                onUnauthorized = returnToCommercialStore
            ) {
                RefinementScreen(
                    uiState = refinementUiState,
                    onRunRefinement = refinementViewModel::runRefinement,
                    onCancelRefinement = refinementViewModel::cancelRefinement,
                    onSelectRegion = refinementViewModel::selectRegion,
                    onEdgeFeatherRadiusChange = refinementViewModel::updateEdgeFeatherRadius,
                    onToggleCloseHoles = refinementViewModel::toggleCloseHoles,
                    onToggleSuppressLockedBleed = refinementViewModel::toggleSuppressLockedBleed,
                    onRejectAndNavigateBack = {
                        refinementViewModel.rejectAndRestore {
                            navController.popBackStack()
                        }
                    },
                    onAcceptAndContinue = {
                        refinementViewModel.acceptRefinedSelection {
                            navController.navigate(Routes.GENERATION)
                        }
                    }
                )
            }
        }

        composable(Routes.GENERATION) {
            InternalAreaGate(
                unlocked = vehicleUiState.internalStudioUnlocked,
                onUnauthorized = returnToCommercialStore
            ) {
                GenerationScreen(
                    uiState = generationUiState,
                    onPromptPositiveChange = generationViewModel::updatePromptPositive,
                    onPromptNegativeChange = generationViewModel::updatePromptNegative,
                    onSelectMode = generationViewModel::selectMode,
                    onSelectModel = generationViewModel::selectModel,
                    onSelectAiProfile = generationViewModel::selectAiProfile,
                    onDownloadModel = generationViewModel::downloadModel,
                    onSelectQualityProfile = generationViewModel::selectQualityProfile,
                    onSelectResolution = generationViewModel::selectResolution,
                    onUpdateSteps = generationViewModel::updateSteps,
                    onUpdateCfg = generationViewModel::updateCfg,
                    onUpdateSeedInput = generationViewModel::updateSeedInput,
                    onRandomizeSeed = generationViewModel::randomizeSeed,
                    onUpdateDenoiseStrength = generationViewModel::updateDenoiseStrength,
                    onSelectScheduler = generationViewModel::selectScheduler,
                    onToggleTargetRegion = generationViewModel::toggleTargetRegion,
                    onSelectCompareMode = generationViewModel::selectCompareMode,
                    onLoadBackend = generationViewModel::loadSelectedBackend,
                    onUnloadBackend = generationViewModel::unloadBackend,
                    onGenerate = generationViewModel::generate,
                    onRunSecondAiPass = { generationViewModel.runSecondAiPass(forceSecondPass = false) },
                    onForceSecondAiPass = { generationViewModel.runSecondAiPass(forceSecondPass = true) },
                    onCancelGeneration = generationViewModel::cancelGeneration,
                    onRefreshCapabilities = generationViewModel::refreshCapabilities,
                    onNavigateBack = { navController.popBackStack() },
                    onOpenPromptStudio = { navController.navigate(Routes.PROMPT_STUDIO) }
                )
            }
        }

        composable(Routes.PROMPT_STUDIO) {
            InternalAreaGate(
                unlocked = vehicleUiState.internalStudioUnlocked,
                onUnauthorized = returnToCommercialStore
            ) {
                PromptStudioScreen(
                    uiState = promptStudioUiState,
                    onPositiveChange = promptStudioViewModel::onPositiveFieldChange,
                    onNegativeChange = promptStudioViewModel::onNegativeFieldChange,
                    onSelectSegmentChip = promptStudioViewModel::selectSegmentChip,
                    onStepWeight = promptStudioViewModel::stepPendingWeight,
                    onWeightInputChange = promptStudioViewModel::onWeightInputTextChange,
                    onApplyWeight = promptStudioViewModel::applyWeightToSelectedSpan,
                    onCancelWeight = promptStudioViewModel::cancelWeightAdjustment,
                    onUndo = promptStudioViewModel::undo,
                    onRedo = promptStudioViewModel::redo,
                    onSavePrompt = { promptStudioViewModel.savePrompt() },
                    onSaveAndUseInGeneration = {
                        promptStudioViewModel.savePrompt {
                            navController.popBackStack()
                        }
                    },
                    onApplyPreset = promptStudioViewModel::applyPreset,
                    onRestoreHistoryEntry = promptStudioViewModel::restoreSavedEntry,
                    onNavigateBack = { navController.popBackStack() }
                )
            }
        }

        composable(Routes.HISTORY) {
            InternalAreaGate(
                unlocked = vehicleUiState.internalStudioUnlocked,
                onUnauthorized = returnToCommercialStore
            ) {
                HistoryScreen(
                    history = history,
                    onClearHistory = { dataViewModel.clearHistory() },
                    onNavigateBack = { navController.popBackStack() }
                )
            }
        }

        composable(Routes.SETTINGS) {
            InternalAreaGate(
                unlocked = vehicleUiState.internalStudioUnlocked,
                onUnauthorized = returnToCommercialStore
            ) {
                SettingsScreen(
                    preferences = preferences,
                    onSaveHistoryChange = dataViewModel::setSaveHistoryEnabled,
                    onExportMediaStoreChange = dataViewModel::setExportToMediaStoreByDefault,
                    onExcludePhotosCodeExportChange = dataViewModel::setExcludePersonalPhotosFromCodeExports,
                    onLowMemoryProfileChange = dataViewModel::setLowMemoryProfileEnabled,
                    onOpenBackups = { navController.navigate(Routes.SETTINGS_BACKUPS) },
                    onOpenCustomization = { navController.navigate(Routes.CUSTOMIZATION) },
                    onReturnToStore = returnToCommercialStore,
                    bottomBar = internalBottomBar
                )
            }
        }

        composable(Routes.SETTINGS_BACKUPS) {
            InternalAreaGate(
                unlocked = vehicleUiState.internalStudioUnlocked,
                onUnauthorized = returnToCommercialStore
            ) {
                SettingsBackupsScreen(
                    projects = projects,
                    preferences = preferences,
                    onNavigateBack = { navController.popBackStack() }
                )
            }
        }

        composable(Routes.CUSTOMIZATION) {
            InternalAreaGate(
                unlocked = vehicleUiState.internalStudioUnlocked,
                onUnauthorized = returnToCommercialStore
            ) {
                CustomizationScreen(
                    uiState = customizationUiState,
                    onSelectTab = customizationViewModel::selectCustomizationTab,
                    onSelectModule = customizationViewModel::selectModule,
                    onSearchQueryChange = customizationViewModel::updateSearchQuery,
                    onSelectFile = customizationViewModel::selectCatalogFile,
                    onSelectCentralRestrictionsFile = customizationViewModel::selectCentralRestrictionsFile,
                    onGenerationModuleContentChange = customizationViewModel::updateGenerationModuleContent,
                    onSaveGenerationModuleDraft = customizationViewModel::saveGenerationModuleDraft,
                    onValidateGenerationModuleDraft = customizationViewModel::validateGenerationModuleDraft,
                    onApplyGenerationModuleWithBackup = customizationViewModel::applyGenerationModuleWithBackup,
                    onMaskModuleContentChange = customizationViewModel::updateMaskModuleContent,
                    onSaveMaskModuleDraft = customizationViewModel::saveMaskModuleDraft,
                    onValidateMaskModuleDraft = customizationViewModel::validateMaskModuleDraft,
                    onApplyMaskModuleWithBackup = customizationViewModel::applyMaskModuleWithBackup,
                    onEditorContentChange = customizationViewModel::updateEditorContent,
                    onClearEditorContent = customizationViewModel::clearEditorContent,
                    onPasteEditorContent = customizationViewModel::pasteEditorContent,
                    onUndoEditorEdit = customizationViewModel::undoEditorEdit,
                    onRedoEditorEdit = customizationViewModel::redoEditorEdit,
                    onSearchReplaceEditor = customizationViewModel::searchAndReplaceInEditor,
                    onAuthorChange = customizationViewModel::updateAuthorInput,
                    onReasonChange = customizationViewModel::updateReasonInput,
                    onSaveDraft = customizationViewModel::saveDraftOnly,
                    onCreateManualBackup = customizationViewModel::createManualBackupForSelected,
                    onValidateDraft = customizationViewModel::validateCurrentDraft,
                    onToggleDiff = customizationViewModel::toggleDiffPreview,
                    onApplyWithBackup = customizationViewModel::applyCurrentWithBackup,
                    onCreateNewFile = customizationViewModel::createNewFileOrFunction,
                    onDeleteSelectedIfSafe = customizationViewModel::deleteSelectedIfSafe,
                    onRollbackBackup = customizationViewModel::rollbackBackup,
                    onRollbackBaseline = customizationViewModel::rollbackSelectedToBaseline,
                    onExportPatch = customizationViewModel::exportPatchForSelected,
                    onImportPatch = customizationViewModel::importPatchJson,
                    onSwitchRestrictionProfile = customizationViewModel::switchRestrictionProfile,
                    onUpdateRestrictionRule = customizationViewModel::updateRestrictionRule,
                    onAddCustomRestrictionRule = customizationViewModel::addCustomRestrictionRule,
                    onDeleteCustomRestrictionRule = customizationViewModel::deleteCustomRestrictionRule,
                    onResetRestrictionProfile = customizationViewModel::resetRestrictionProfile,
                    onRequestRestrictionsEditAccess = customizationViewModel::requestRestrictionsEditAccess,
                    onCancelRestrictionsConfirmation = customizationViewModel::cancelRestrictionsConfirmation,
                    onProceedRestrictionsToAuth = customizationViewModel::proceedRestrictionsToAuthentication,
                    onCancelRestrictionsAuth = customizationViewModel::cancelRestrictionsAuthentication,
                    onAuthenticateRestrictions = customizationViewModel::authenticateRestrictionsAccess,
                    onLockRestrictionsSession = customizationViewModel::lockRestrictionsEditSession,
                    onMarkAdminReportResolved = customizationViewModel::markAdminReportResolved,
                    onDeleteAdminReport = customizationViewModel::deleteAdminReport,
                    onClearResolvedAdminReports = customizationViewModel::clearResolvedAdminReports,
                    onRefreshAdminReports = customizationViewModel::refreshAdminReports,
                    onNavigateBack = { navController.popBackStack() }
                )
            }
        }
    }

    GlobalDiagnosticsHost()
}

@Composable
private fun InternalAreaGate(
    unlocked: Boolean,
    onUnauthorized: () -> Unit,
    content: @Composable () -> Unit
) {
    if (unlocked) {
        content()
    } else {
        LaunchedEffect(Unit) {
            onUnauthorized()
        }
    }
}
