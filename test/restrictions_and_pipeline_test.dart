import 'package:flutter_test/flutter_test.dart';
import 'package:nexaforge_studio/domain/model/generation_models.dart';
import 'package:nexaforge_studio/domain/model/selection_models.dart';
import 'package:nexaforge_studio/engine/core/motor_central_geracao_edicao.dart';
import 'package:nexaforge_studio/prompt/prompt_weight_editor.dart';

void main() {
  group('Módulo 1 & Módulo 2 & MotorCentralGeracaoEdicao', () {
    test('Motor Central bloqueia termo proibido no perfil Familiar', () {
      final motor = MotorCentralGeracaoEdicao();
      final res = motor.evaluateGenerationRequest(
        request: const GenerationRequest(
          projectId: 'p1',
          promptPositive: 'portrait nsfw photo',
          steps: 10,
          cfg: 7.0,
        ),
      );
      expect(res.allowed, isFalse);
      expect(res.blockingReason, isNotNull);
    });

    test('Selo SHA-256 detecta alteração não aprovada em SelectionPackage', () {
      final pkg = const SelectionPackage(
        projectId: 'p1',
        originalImagePath: '/tmp/fake.png',
        imageWidth: 256,
        imageHeight: 256,
        exifOrientationCorrected: true,
        masks: [
          RegionMask(
            regionId: 'region_face',
            label: 'Rosto',
            category: RegionCategory.face,
            maskPath: '',
            width: 256,
            height: 256,
            confidence: 0.9,
            coverageFraction: 0.12,
            locked: true,
          ),
        ],
        landmarks: [],
        confidenceByRegion: {'region_face': 0.9},
        unrecognizedRegions: [],
        manualEdits: [],
        version: 1,
        approved: false,
        engineSummary: 'IA 1',
      ).withSafeApproval(includeDiskFileHashes: false);

      expect(pkg.verifySafeApproval(requireFilesOnDisk: false), isEmpty);

      final tampered = pkg.copyWith(version: 2);
      expect(
        tampered.verifySafeApproval(requireFilesOnDisk: false),
        isNotEmpty,
      );
    });

    test('PromptWeightEditor aplica e extrai pesos 0.1..2.0', () {
      const prompt = 'portrait, natural light';
      final segments = PromptWeightEditor.listCommaSegments(prompt);
      expect(segments.length, 2);

      final updated = PromptWeightEditor.applyWeightToSelection(
        prompt,
        segments.first,
        1.3,
      );
      expect(updated, '(portrait:1.3), natural light');
      expect(PromptWeightEditor.formatWeightsSummary(updated), 'portrait:1.3');
    });

    test('6 IAs registradas estão disponíveis em SelectableAiProfile', () {
      expect(SelectableAiProfile.registeredSixAis.length, 6);
    });
  });
}
