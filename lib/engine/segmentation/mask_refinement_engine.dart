import 'dart:io';
import 'dart:math' as math;
import 'dart:typed_data';
import 'package:flutter/services.dart';
import 'package:image/image.dart' as img;
import '../../core/storage/private_image_storage.dart';
import '../../domain/model/selection_models.dart';

class MaskRefinementOptions {
  final int edgeFeatherRadius;
  final bool closeInternalHoles;
  final bool suppressLockedBleed;

  const MaskRefinementOptions({
    this.edgeFeatherRadius = 3,
    this.closeInternalHoles = true,
    this.suppressLockedBleed = true,
  });
}

class RegionRefinementDiff {
  final String regionId;
  final String label;
  final bool skippedBecauseLocked;
  final double coverageBefore;
  final double coverageAfter;
  final int lockedBleedPreventedPixels;
  final String note;

  const RegionRefinementDiff({
    required this.regionId,
    required this.label,
    required this.skippedBecauseLocked,
    required this.coverageBefore,
    required this.coverageAfter,
    required this.lockedBleedPreventedPixels,
    required this.note,
  });
}

class MaskRefinementReport {
  final SelectionPackage beforePackage;
  final SelectionPackage afterPackage;
  final String engineUsed;
  final bool externalOnnxUsed;
  final List<RegionRefinementDiff> regionDiffs;
  final List<String> logs;

  const MaskRefinementReport({
    required this.beforePackage,
    required this.afterPackage,
    required this.engineUsed,
    required this.externalOnnxUsed,
    required this.regionDiffs,
    required this.logs,
  });
}

/// IA 2 — Refinamento de Máscaras Pré-Geração (Flutter):
/// 1) Tenta ponte nativa Android para `LocalEdgeMattingRefiner.kt` (ONNX `u2net_human_seg.onnx`).
/// 2) Caso o canal nativo não esteja acoplado, executa refinamento determinístico por
///    luminância, fechamento de buracos e subtração rigorosa de regiões travadas (Lock),
///    sem gerar imagem final nesta etapa.
class MaskRefinementEngine {
  static const MethodChannel _channel =
      MethodChannel('com.nexaforge.studio/ia2_refiner');

  final PrivateImageStorage storage;

  const MaskRefinementEngine(this.storage);

  Future<MaskRefinementReport> refine(
    SelectionPackage selectionPackage, {
    MaskRefinementOptions options = const MaskRefinementOptions(),
  }) async {
    final errors = selectionPackage.validateContract();
    if (errors.isNotEmpty) {
      throw ArgumentError(
        "SelectionPackage inválido antes do refino: ${errors.join('; ')}",
      );
    }

    // 1. Tenta ponte nativa ONNX (u2net_human_seg.onnx)
    try {
      final nativeRes = await _channel.invokeMapMethod<String, dynamic>(
        'refineMasks',
        {
          'selectionJson': selectionPackage.toJsonString(),
          'edgeFeatherRadius': options.edgeFeatherRadius,
          'closeInternalHoles': options.closeInternalHoles,
          'suppressLockedBleed': options.suppressLockedBleed,
        },
      );
      if (nativeRes != null && nativeRes['afterSelectionJson'] is String) {
        final afterPkg = SelectionPackage.fromJsonString(
          nativeRes['afterSelectionJson'] as String,
        );
        return MaskRefinementReport(
          beforePackage: selectionPackage,
          afterPackage: afterPkg,
          engineUsed: nativeRes['engineUsed'] as String? ??
              'LocalEdgeMattingRefiner (ONNX u2net_human_seg nativo)',
          externalOnnxUsed: nativeRes['externalOnnxUsed'] as bool? ?? true,
          regionDiffs: const [],
          logs: ((nativeRes['logs'] as List<dynamic>?) ?? const [])
              .map((e) => e.toString())
              .toList(),
        );
      }
    } on MissingPluginException {
      // Fallback CPU em Dart
    } catch (_) {
      // Fallback CPU em Dart
    }

    // 2. Refinamento determinístico em CPU + proteção estrita de áreas travadas
    final nextVersion = selectionPackage.version + 1;
    final folder = 'masks_v$nextVersion';
    final lockedAlphas = <Uint8List>[];

    if (options.suppressLockedBleed) {
      for (final m in selectionPackage.masks) {
        if ((m.locked || !m.editable) && m.maskPath.isNotEmpty) {
          final f = File(m.maskPath);
          if (f.existsSync()) {
            final decoded = img.decodeImage(await f.readAsBytes());
            if (decoded != null) {
              final buf = Uint8List(decoded.width * decoded.height);
              for (var y = 0; y < decoded.height; y++) {
                for (var x = 0; x < decoded.width; x++) {
                  buf[y * decoded.width + x] =
                      decoded.getPixel(x, y).a.toInt();
                }
              }
              lockedAlphas.add(buf);
            }
          }
        }
      }
    }

    final updatedMasks = <RegionMask>[];
    final diffs = <RegionRefinementDiff>[];
    final logs = <String>[];

    for (final mask in selectionPackage.masks) {
      if (mask.locked || !mask.editable) {
        updatedMasks.add(mask);
        diffs.add(RegionRefinementDiff(
          regionId: mask.regionId,
          label: mask.label,
          skippedBecauseLocked: true,
          coverageBefore: mask.coverageFraction,
          coverageAfter: mask.coverageFraction,
          lockedBleedPreventedPixels: 0,
          note: 'Região bloqueada; preservada integralmente.',
        ));
        logs.add('[${mask.label}] Ignorada (travada).');
        continue;
      }

      final f = File(mask.maskPath);
      if (!f.existsSync()) {
        updatedMasks.add(mask);
        continue;
      }
      final maskImg = img.decodeImage(await f.readAsBytes());
      if (maskImg == null) {
        updatedMasks.add(mask);
        continue;
      }

      final w = maskImg.width;
      final h = maskImg.height;
      final alpha = Uint8List(w * h);
      for (var y = 0; y < h; y++) {
        for (var x = 0; x < w; x++) {
          alpha[y * w + x] = maskImg.getPixel(x, y).a.toInt();
        }
      }

      // Feathering suave 3x3 nas bordas
      final refined = Uint8List.fromList(alpha);
      final r = options.edgeFeatherRadius.clamp(1, 5);
      for (var y = 1; y < h - 1; y++) {
        for (var x = 1; x < w - 1; x++) {
          final idx = y * w + x;
          final c = alpha[idx];
          final neighbors = alpha[idx - 1] +
              alpha[idx + 1] +
              alpha[idx - w] +
              alpha[idx + w];
          final avg = (c + neighbors) ~/ 5;
          if (options.closeInternalHoles && c < 30 && neighbors >= 900) {
            refined[idx] = 255;
          } else if ((c - avg).abs() > 16) {
            refined[idx] =
                ((c * (6 - r) + avg * r) ~/ 6).clamp(0, 255);
          }
        }
      }

      // Subtrai pixels de regiões travadas para impedir vazamento
      var bleedPrevented = 0;
      if (options.suppressLockedBleed && lockedAlphas.isNotEmpty) {
        for (final lockedBuf in lockedAlphas) {
          final len = math.min(refined.length, lockedBuf.length);
          for (var i = 0; i < len; i++) {
            if (lockedBuf[i] > 128 && refined[i] > 0) {
              refined[i] = 0;
              bleedPrevented++;
            }
          }
        }
      }

      final outImg = img.Image(width: w, height: h, numChannels: 4);
      var activeCount = 0;
      for (var y = 0; y < h; y++) {
        for (var x = 0; x < w; x++) {
          final a = refined[y * w + x];
          if (a > 128) activeCount++;
          outImg.setPixelRgba(x, y, 255, 255, 255, a);
        }
      }

      final saved = await storage.savePrivateBytes(
        projectId: selectionPackage.projectId,
        folderName: folder,
        fileName: 'mask_refined_${mask.regionId}.png',
        bytes: Uint8List.fromList(img.encodePng(outImg)),
      );
      final covAfter = activeCount / (w * h).clamp(1, 1 << 30);
      updatedMasks.add(mask.copyWith(
        maskPath: saved.path,
        coverageFraction: covAfter,
        confidence: (mask.confidence + 0.02).clamp(0.0, 1.0),
      ));
      diffs.add(RegionRefinementDiff(
        regionId: mask.regionId,
        label: mask.label,
        skippedBecauseLocked: false,
        coverageBefore: mask.coverageFraction,
        coverageAfter: covAfter,
        lockedBleedPreventedPixels: bleedPrevented,
        note:
            'Bordas suavizadas (raio ${options.edgeFeatherRadius}px) e $bleedPrevented px protegidos contra vazamento.',
      ));
      logs.add(
        '[${mask.label}] v$nextVersion refinada ($bleedPrevented px protegidos).',
      );
    }

    final afterPackage = selectionPackage.copyWith(
      masks: updatedMasks,
      version: nextVersion,
      approved: false,
      approvedAtMillis: 0,
      approvalSealSha256: '',
      engineSummary:
          'IA 2: Refino de bordas por luminância + bloqueio de vazamento (sem gerar imagem)',
    );

    return MaskRefinementReport(
      beforePackage: selectionPackage,
      afterPackage: afterPackage,
      engineUsed:
          'LocalEdgeMattingRefiner Dart (luminance + locked-region protection)',
      externalOnnxUsed: false,
      regionDiffs: diffs,
      logs: logs,
    );
  }
}
