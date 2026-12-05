import 'dart:convert';

class ProjectRecord {
  final String id;
  final String name;
  final String? originalImagePath;
  final String? maskBundleJson;
  final String? manualEditsJson;
  final int approvedSelectionVersion;
  final bool isSelectionApproved;
  final String resultIdsJson;
  final int createdAtMillis;
  final int updatedAtMillis;

  const ProjectRecord({
    required this.id,
    required this.name,
    this.originalImagePath,
    this.maskBundleJson,
    this.manualEditsJson,
    this.approvedSelectionVersion = 0,
    this.isSelectionApproved = false,
    this.resultIdsJson = '[]',
    required this.createdAtMillis,
    required this.updatedAtMillis,
  });

  ProjectRecord copyWith({
    String? id,
    String? name,
    String? originalImagePath,
    String? maskBundleJson,
    String? manualEditsJson,
    int? approvedSelectionVersion,
    bool? isSelectionApproved,
    String? resultIdsJson,
    int? createdAtMillis,
    int? updatedAtMillis,
  }) {
    return ProjectRecord(
      id: id ?? this.id,
      name: name ?? this.name,
      originalImagePath: originalImagePath ?? this.originalImagePath,
      maskBundleJson: maskBundleJson ?? this.maskBundleJson,
      manualEditsJson: manualEditsJson ?? this.manualEditsJson,
      approvedSelectionVersion:
          approvedSelectionVersion ?? this.approvedSelectionVersion,
      isSelectionApproved: isSelectionApproved ?? this.isSelectionApproved,
      resultIdsJson: resultIdsJson ?? this.resultIdsJson,
      createdAtMillis: createdAtMillis ?? this.createdAtMillis,
      updatedAtMillis: updatedAtMillis ?? this.updatedAtMillis,
    );
  }

  Map<String, dynamic> toJson() => {
        'id': id,
        'name': name,
        'originalImagePath': originalImagePath,
        'maskBundleJson': maskBundleJson,
        'manualEditsJson': manualEditsJson,
        'approvedSelectionVersion': approvedSelectionVersion,
        'isSelectionApproved': isSelectionApproved,
        'resultIdsJson': resultIdsJson,
        'createdAtMillis': createdAtMillis,
        'updatedAtMillis': updatedAtMillis,
      };

  factory ProjectRecord.fromJson(Map<String, dynamic> json) => ProjectRecord(
        id: json['id'] as String? ?? '',
        name: json['name'] as String? ?? 'Projeto',
        originalImagePath: json['originalImagePath'] as String?,
        maskBundleJson: json['maskBundleJson'] as String?,
        manualEditsJson: json['manualEditsJson'] as String?,
        approvedSelectionVersion:
            (json['approvedSelectionVersion'] as num?)?.toInt() ?? 0,
        isSelectionApproved: json['isSelectionApproved'] as bool? ?? false,
        resultIdsJson: json['resultIdsJson'] as String? ?? '[]',
        createdAtMillis: (json['createdAtMillis'] as num?)?.toInt() ?? 0,
        updatedAtMillis: (json['updatedAtMillis'] as num?)?.toInt() ?? 0,
      );
}

class GenerationHistoryRecord {
  final String id;
  final String? projectId;
  final String promptPositive;
  final String promptNegative;
  final String weightsSummary;
  final String modelId;
  final String parametersJson;
  final int seed;
  final String mode;
  final String? outputImageUri;
  final int passNumber;
  final String restrictionProfile;
  final int createdAtMillis;

  const GenerationHistoryRecord({
    required this.id,
    this.projectId,
    required this.promptPositive,
    required this.promptNegative,
    required this.weightsSummary,
    required this.modelId,
    required this.parametersJson,
    required this.seed,
    required this.mode,
    this.outputImageUri,
    this.passNumber = 1,
    this.restrictionProfile = 'Familiar',
    required this.createdAtMillis,
  });

  Map<String, dynamic> toJson() => {
        'id': id,
        'projectId': projectId,
        'promptPositive': promptPositive,
        'promptNegative': promptNegative,
        'weightsSummary': weightsSummary,
        'modelId': modelId,
        'parametersJson': parametersJson,
        'seed': seed,
        'mode': mode,
        'outputImageUri': outputImageUri,
        'passNumber': passNumber,
        'restrictionProfile': restrictionProfile,
        'createdAtMillis': createdAtMillis,
      };

  factory GenerationHistoryRecord.fromJson(Map<String, dynamic> json) =>
      GenerationHistoryRecord(
        id: json['id'] as String? ?? '',
        projectId: json['projectId'] as String?,
        promptPositive: json['promptPositive'] as String? ?? '',
        promptNegative: json['promptNegative'] as String? ?? '',
        weightsSummary: json['weightsSummary'] as String? ?? 'Padrão (1.0)',
        modelId: json['modelId'] as String? ?? '',
        parametersJson: json['parametersJson'] as String? ?? '{}',
        seed: (json['seed'] as num?)?.toInt() ?? 42,
        mode: json['mode'] as String? ?? 'TXT2IMG',
        outputImageUri: json['outputImageUri'] as String?,
        passNumber: (json['passNumber'] as num?)?.toInt() ?? 1,
        restrictionProfile:
            json['restrictionProfile'] as String? ?? 'Familiar',
        createdAtMillis: (json['createdAtMillis'] as num?)?.toInt() ?? 0,
      );
}

class UserPreferences {
  final String? activeProjectId;
  final bool saveHistoryEnabled;
  final bool exportToMediaStoreByDefault;
  final bool excludePersonalPhotosFromCodeExports;
  final bool lowMemoryProfileEnabled;
  final String savedPositivePrompt;
  final String savedNegativePrompt;
  final String promptHistoryJson;

  const UserPreferences({
    this.activeProjectId,
    this.saveHistoryEnabled = true,
    this.exportToMediaStoreByDefault = false,
    this.excludePersonalPhotosFromCodeExports = true,
    this.lowMemoryProfileEnabled = true,
    this.savedPositivePrompt = '',
    this.savedNegativePrompt = '',
    this.promptHistoryJson = '[]',
  });

  UserPreferences copyWith({
    String? activeProjectId,
    bool? saveHistoryEnabled,
    bool? exportToMediaStoreByDefault,
    bool? excludePersonalPhotosFromCodeExports,
    bool? lowMemoryProfileEnabled,
    String? savedPositivePrompt,
    String? savedNegativePrompt,
    String? promptHistoryJson,
  }) {
    return UserPreferences(
      activeProjectId: activeProjectId ?? this.activeProjectId,
      saveHistoryEnabled: saveHistoryEnabled ?? this.saveHistoryEnabled,
      exportToMediaStoreByDefault:
          exportToMediaStoreByDefault ?? this.exportToMediaStoreByDefault,
      excludePersonalPhotosFromCodeExports:
          excludePersonalPhotosFromCodeExports ??
              this.excludePersonalPhotosFromCodeExports,
      lowMemoryProfileEnabled:
          lowMemoryProfileEnabled ?? this.lowMemoryProfileEnabled,
      savedPositivePrompt: savedPositivePrompt ?? this.savedPositivePrompt,
      savedNegativePrompt: savedNegativePrompt ?? this.savedNegativePrompt,
      promptHistoryJson: promptHistoryJson ?? this.promptHistoryJson,
    );
  }

  String toJsonString() => jsonEncode({
        'activeProjectId': activeProjectId,
        'saveHistoryEnabled': saveHistoryEnabled,
        'exportToMediaStoreByDefault': exportToMediaStoreByDefault,
        'excludePersonalPhotosFromCodeExports':
            excludePersonalPhotosFromCodeExports,
        'lowMemoryProfileEnabled': lowMemoryProfileEnabled,
        'savedPositivePrompt': savedPositivePrompt,
        'savedNegativePrompt': savedNegativePrompt,
        'promptHistoryJson': promptHistoryJson,
      });
}
