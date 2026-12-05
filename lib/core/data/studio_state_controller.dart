import 'dart:convert';
import 'dart:io';
import 'package:crypto/crypto.dart';
import 'package:flutter/material.dart';
import 'package:image/image.dart' as img;
import '../../core/diagnostics/app_diagnostics_center.dart';
import '../../core/storage/private_image_storage.dart';
import '../../customization/restrictions_access_guard.dart';
import '../../domain/model/generation_models.dart';
import '../../domain/model/project_models.dart';
import '../../domain/model/selection_models.dart';
import '../../engine/core/motor_central_geracao_edicao.dart';
import '../../engine/generation/mnn_generation_adapter.dart';
import '../../engine/restrictions/generation_restrictions_engine.dart';
import '../../engine/restrictions/mask_restrictions_engine.dart';
import '../../engine/segmentation/mask_refinement_engine.dart';
import '../../engine/segmentation/segmentation_engine.dart';
import '../../feature/vehicles/vehicle_models.dart';
import '../../navigation/routes.dart';
import '../../prompt/prompt_weight_editor.dart';

class StudioStateController extends ChangeNotifier {
  final PrivateImageStorage storage = PrivateImageStorage();
  late final MotorCentralGeracaoEdicao motorCentral;
  late final SegmentationEngine ia1Engine;
  late final MaskRefinementEngine ia2Refiner;
  late final MnnGenerationAdapter generationAdapter;
  final RestrictionsAccessGuard accessGuard = RestrictionsAccessGuard();

  // Tema & Navegação
  ThemeMode themeMode = ThemeMode.system;
  final List<String> routeStack = [Routes.vehicleHome];

  // Vitrine Comercial de Veículos
  List<VehicleListing> vehicles = [...VehicleListing.initialListings];
  String selectedVehicleId = VehicleListing.initialListings.first.id;
  VehicleCategory catalogFilter = VehicleCategory.all;
  String catalogSearch = '';
  StoreUiPreferences storePrefs = const StoreUiPreferences();
  StoreContactChannelType contactChannel = StoreContactChannelType.unconfigured;
  String contactDestination = '';
  final List<VehicleCommercialRequest> commercialRequests = [];
  final List<StoreBackupRecord> storeBackups = [];

  // Área Interna — Projeto, Editor, Prompts, IA 1, IA 2, Geração
  String activeProjectId = 'proj_nexa_01';
  String? importedImagePath;
  int importedWidth = 0;
  int importedHeight = 0;
  final List<String> _editorUndoPaths = [];
  final List<String> _editorRedoPaths = [];

  String positivePrompt =
      'portrait, natural lighting, crisp detail, realistic texture';
  String negativePrompt = 'blurry, low quality, artifacts, deformed';
  final PromptUndoRedoStack promptUndoStack = PromptUndoRedoStack();
  final List<SavedPromptEntry> savedPrompts = [];

  SelectionPackage? selectionPackage;
  MaskRefinementReport? refinementReport;

  String selectedAiId = SelectableAiProfile.registeredSixAis.first.id;
  GenerationMode generationMode = GenerationMode.txt2img;
  QualityProfileId qualityProfile = QualityProfileId.equilibradoCpu;
  int steps = 12;
  double cfg = 7.0;
  double denoiseStrength = 0.60;
  int seed = 42;
  String scheduler = 'dpm';

  bool isBusy = false;
  double busyProgress = 0.0;
  String busyMessage = '';
  GenerationResult? lastGenerationResult;
  GenerationResult? secondPassResult;
  final List<GenerationHistoryRecord> history = [];
  final List<StoreBackupRecord> studioBackups = [];
  bool saveHistoryEnabled = true;
  bool lowMemoryMode = true;

  StudioStateController() {
    motorCentral = MotorCentralGeracaoEdicao();
    ia1Engine = SegmentationEngine(storage);
    ia2Refiner = MaskRefinementEngine(storage);
    generationAdapter = MnnGenerationAdapter(storage);
    promptUndoStack.reset(PromptSnapshot(
      positive: positivePrompt,
      negative: negativePrompt,
    ));
  }

  String get currentRoute => routeStack.last;
  bool get canGoBack => routeStack.length > 1;
  bool get isInStoreArea => Routes.storeRoutes.contains(currentRoute);

  void navigateTo(String route, {bool replaceTop = false}) {
    if (route == currentRoute) return;
    if (replaceTop && routeStack.isNotEmpty) {
      routeStack[routeStack.length - 1] = route;
    } else {
      routeStack.add(route);
    }
    notifyListeners();
  }

  void goBack() {
    if (routeStack.length > 1) {
      routeStack.removeLast();
      notifyListeners();
    }
  }

  void toggleThemeMode() {
    if (themeMode == ThemeMode.dark) {
      themeMode = ThemeMode.light;
    } else {
      themeMode = ThemeMode.dark;
    }
    notifyListeners();
  }

  // --- Vitrine de Veículos ---
  void selectVehicle(String id) {
    selectedVehicleId = id;
    navigateTo(Routes.vehicleDetails);
  }

  VehicleListing get selectedVehicle => vehicles.firstWhere(
        (v) => v.id == selectedVehicleId,
        orElse: () => vehicles.first,
      );

  void toggleFavoriteVehicle(String id) {
    vehicles = vehicles
        .map((v) => v.id == id ? v.copyWith(isFavorite: !v.isFavorite) : v)
        .toList();
    notifyListeners();
  }

  void addVehiclePhoto(String id, String filePath) {
    vehicles = vehicles
        .map((v) => v.id == id
            ? v.copyWith(localPhotoPaths: [...v.localPhotoPaths, filePath])
            : v)
        .toList();
    notifyListeners();
  }

  void setCatalogFilter(VehicleCategory category) {
    catalogFilter = category;
    notifyListeners();
  }

  void setCatalogSearch(String query) {
    catalogSearch = query;
    notifyListeners();
  }

  void submitCommercialRequest({
    required VehicleLeadRequestType type,
    required String vehicleHeadline,
    required String requesterName,
    required String requesterContact,
    required String details,
  }) {
    commercialRequests.insert(
      0,
      VehicleCommercialRequest(
        id: 'req_${DateTime.now().millisecondsSinceEpoch}',
        type: type,
        vehicleHeadline: vehicleHeadline,
        requesterName: requesterName,
        requesterContact: requesterContact,
        details: details,
        createdAtIso: DateTime.now().toIso8601String(),
      ),
    );
    notifyListeners();
  }

  void createStoreBackupAndEnterInternalStudio() {
    final payload = jsonEncode({
      'vehiclesCount': vehicles.length,
      'requestsCount': commercialRequests.length,
      'tagline': storePrefs.storeTagline,
      'ts': DateTime.now().toIso8601String(),
    });
    final hash = sha256.convert(utf8.encode(payload)).toString();
    storeBackups.insert(
      0,
      StoreBackupRecord(
        backupId: 'bkp_${DateTime.now().millisecondsSinceEpoch}',
        createdAtIso: DateTime.now().toIso8601String(),
        sha256: hash,
        itemCount: vehicles.length + commercialRequests.length,
      ),
    );
    routeStack
      ..clear()
      ..add(Routes.home);
    notifyListeners();
  }

  void returnToCommercialStore() {
    routeStack
      ..clear()
      ..add(Routes.vehicleHome);
    notifyListeners();
  }

  void updateStorePreferences(StoreUiPreferences prefs) {
    storePrefs = prefs;
    notifyListeners();
  }

  void updateContactChannel(
    StoreContactChannelType type,
    String destination,
  ) {
    contactChannel = type;
    contactDestination = destination.trim();
    notifyListeners();
  }

  // --- Editor & Importação ---
  Future<void> importImageFromPath(String sourcePath) async {
    final f = File(sourcePath);
    if (!f.existsSync()) return;
    final bytes = await f.readAsBytes();
    final decoded = img.decodeImage(bytes);
    if (decoded == null) {
      AppDiagnosticsCenter.instance.reportError(
        title: 'Falha ao decodificar imagem',
        whereHappened: 'StudioStateController.importImageFromPath',
        moment: 'Importação da galeria',
        whatCaused: 'Arquivo inválido ou formato não suportado.',
        triggeringCall: sourcePath,
      );
      return;
    }
    var oriented = img.bakeOrientation(decoded);
    const maxEdge = 1600;
    if (oriented.width > maxEdge || oriented.height > maxEdge) {
      oriented = oriented.width >= oriented.height
          ? img.copyResize(oriented, width: maxEdge)
          : img.copyResize(oriented, height: maxEdge);
    }
    final saved = await storage.savePrivateBytes(
      projectId: activeProjectId,
      folderName: 'source',
      fileName: 'imported_${DateTime.now().millisecondsSinceEpoch}.png',
      bytes: Uint8List.fromList(img.encodePng(oriented)),
    );
    if (importedImagePath != null) {
      _editorUndoPaths.add(importedImagePath!);
      _editorRedoPaths.clear();
    }
    importedImagePath = saved.path;
    importedWidth = oriented.width;
    importedHeight = oriented.height;
    selectionPackage = null;
    refinementReport = null;
    generationMode = GenerationMode.inpaint;
    notifyListeners();
  }

  Future<void> rotateImported90() async {
    if (importedImagePath == null) return;
    final bytes = await File(importedImagePath!).readAsBytes();
    final decoded = img.decodeImage(bytes);
    if (decoded == null) return;
    final rotated = img.copyRotate(decoded, angle: 90);
    final saved = await storage.savePrivateBytes(
      projectId: activeProjectId,
      folderName: 'source',
      fileName: 'rot_${DateTime.now().millisecondsSinceEpoch}.png',
      bytes: Uint8List.fromList(img.encodePng(rotated)),
    );
    _editorUndoPaths.add(importedImagePath!);
    _editorRedoPaths.clear();
    importedImagePath = saved.path;
    importedWidth = rotated.width;
    importedHeight = rotated.height;
    selectionPackage = null;
    notifyListeners();
  }

  bool get canUndoImage => _editorUndoPaths.isNotEmpty;
  bool get canRedoImage => _editorRedoPaths.isNotEmpty;

  void undoImageEdit() {
    if (!canUndoImage || importedImagePath == null) return;
    _editorRedoPaths.add(importedImagePath!);
    importedImagePath = _editorUndoPaths.removeLast();
    notifyListeners();
  }

  void redoImageEdit() {
    if (!canRedoImage || importedImagePath == null) return;
    _editorUndoPaths.add(importedImagePath!);
    importedImagePath = _editorRedoPaths.removeLast();
    notifyListeners();
  }

  // --- Prompt Studio ---
  void updatePrompts(String pos, String neg, {bool recordUndo = true}) {
    positivePrompt = pos;
    negativePrompt = neg;
    if (recordUndo) {
      promptUndoStack.record(PromptSnapshot(positive: pos, negative: neg));
    }
    notifyListeners();
  }

  void saveCurrentPromptEntry() {
    savedPrompts.insert(
      0,
      SavedPromptEntry(
        positive: positivePrompt,
        negative: negativePrompt,
        savedAtMillis: DateTime.now().millisecondsSinceEpoch,
      ),
    );
    notifyListeners();
  }

  // --- IA 1 Seleção ---
  Future<String?> runIa1Selection() async {
    if (importedImagePath == null) {
      return 'Importe uma imagem no Editor antes de executar a IA 1.';
    }
    final maskEval = motorCentral.maskRestrictionsEngine.evaluate(
      stage: MaskRestrictionStage.ia1InitialSelection,
      mode: null,
      selection: null,
      originalImagePath: importedImagePath,
      promptPositive: positivePrompt,
      promptNegative: negativePrompt,
      activeProfile: motorCentral.activeProfileState,
      workspacePolicy: motorCentral.workspaceRulesPolicy,
      requireFilesOnDisk: false,
    );
    if (!maskEval.allowed) {
      return maskEval.blockingReason ?? 'IA 1 bloqueada pelo Módulo 2.';
    }
    isBusy = true;
    busyProgress = 0.35;
    busyMessage = 'Executando IA 1 (Segmentação Local)...';
    notifyListeners();
    try {
      final nextVer = (selectionPackage?.version ?? 0) + 1;
      selectionPackage = await ia1Engine.analyze(
        imagePath: importedImagePath!,
        projectId: activeProjectId,
        version: nextVer,
        promptHint: positivePrompt,
      );
      refinementReport = null;
      return null;
    } catch (e) {
      return 'Falha na IA 1: $e';
    } finally {
      isBusy = false;
      busyProgress = 0.0;
      busyMessage = '';
      notifyListeners();
    }
  }

  void toggleRegionLock(String regionId) {
    final pkg = selectionPackage;
    if (pkg == null) return;
    selectionPackage = pkg.copyWith(
      masks: pkg.masks
          .map((m) =>
              m.regionId == regionId ? m.copyWith(locked: !m.locked) : m)
          .toList(),
      version: pkg.version + 1,
      approved: false,
      approvedAtMillis: 0,
      approvalSealSha256: '',
    );
    notifyListeners();
  }

  String? approveSelectionManually() {
    final pkg = selectionPackage;
    if (pkg == null) return 'Execute a IA 1 antes de aprovar.';
    final eval = motorCentral.maskRestrictionsEngine.evaluateBeforeApproval(
      selection: pkg,
      activeProfile: motorCentral.activeProfileState,
      workspacePolicy: motorCentral.workspaceRulesPolicy,
      promptPositive: positivePrompt,
      promptNegative: negativePrompt,
      requireFilesOnDisk: true,
    );
    if (!eval.allowed) {
      return eval.blockingReason ?? 'Aprovação bloqueada pelo Módulo 2.';
    }
    selectionPackage = pkg.withSafeApproval(includeDiskFileHashes: true);
    notifyListeners();
    return null;
  }

  // --- IA 2 Refinamento de Máscaras ---
  Future<String?> runIa2MaskRefinement() async {
    final pkg = selectionPackage;
    if (pkg == null) return 'Execute a seleção da IA 1 primeiro.';
    final eval = motorCentral.maskRestrictionsEngine.evaluateBeforeIa2Refinement(
      selection: pkg,
      activeProfile: motorCentral.activeProfileState,
      workspacePolicy: motorCentral.workspaceRulesPolicy,
      requireFilesOnDisk: true,
    );
    if (!eval.allowed) {
      return eval.blockingReason ?? 'Refinamento IA 2 bloqueado pelo Módulo 2.';
    }
    isBusy = true;
    busyProgress = 0.5;
    busyMessage = 'Executando IA 2 (Refinamento de bordas)...';
    notifyListeners();
    try {
      final report = await ia2Refiner.refine(pkg);
      refinementReport = report;
      selectionPackage = report.afterPackage;
      return null;
    } catch (e) {
      return 'Erro no refinamento IA 2: $e';
    } finally {
      isBusy = false;
      busyProgress = 0.0;
      busyMessage = '';
      notifyListeners();
    }
  }

  // --- Geração Principal (1ª e 2ª passagem) ---
  Future<GenerationResult> runGeneration({bool isSecondPass = false}) async {
    final inputPath = isSecondPass
        ? (lastGenerationResult?.outputImagePath ?? importedImagePath)
        : importedImagePath;
    final req = GenerationRequest(
      projectId: activeProjectId,
      modelId: selectedAiId,
      mode: generationMode,
      promptPositive: positivePrompt,
      promptNegative: negativePrompt,
      weightedSegments: PromptWeightEditor.extractWeightedSegments(positivePrompt)
          .map((e) => '${e.text}:${e.weight}')
          .toList(),
      inputImagePath: inputPath,
      selection: selectionPackage,
      width: QualityProfilePreset.defaultProfiles
          .firstWhere((p) => p.id == qualityProfile)
          .width,
      height: QualityProfilePreset.defaultProfiles
          .firstWhere((p) => p.id == qualityProfile)
          .height,
      steps: steps,
      cfg: cfg,
      seed: seed,
      scheduler: scheduler,
      denoiseStrength:
          isSecondPass ? (denoiseStrength * 0.68).clamp(0.25, 0.72) : denoiseStrength,
    );

    isBusy = true;
    busyProgress = 0.05;
    busyMessage = isSecondPass
        ? 'Executando 2ª IA com os mesmos prompts...'
        : 'Iniciando geração (${generationMode.wireValue})...';
    notifyListeners();

    try {
      final res = await generationAdapter.executeWithMotorCentral(
        motorCentral: motorCentral,
        request: req,
        isSecondAiPass: isSecondPass,
        onProgress: (p) {
          busyProgress = p.fraction;
          busyMessage = p.statusMessage;
          notifyListeners();
        },
      );
      if (isSecondPass) {
        secondPassResult = res;
      } else {
        lastGenerationResult = res;
      }
      if (res.success && saveHistoryEnabled) {
        history.insert(
          0,
          GenerationHistoryRecord(
            id: 'hist_${DateTime.now().millisecondsSinceEpoch}',
            projectId: activeProjectId,
            promptPositive: positivePrompt,
            promptNegative: negativePrompt,
            weightsSummary:
                PromptWeightEditor.formatWeightsSummary(positivePrompt),
            modelId: SelectableAiProfile.byId(selectedAiId).name,
            parametersJson: jsonEncode({
              'steps': steps,
              'cfg': cfg,
              'denoise': denoiseStrength,
              'scheduler': scheduler,
            }),
            seed: res.usedSeed,
            mode: generationMode.wireValue.toUpperCase(),
            outputImageUri: res.outputImagePath,
            passNumber: isSecondPass ? 2 : 1,
            restrictionProfile: motorCentral.activeProfileId.displayName,
            createdAtMillis: DateTime.now().millisecondsSinceEpoch,
          ),
        );
      }
      return res;
    } finally {
      isBusy = false;
      busyProgress = 0.0;
      busyMessage = '';
      notifyListeners();
    }
  }

  void promptUndo() {
    final snap = promptUndoStack.undo();
    if (snap == null) return;
    positivePrompt = snap.positive;
    negativePrompt = snap.negative;
    notifyListeners();
  }

  void promptRedo() {
    final snap = promptUndoStack.redo();
    if (snap == null) return;
    positivePrompt = snap.positive;
    negativePrompt = snap.negative;
    notifyListeners();
  }

  void applyPromptPreset(PromptPreset preset) {
    updatePrompts(preset.positive, preset.negative);
  }

  void setSelectedAiId(String aiId) {
    selectedAiId = aiId;
    final profile = SelectableAiProfile.byId(aiId);
    steps = profile.recommendedSteps;
    cfg = profile.recommendedCfg;
    scheduler = profile.recommendedScheduler;
    if (!profile.supportedModes.contains(generationMode)) {
      generationMode = profile.supportedModes.first;
    }
    notifyListeners();
  }

  void setGenerationMode(GenerationMode mode) {
    generationMode = mode;
    notifyListeners();
  }

  void setQualityProfile(QualityProfileId id) {
    qualityProfile = id;
    final preset =
        QualityProfilePreset.defaultProfiles.firstWhere((p) => p.id == id);
    steps = preset.steps;
    cfg = preset.cfg;
    scheduler = preset.scheduler;
    notifyListeners();
  }

  void updateGenerationParams({
    int? steps,
    double? cfg,
    double? denoiseStrength,
    int? seed,
    String? scheduler,
  }) {
    if (steps != null) this.steps = steps;
    if (cfg != null) this.cfg = cfg;
    if (denoiseStrength != null) this.denoiseStrength = denoiseStrength;
    if (seed != null) this.seed = seed;
    if (scheduler != null) this.scheduler = scheduler;
    notifyListeners();
  }

  void setSaveHistoryEnabled(bool enabled) {
    saveHistoryEnabled = enabled;
    notifyListeners();
  }

  void setLowMemoryMode(bool enabled) {
    lowMemoryMode = enabled;
    notifyListeners();
  }

  void createStudioSnapshotBackup() {
    final data = jsonEncode({
      'profile': motorCentral.activeProfileId.name,
      'historyCount': history.length,
      'ts': DateTime.now().toIso8601String(),
    });
    studioBackups.insert(
      0,
      StoreBackupRecord(
        backupId: 'studio_bkp_${DateTime.now().millisecondsSinceEpoch}',
        createdAtIso: DateTime.now().toIso8601String(),
        sha256: sha256.convert(utf8.encode(data)).toString(),
        itemCount: history.length + 1,
      ),
    );
    notifyListeners();
  }
}
