import 'dart:convert';
import 'selection_models.dart';

enum BackendRuntimeState {
  stopped('Parado'),
  starting('Iniciando'),
  ready('Pronto'),
  generating('Gerando'),
  error('Erro');

  final String displayName;
  const BackendRuntimeState(this.displayName);
}

enum GenerationMode {
  txt2img('txt2img'),
  img2img('img2img'),
  inpaint('inpaint');

  final String wireValue;
  const GenerationMode(this.wireValue);
}

enum GenerationWireFormat {
  raw('raw'),
  jpeg('jpeg'),
  png('png');

  final String wireValue;
  const GenerationWireFormat(this.wireValue);
}

enum SelectableAiCategory {
  realistic,
  threeDCgi,
  existing,
}

class SelectableAiProfile {
  final String id;
  final String name;
  final String definition;
  final SelectableAiCategory category;
  final String shortDescription;
  final String mnnModelId;
  final String sourceRepo;
  final String license;
  final String styleTriggerTokens;
  final String defaultNegativeHints;
  final int recommendedSteps;
  final double recommendedCfg;
  final String recommendedScheduler;
  final String approxDownloadLabel;
  final List<GenerationMode> supportedModes;
  final bool hasBuiltInSafetyChecker;

  const SelectableAiProfile({
    required this.id,
    required this.name,
    required this.definition,
    required this.category,
    required this.shortDescription,
    required this.mnnModelId,
    required this.sourceRepo,
    required this.license,
    required this.styleTriggerTokens,
    required this.defaultNegativeHints,
    required this.recommendedSteps,
    required this.recommendedCfg,
    required this.recommendedScheduler,
    required this.approxDownloadLabel,
    required this.supportedModes,
    this.hasBuiltInSafetyChecker = false,
  });

  static const List<SelectableAiProfile> registeredSixAis = [
    SelectableAiProfile(
      id: 'epicrealism_cpu',
      name: 'epiCRealism Photo',
      definition: 'Imagem Realista',
      category: SelectableAiCategory.realistic,
      shortDescription:
          'Geração e edição fotorrealista cinematográfica em CPU, preservando iluminação natural e tecidos.',
      mnnModelId: 'absoluterealitycpu',
      sourceRepo: 'TheyCallMeHex/epiCRealism-ONNX',
      license: 'CreativeML Open RAIL-M (Sem safety checker)',
      styleTriggerTokens:
          'raw photo, photorealistic, natural skin pores, studio daylight',
      defaultNegativeHints:
          'cartoon, anime, 3d render, plastic skin, blurry, artifacts',
      recommendedSteps: 8,
      recommendedCfg: 6.5,
      recommendedScheduler: 'dpm',
      approxDownloadLabel: '~4.2 GB ONNX/MNN (CPU)',
      supportedModes: [
        GenerationMode.txt2img,
        GenerationMode.img2img,
        GenerationMode.inpaint,
      ],
    ),
    SelectableAiProfile(
      id: 'realistic_vision_cpu',
      name: 'Realistic Vision Hyper',
      definition: 'Imagem Realista',
      category: SelectableAiCategory.realistic,
      shortDescription:
          'Retratos humanos realistas em CPU mantendo traços faciais, estrutura e transições de idade.',
      mnnModelId: 'chilloutmixcpu',
      sourceRepo: 'Heliosoph/realistic-vision-hyper-onnx',
      license: 'CreativeML Open RAIL-M (Sem safety checker)',
      styleTriggerTokens:
          'photorealistic portrait, realistic human anatomy, natural facial traits',
      defaultNegativeHints:
          'cgi, illustration, plastic face, deformed features, blurry',
      recommendedSteps: 6,
      recommendedCfg: 2.0,
      recommendedScheduler: 'euler',
      approxDownloadLabel: '~4.2 GB ONNX Hyper (CPU)',
      supportedModes: [
        GenerationMode.txt2img,
        GenerationMode.img2img,
        GenerationMode.inpaint,
      ],
    ),
    SelectableAiProfile(
      id: 'modi_3d_cpu',
      name: 'Mo-Di Diffusion 3D',
      definition: 'Imagem 3D (Animação CGI)',
      category: SelectableAiCategory.threeDCgi,
      shortDescription:
          'Cria e transforma fotos em imagens 3D estilo filme de animação CGI com luz volumétrica.',
      mnnModelId: 'qteamixcpu',
      sourceRepo: 'TheyCallMeHex/Mo-Di-Diffusion-ONNX',
      license: 'CreativeML Open RAIL-M (Sem safety checker)',
      styleTriggerTokens:
          'modern disney style, 3d cgi animated movie still, volumetric lighting',
      defaultNegativeHints:
          '2d flat sketch, wireframe, stl mesh, 3d printing filament, lowres',
      recommendedSteps: 8,
      recommendedCfg: 7.0,
      recommendedScheduler: 'dpm',
      approxDownloadLabel: '~4.2 GB ONNX/MNN (CPU)',
      supportedModes: [
        GenerationMode.txt2img,
        GenerationMode.img2img,
        GenerationMode.inpaint,
      ],
    ),
    SelectableAiProfile(
      id: 'redshift_3d_cpu',
      name: 'Redshift 3D Render',
      definition: 'Imagem 3D (Render PBR)',
      category: SelectableAiCategory.threeDCgi,
      shortDescription:
          'Produz imagens 3D CGI estilo Octane/Redshift com materiais PBR e profundidade tridimensional.',
      mnnModelId: 'cuteyukimixcpu',
      sourceRepo: 'TheyCallMeHex/Redshift-Diffusion-ONNX',
      license: 'CreativeML Open RAIL-M (Sem safety checker)',
      styleTriggerTokens:
          'redshift style, 3d cgi render, octane render, pbr materials',
      defaultNegativeHints:
          '2d drawing, flat painting, cad wireframe, stl print, noisy artifacts',
      recommendedSteps: 8,
      recommendedCfg: 7.0,
      recommendedScheduler: 'dpm',
      approxDownloadLabel: '~4.2 GB ONNX/MNN (CPU)',
      supportedModes: [
        GenerationMode.txt2img,
        GenerationMode.img2img,
        GenerationMode.inpaint,
      ],
    ),
    SelectableAiProfile(
      id: 'lama_inpaint',
      name: 'LaMa Inpaint Neural',
      definition: 'Remoção & Reconstrução',
      category: SelectableAiCategory.existing,
      shortDescription:
          'Especializada em remover objetos indesejados reconstruindo fundo, roupas e mãos.',
      mnnModelId: 'lama_inpaint',
      sourceRepo: 'Carve/LaMa-ONNX',
      license: 'Apache-2.0 (Sem safety checker)',
      styleTriggerTokens: '',
      defaultNegativeHints: '',
      recommendedSteps: 6,
      recommendedCfg: 5.5,
      recommendedScheduler: 'lcm',
      approxDownloadLabel: '208 MB ONNX FFC',
      supportedModes: [
        GenerationMode.inpaint,
        GenerationMode.img2img,
      ],
    ),
    SelectableAiProfile(
      id: 'lcm_tiny_sd',
      name: 'LCM-Tiny-SD CPU',
      definition: 'Difusão Base Rápida',
      category: SelectableAiCategory.existing,
      shortDescription:
          'Motor leve de difusão em CPU ideal para variações rápidas e edições com mínimo uso de RAM.',
      mnnModelId: 'anythingv5cpu',
      sourceRepo: 'akameswa/lcm-tiny-sd-onnx-fp16',
      license: 'CreativeML Open RAIL-M (Sem safety checker)',
      styleTriggerTokens: '',
      defaultNegativeHints: '',
      recommendedSteps: 6,
      recommendedCfg: 6.5,
      recommendedScheduler: 'lcm',
      approxDownloadLabel: '~1.08 GB ONNX/MNN',
      supportedModes: [
        GenerationMode.txt2img,
        GenerationMode.img2img,
        GenerationMode.inpaint,
      ],
    ),
  ];

  static SelectableAiProfile byId(String id) {
    return registeredSixAis.firstWhere(
      (e) => e.id == id,
      orElse: () => registeredSixAis.first,
    );
  }
}

enum QualityProfileId {
  leveCpu('Leve CPU (256×256)'),
  equilibradoCpu('Equilibrado CPU (384×384)'),
  limiteCpu('Máximo CPU (512×512)');

  final String displayName;
  const QualityProfileId(this.displayName);
}

class QualityProfilePreset {
  final QualityProfileId id;
  final int width;
  final int height;
  final int steps;
  final double cfg;
  final String scheduler;
  final String honestyNotice;

  const QualityProfilePreset({
    required this.id,
    required this.width,
    required this.height,
    required this.steps,
    required this.cfg,
    required this.scheduler,
    required this.honestyNotice,
  });

  static const List<QualityProfilePreset> defaultProfiles = [
    QualityProfilePreset(
      id: QualityProfileId.leveCpu,
      width: 256,
      height: 256,
      steps: 8,
      cfg: 6.5,
      scheduler: 'dpm',
      honestyNotice:
          'Ponto de partida seguro para 4 GB RAM. Tempo depende de medição real no aparelho.',
    ),
    QualityProfilePreset(
      id: QualityProfileId.equilibradoCpu,
      width: 384,
      height: 384,
      steps: 12,
      cfg: 7.0,
      scheduler: 'dpm',
      honestyNotice:
          'Perfil intermediário. Acompanhe memória livre e aquecimento durante o teste.',
    ),
    QualityProfilePreset(
      id: QualityProfileId.limiteCpu,
      width: 512,
      height: 512,
      steps: 18,
      cfg: 7.5,
      scheduler: 'dpm_karras',
      honestyNotice:
          'Teto máximo CPU (512×512). Sujeito à RAM disponível do dispositivo.',
    ),
  ];
}

class EngineCapabilities {
  final String backendName;
  final List<GenerationMode> supportedModes;
  final List<String> supportedSchedulers;
  final int maxWidth;
  final int maxHeight;
  final bool cpuOnly;
  final bool nativeExecutablePresent;
  final bool tokenizerAssetPresent;
  final List<String> installedModelIds;
  final List<String> missingRequirements;
  final bool supportsImg2Img;
  final List<String> missingImg2ImgRequirements;

  const EngineCapabilities({
    required this.backendName,
    required this.supportedModes,
    required this.supportedSchedulers,
    required this.maxWidth,
    required this.maxHeight,
    required this.cpuOnly,
    required this.nativeExecutablePresent,
    required this.tokenizerAssetPresent,
    required this.installedModelIds,
    required this.missingRequirements,
    this.supportsImg2Img = false,
    this.missingImg2ImgRequirements = const [],
  });

  bool get canGenerateNow =>
      nativeExecutablePresent &&
      tokenizerAssetPresent &&
      installedModelIds.isNotEmpty;

  bool get canRunImg2ImgOrInpaintNow => canGenerateNow && supportsImg2Img;
}

class BackendParameterLimits {
  final String backendName;
  final List<GenerationMode> supportedModes;
  final List<String> supportedSchedulers;
  final int minWidth;
  final int maxWidth;
  final int minHeight;
  final int maxHeight;
  final int dimensionMultiple;
  final int minSteps;
  final int maxSteps;
  final double minCfg;
  final double maxCfg;
  final double minDenoise;
  final double maxDenoise;
  final int minBatch;
  final int maxBatch;

  const BackendParameterLimits({
    required this.backendName,
    required this.supportedModes,
    required this.supportedSchedulers,
    this.minWidth = 128,
    this.maxWidth = 512,
    this.minHeight = 128,
    this.maxHeight = 512,
    this.dimensionMultiple = 8,
    this.minSteps = 4,
    this.maxSteps = 25,
    this.minCfg = 1.0,
    this.maxCfg = 15.0,
    this.minDenoise = 0.10,
    this.maxDenoise = 0.95,
    this.minBatch = 1,
    this.maxBatch = 10,
  });

  factory BackendParameterLimits.fromCapabilities(EngineCapabilities cap) {
    return BackendParameterLimits(
      backendName: cap.backendName,
      supportedModes: cap.supportedModes,
      supportedSchedulers: cap.supportedSchedulers,
      maxWidth: cap.maxWidth.clamp(128, 512),
      maxHeight: cap.maxHeight.clamp(128, 512),
      maxSteps: cap.cpuOnly ? 25 : 50,
    );
  }

  String? validateAgainstBackend(GenerationRequest request) {
    if (!supportedModes.contains(request.mode)) {
      return "Modo '${request.mode.wireValue}' não é suportado pelo backend ativo ($backendName).";
    }
    if (!supportedSchedulers.contains(request.scheduler)) {
      return "Scheduler '${request.scheduler}' não suportado pelo backend (aceitos: ${supportedSchedulers.join(', ')}).";
    }
    if (request.width < minWidth ||
        request.width > maxWidth ||
        request.height < minHeight ||
        request.height > maxHeight) {
      return 'Resolução ${request.width}x${request.height} fora dos limites do backend ($minWidth–$maxWidth × $minHeight–$maxHeight).';
    }
    if (request.width % dimensionMultiple != 0 ||
        request.height % dimensionMultiple != 0) {
      return 'Largura e altura precisam ser múltiplos de $dimensionMultiple (${request.width}x${request.height}).';
    }
    if (request.steps < minSteps || request.steps > maxSteps) {
      return 'Steps (${request.steps}) fora da faixa suportada ($minSteps..$maxSteps).';
    }
    if (request.cfg < minCfg || request.cfg > maxCfg) {
      return 'CFG (${request.cfg}) fora da faixa suportada ($minCfg..$maxCfg).';
    }
    if (request.mode != GenerationMode.txt2img &&
        (request.denoiseStrength < minDenoise ||
            request.denoiseStrength > maxDenoise)) {
      return 'Denoise (${request.denoiseStrength}) fora da faixa suportada ($minDenoise..$maxDenoise).';
    }
    return request.validate(maxCpuEdgePx: maxWidth < maxHeight ? maxWidth : maxHeight);
  }
}

class GenerationRequest {
  final String projectId;
  final String modelId;
  final GenerationMode mode;
  final String promptPositive;
  final String promptNegative;
  final List<String> weightedSegments;
  final String? inputImagePath;
  final String inputImageBase64;
  final String maskBase64;
  final SelectionPackage? selection;
  final Set<String> targetRegionIds;
  final int width;
  final int height;
  final int steps;
  final double cfg;
  final int seed;
  final String scheduler;
  final double denoiseStrength;
  final int batchCount;
  final GenerationWireFormat previewFormat;
  final GenerationWireFormat outputFormat;
  final bool useOpenCl;

  const GenerationRequest({
    this.projectId = '',
    this.modelId = 'epicrealism_cpu',
    this.mode = GenerationMode.txt2img,
    required this.promptPositive,
    this.promptNegative = '',
    this.weightedSegments = const [],
    this.inputImagePath,
    this.inputImageBase64 = '',
    this.maskBase64 = '',
    this.selection,
    this.targetRegionIds = const {},
    this.width = 384,
    this.height = 384,
    this.steps = 12,
    this.cfg = 7.0,
    this.seed = 42,
    this.scheduler = 'dpm',
    this.denoiseStrength = 0.6,
    this.batchCount = 1,
    this.previewFormat = GenerationWireFormat.jpeg,
    this.outputFormat = GenerationWireFormat.png,
    this.useOpenCl = false,
  });

  String? validate({int maxCpuEdgePx = 512}) {
    if (promptPositive.trim().isEmpty) {
      return 'O prompt positivo não pode ficar vazio.';
    }
    if (steps < 1 || steps > 50) {
      return 'Steps deve ficar entre 1 e 50 (atual: $steps).';
    }
    if (cfg < 1.0 || cfg > 20.0) {
      return 'CFG deve ficar entre 1.0 e 20.0 (atual: $cfg).';
    }
    if (width <= 0 || height <= 0) {
      return 'Resolução inválida (${width}x$height).';
    }
    if (width % 8 != 0 || height % 8 != 0) {
      return 'Largura e altura precisam ser múltiplos de 8 (${width}x$height).';
    }
    if (width > maxCpuEdgePx || height > maxCpuEdgePx) {
      return 'Perfil CPU seguro limitado a ${maxCpuEdgePx}x$maxCpuEdgePx (solicitado ${width}x$height).';
    }
    if (batchCount < 1 || batchCount > 10) {
      return 'Batch deve ficar entre 1 e 10.';
    }
    if (mode != GenerationMode.txt2img &&
        inputImageBase64.trim().isEmpty &&
        (inputImagePath == null || inputImagePath!.trim().isEmpty)) {
      return 'Modo ${mode.wireValue} exige imagem base.';
    }
    if (mode == GenerationMode.inpaint &&
        maskBase64.trim().isEmpty &&
        (selection == null || selection!.masks.isEmpty)) {
      return 'Modo inpaint exige máscara.';
    }
    return null;
  }
}

class GenerationProgress {
  final int step;
  final int totalSteps;
  final double fraction;
  final String statusMessage;
  final String? previewImagePath;

  const GenerationProgress({
    required this.step,
    required this.totalSteps,
    required this.fraction,
    required this.statusMessage,
    this.previewImagePath,
  });
}

class GenerationResult {
  final bool success;
  final String? outputImagePath;
  final String? outputBase64;
  final int durationMillis;
  final int usedSeed;
  final String? errorMessage;
  final String? adminReportId;
  final List<String> restrictionFailureWarnings;

  const GenerationResult({
    required this.success,
    this.outputImagePath,
    this.outputBase64,
    this.durationMillis = 0,
    this.usedSeed = 42,
    this.errorMessage,
    this.adminReportId,
    this.restrictionFailureWarnings = const [],
  });

  GenerationResult copyWith({
    bool? success,
    String? outputImagePath,
    String? outputBase64,
    int? durationMillis,
    int? usedSeed,
    String? errorMessage,
    String? adminReportId,
    List<String>? restrictionFailureWarnings,
  }) {
    return GenerationResult(
      success: success ?? this.success,
      outputImagePath: outputImagePath ?? this.outputImagePath,
      outputBase64: outputBase64 ?? this.outputBase64,
      durationMillis: durationMillis ?? this.durationMillis,
      usedSeed: usedSeed ?? this.usedSeed,
      errorMessage: errorMessage ?? this.errorMessage,
      adminReportId: adminReportId ?? this.adminReportId,
      restrictionFailureWarnings:
          restrictionFailureWarnings ?? this.restrictionFailureWarnings,
    );
  }
}

class LocalDreamWireProtocol {
  static const List<String> supportedSchedulers = [
    'dpm',
    'dpm_karras',
    'euler',
    'euler_a',
    'lcm',
  ];

  static String buildGeneratePayload(GenerationRequest request) {
    final map = <String, dynamic>{
      'prompt': request.promptPositive.trim(),
      'negative_prompt': request.promptNegative.trim(),
      'steps': request.steps,
      'cfg': double.parse(request.cfg.toStringAsFixed(2)),
      'seed': request.seed,
      'width': request.width,
      'height': request.height,
      'scheduler': request.scheduler,
      'denoise_strength':
          double.parse(request.denoiseStrength.toStringAsFixed(2)),
      'show_diffusion_process': false,
      'show_diffusion_stride': 1,
      'preview_format': request.previewFormat.wireValue,
      'output_format': request.outputFormat.wireValue,
      'use_opencl': request.useOpenCl,
    };
    if (request.inputImageBase64.trim().isNotEmpty) {
      map['image'] = request.inputImageBase64;
    }
    if (request.maskBase64.trim().isNotEmpty) {
      map['mask'] = request.maskBase64;
    }
    return jsonEncode(map);
  }
}
