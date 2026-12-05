import 'dart:convert';
import 'dart:io';
import 'package:crypto/crypto.dart';

enum RegionCategory {
  person('Pessoa'),
  face('Rosto'),
  hair('Cabelo'),
  clothing('Roupa'),
  bodyPart('Corpo/Partes'),
  sceneBackground('Fundo/Cena'),
  object('Objeto');

  final String displayName;
  const RegionCategory(this.displayName);

  static RegionCategory fromWire(String raw) {
    final norm = raw.replaceAll('_', '').toLowerCase();
    return RegionCategory.values.firstWhere(
      (e) => e.name.toLowerCase() == norm,
      orElse: () => RegionCategory.object,
    );
  }
}

class RegionMask {
  final String regionId;
  final String label;
  final RegionCategory category;
  final String maskPath;
  final int width;
  final int height;
  final double confidence;
  final double coverageFraction;
  final bool editable;
  final bool locked;
  final String colorHex;
  final String description;

  const RegionMask({
    required this.regionId,
    required this.label,
    required this.category,
    required this.maskPath,
    required this.width,
    required this.height,
    required this.confidence,
    required this.coverageFraction,
    this.editable = true,
    this.locked = false,
    this.colorHex = '#2563EB',
    this.description = '',
  });

  RegionMask copyWith({
    String? regionId,
    String? label,
    RegionCategory? category,
    String? maskPath,
    int? width,
    int? height,
    double? confidence,
    double? coverageFraction,
    bool? editable,
    bool? locked,
    String? colorHex,
    String? description,
  }) {
    return RegionMask(
      regionId: regionId ?? this.regionId,
      label: label ?? this.label,
      category: category ?? this.category,
      maskPath: maskPath ?? this.maskPath,
      width: width ?? this.width,
      height: height ?? this.height,
      confidence: confidence ?? this.confidence,
      coverageFraction: coverageFraction ?? this.coverageFraction,
      editable: editable ?? this.editable,
      locked: locked ?? this.locked,
      colorHex: colorHex ?? this.colorHex,
      description: description ?? this.description,
    );
  }

  Map<String, dynamic> toJson() => {
        'regionId': regionId,
        'label': label,
        'category': category.name,
        'maskPath': maskPath,
        'width': width,
        'height': height,
        'confidence': confidence,
        'coverageFraction': coverageFraction,
        'editable': editable,
        'locked': locked,
        'colorHex': colorHex,
        'description': description,
      };

  factory RegionMask.fromJson(Map<String, dynamic> json) => RegionMask(
        regionId: json['regionId'] as String? ?? '',
        label: json['label'] as String? ?? '',
        category: RegionCategory.fromWire(json['category'] as String? ?? 'object'),
        maskPath: json['maskPath'] as String? ?? '',
        width: (json['width'] as num?)?.toInt() ?? 0,
        height: (json['height'] as num?)?.toInt() ?? 0,
        confidence: (json['confidence'] as num?)?.toDouble() ?? 0.0,
        coverageFraction: (json['coverageFraction'] as num?)?.toDouble() ?? 0.0,
        editable: json['editable'] as bool? ?? true,
        locked: json['locked'] as bool? ?? false,
        colorHex: json['colorHex'] as String? ?? '#2563EB',
        description: json['description'] as String? ?? '',
      );
}

class LandmarkPoint {
  final String id;
  final String name;
  final double xNormalized;
  final double yNormalized;
  final double inFrameLikelihood;
  final bool occluded;

  const LandmarkPoint({
    required this.id,
    required this.name,
    required this.xNormalized,
    required this.yNormalized,
    required this.inFrameLikelihood,
    required this.occluded,
  });

  Map<String, dynamic> toJson() => {
        'id': id,
        'name': name,
        'xNormalized': xNormalized,
        'yNormalized': yNormalized,
        'inFrameLikelihood': inFrameLikelihood,
        'occluded': occluded,
      };

  factory LandmarkPoint.fromJson(Map<String, dynamic> json) => LandmarkPoint(
        id: json['id'] as String? ?? '',
        name: json['name'] as String? ?? '',
        xNormalized: (json['xNormalized'] as num?)?.toDouble() ?? 0.0,
        yNormalized: (json['yNormalized'] as num?)?.toDouble() ?? 0.0,
        inFrameLikelihood:
            (json['inFrameLikelihood'] as num?)?.toDouble() ?? 0.0,
        occluded: json['occluded'] as bool? ?? false,
      );
}

class UnrecognizedRegion {
  final String regionId;
  final String label;
  final String reason;
  final bool isCutOff;
  final bool isOccluded;
  final bool isMissingModel;

  const UnrecognizedRegion({
    required this.regionId,
    required this.label,
    required this.reason,
    this.isCutOff = false,
    this.isOccluded = false,
    this.isMissingModel = false,
  });

  Map<String, dynamic> toJson() => {
        'regionId': regionId,
        'label': label,
        'reason': reason,
        'isCutOff': isCutOff,
        'isOccluded': isOccluded,
        'isMissingModel': isMissingModel,
      };

  factory UnrecognizedRegion.fromJson(Map<String, dynamic> json) =>
      UnrecognizedRegion(
        regionId: json['regionId'] as String? ?? '',
        label: json['label'] as String? ?? '',
        reason: json['reason'] as String? ?? '',
        isCutOff: json['isCutOff'] as bool? ?? false,
        isOccluded: json['isOccluded'] as bool? ?? false,
        isMissingModel: json['isMissingModel'] as bool? ?? false,
      );
}

enum MaskEditOperation {
  brushAdd,
  eraseSubtract,
  lockRegion,
  unlockRegion,
  invert,
  smooth,
  expand,
  contract,
}

class MaskEdit {
  final String editId;
  final String regionId;
  final MaskEditOperation operation;
  final double radiusPx;
  final int timestampMillis;

  const MaskEdit({
    required this.editId,
    required this.regionId,
    required this.operation,
    this.radiusPx = 0.0,
    required this.timestampMillis,
  });

  Map<String, dynamic> toJson() => {
        'editId': editId,
        'regionId': regionId,
        'operation': operation.name,
        'radiusPx': radiusPx,
        'timestampMillis': timestampMillis,
      };

  factory MaskEdit.fromJson(Map<String, dynamic> json) {
    final opRaw = (json['operation'] as String? ?? '').replaceAll('_', '').toLowerCase();
    return MaskEdit(
      editId: json['editId'] as String? ?? '',
      regionId: json['regionId'] as String? ?? '',
      operation: MaskEditOperation.values.firstWhere(
        (e) => e.name.toLowerCase() == opRaw,
        orElse: () => MaskEditOperation.brushAdd,
      ),
      radiusPx: (json['radiusPx'] as num?)?.toDouble() ?? 0.0,
      timestampMillis: (json['timestampMillis'] as num?)?.toInt() ?? 0,
    );
  }
}

class SelectionPackage {
  final String projectId;
  final String originalImagePath;
  final int imageWidth;
  final int imageHeight;
  final bool exifOrientationCorrected;
  final List<RegionMask> masks;
  final List<LandmarkPoint> landmarks;
  final Map<String, double> confidenceByRegion;
  final List<UnrecognizedRegion> unrecognizedRegions;
  final List<MaskEdit> manualEdits;
  final int version;
  final bool approved;
  final String engineSummary;
  final String requestedPromptSummary;
  final List<String> matchedRegionIds;
  final int approvedAtMillis;
  final String approvalSealSha256;

  const SelectionPackage({
    required this.projectId,
    required this.originalImagePath,
    required this.imageWidth,
    required this.imageHeight,
    required this.exifOrientationCorrected,
    required this.masks,
    required this.landmarks,
    required this.confidenceByRegion,
    required this.unrecognizedRegions,
    required this.manualEdits,
    required this.version,
    required this.approved,
    required this.engineSummary,
    this.requestedPromptSummary = '',
    this.matchedRegionIds = const [],
    this.approvedAtMillis = 0,
    this.approvalSealSha256 = '',
  });

  SelectionPackage copyWith({
    String? projectId,
    String? originalImagePath,
    int? imageWidth,
    int? imageHeight,
    bool? exifOrientationCorrected,
    List<RegionMask>? masks,
    List<LandmarkPoint>? landmarks,
    Map<String, double>? confidenceByRegion,
    List<UnrecognizedRegion>? unrecognizedRegions,
    List<MaskEdit>? manualEdits,
    int? version,
    bool? approved,
    String? engineSummary,
    String? requestedPromptSummary,
    List<String>? matchedRegionIds,
    int? approvedAtMillis,
    String? approvalSealSha256,
  }) {
    return SelectionPackage(
      projectId: projectId ?? this.projectId,
      originalImagePath: originalImagePath ?? this.originalImagePath,
      imageWidth: imageWidth ?? this.imageWidth,
      imageHeight: imageHeight ?? this.imageHeight,
      exifOrientationCorrected:
          exifOrientationCorrected ?? this.exifOrientationCorrected,
      masks: masks ?? this.masks,
      landmarks: landmarks ?? this.landmarks,
      confidenceByRegion: confidenceByRegion ?? this.confidenceByRegion,
      unrecognizedRegions: unrecognizedRegions ?? this.unrecognizedRegions,
      manualEdits: manualEdits ?? this.manualEdits,
      version: version ?? this.version,
      approved: approved ?? this.approved,
      engineSummary: engineSummary ?? this.engineSummary,
      requestedPromptSummary:
          requestedPromptSummary ?? this.requestedPromptSummary,
      matchedRegionIds: matchedRegionIds ?? this.matchedRegionIds,
      approvedAtMillis: approvedAtMillis ?? this.approvedAtMillis,
      approvalSealSha256: approvalSealSha256 ?? this.approvalSealSha256,
    );
  }

  List<String> validateContract() {
    final errors = <String>[];
    if (projectId.trim().isEmpty) errors.add('projectId vazio');
    if (originalImagePath.trim().isEmpty) {
      errors.add('originalImagePath vazio');
    }
    if (imageWidth <= 0 || imageHeight <= 0) {
      errors.add('Dimensões originais inválidas (${imageWidth}x$imageHeight)');
    }
    if (version < 1) errors.add('Versão de seleção inválida ($version)');
    for (final mask in masks) {
      if (mask.width != imageWidth || mask.height != imageHeight) {
        errors.add(
          "Máscara '${mask.regionId}' (${mask.width}x${mask.height}) desalinhada da imagem (${imageWidth}x$imageHeight)",
        );
      }
      if (mask.confidence < 0.0 || mask.confidence > 1.0) {
        errors.add("Confiança inválida em '${mask.regionId}': ${mask.confidence}");
      }
    }
    return errors;
  }

  String computeApprovalSeal({bool includeDiskFileHashes = true}) {
    final buffer = StringBuffer();
    buffer.write([
      projectId,
      originalImagePath,
      imageWidth.toString(),
      imageHeight.toString(),
      version.toString(),
    ].join('|'));

    final sortedMasks = [...masks]
      ..sort((a, b) => a.regionId.compareTo(b.regionId));
    for (final mask in sortedMasks) {
      buffer.write('|');
      buffer.write([
        mask.regionId,
        mask.label,
        mask.category.name,
        mask.maskPath,
        mask.editable.toString(),
        mask.locked.toString(),
        mask.coverageFraction.toStringAsFixed(5),
      ].join('|'));
      if (includeDiskFileHashes && mask.maskPath.isNotEmpty) {
        final file = File(mask.maskPath);
        if (file.existsSync() && file.lengthSync() > 0) {
          final fileHash = sha256.convert(file.readAsBytesSync()).toString();
          buffer.write('|$fileHash');
        } else {
          buffer.write('|MISSING_FILE');
        }
      }
    }
    return sha256.convert(utf8.encode(buffer.toString())).toString();
  }

  SelectionPackage withSafeApproval({
    int? nowMillis,
    bool includeDiskFileHashes = true,
  }) {
    final ts = nowMillis ?? DateTime.now().millisecondsSinceEpoch;
    final seal = computeApprovalSeal(
      includeDiskFileHashes: includeDiskFileHashes,
    );
    return copyWith(
      approved: true,
      approvedAtMillis: ts,
      approvalSealSha256: seal,
    );
  }

  List<String> verifySafeApproval({bool requireFilesOnDisk = true}) {
    final errors = validateContract();
    if (!approved) {
      errors.add('Seleção ainda não foi aprovada manualmente pelo usuário');
      return errors;
    }
    if (approvalSealSha256.trim().isEmpty) {
      errors.add('Selo criptográfico SHA-256 de aprovação ausente');
      return errors;
    }
    if (requireFilesOnDisk) {
      for (final mask in masks) {
        final f = File(mask.maskPath);
        if (!f.existsSync() || f.lengthSync() <= 0) {
          errors.add(
            "Arquivo da máscara '${mask.label}' ausente em disco: ${mask.maskPath}",
          );
        }
      }
    }
    if (errors.isEmpty) {
      final expected = computeApprovalSeal(
        includeDiskFileHashes: requireFilesOnDisk,
      );
      if (expected != approvalSealSha256) {
        errors.add(
          'Selo de aprovação SHA-256 inválido ou máscara modificada após aprovação',
        );
      }
    }
    return errors;
  }

  String toJsonString() => jsonEncode({
        'projectId': projectId,
        'originalImagePath': originalImagePath,
        'imageWidth': imageWidth,
        'imageHeight': imageHeight,
        'exifOrientationCorrected': exifOrientationCorrected,
        'version': version,
        'approved': approved,
        'approvedAtMillis': approvedAtMillis,
        'approvalSealSha256': approvalSealSha256,
        'engineSummary': engineSummary,
        'requestedPromptSummary': requestedPromptSummary,
        'matchedRegionIds': matchedRegionIds,
        'masks': masks.map((m) => m.toJson()).toList(),
        'landmarks': landmarks.map((l) => l.toJson()).toList(),
        'confidenceByRegion': confidenceByRegion,
        'unrecognizedRegions':
            unrecognizedRegions.map((u) => u.toJson()).toList(),
        'manualEdits': manualEdits.map((e) => e.toJson()).toList(),
      });

  factory SelectionPackage.fromJsonString(String raw) {
    final root = jsonDecode(raw) as Map<String, dynamic>;
    final confRaw =
        (root['confidenceByRegion'] as Map<String, dynamic>?) ?? const {};
    return SelectionPackage(
      projectId: root['projectId'] as String? ?? '',
      originalImagePath: root['originalImagePath'] as String? ?? '',
      imageWidth: (root['imageWidth'] as num?)?.toInt() ?? 0,
      imageHeight: (root['imageHeight'] as num?)?.toInt() ?? 0,
      exifOrientationCorrected:
          root['exifOrientationCorrected'] as bool? ?? true,
      masks: ((root['masks'] as List<dynamic>?) ?? const [])
          .map((e) => RegionMask.fromJson(e as Map<String, dynamic>))
          .toList(),
      landmarks: ((root['landmarks'] as List<dynamic>?) ?? const [])
          .map((e) => LandmarkPoint.fromJson(e as Map<String, dynamic>))
          .toList(),
      confidenceByRegion: confRaw.map(
        (k, v) => MapEntry(k, (v as num?)?.toDouble() ?? 0.0),
      ),
      unrecognizedRegions:
          ((root['unrecognizedRegions'] as List<dynamic>?) ?? const [])
              .map((e) => UnrecognizedRegion.fromJson(e as Map<String, dynamic>))
              .toList(),
      manualEdits: ((root['manualEdits'] as List<dynamic>?) ?? const [])
          .map((e) => MaskEdit.fromJson(e as Map<String, dynamic>))
          .toList(),
      version: (root['version'] as num?)?.toInt() ?? 1,
      approved: root['approved'] as bool? ?? false,
      engineSummary: root['engineSummary'] as String? ?? '',
      requestedPromptSummary:
          root['requestedPromptSummary'] as String? ?? '',
      matchedRegionIds:
          ((root['matchedRegionIds'] as List<dynamic>?) ?? const [])
              .map((e) => e.toString())
              .toList(),
      approvedAtMillis: (root['approvedAtMillis'] as num?)?.toInt() ?? 0,
      approvalSealSha256: root['approvalSealSha256'] as String? ?? '',
    );
  }
}
