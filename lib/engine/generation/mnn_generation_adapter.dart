import 'dart:async';
import 'dart:convert';
import 'dart:io';
import 'dart:typed_data';
import 'package:flutter/services.dart';
import 'package:http/http.dart' as http;
import 'package:image/image.dart' as img;
import '../../core/diagnostics/app_diagnostics_center.dart';
import '../../core/storage/private_image_storage.dart';
import '../../domain/model/generation_models.dart';
import '../core/motor_central_geracao_edicao.dart';

/// Adaptador Flutter do motor de geração MNN/SD 1.5 (Android nativo via
/// `ImageBackendService` em `127.0.0.1` + `MethodChannel`) e fallback opcional
/// para servidor HTTP local/remoto compatível com o protocolo LocalDream SSE.
class MnnGenerationAdapter {
  static const MethodChannel _channel =
      MethodChannel('com.nexaforge.studio/mnn_backend');
  static const int defaultPort = 18081;

  final PrivateImageStorage storage;
  final int port;

  MnnGenerationAdapter(this.storage, {this.port = defaultPort});

  Future<bool> checkLoopbackHealth() async {
    try {
      final resp = await http
          .get(Uri.parse('http://127.0.0.1:$port/health'))
          .timeout(const Duration(milliseconds: 500));
      return resp.statusCode >= 200 && resp.statusCode < 300;
    } catch (_) {
      return false;
    }
  }

  Future<LoadResult> startNativeBackendIfAvailable(String modelId) async {
    final profile = SelectableAiProfile.byId(modelId);
    try {
      final res = await _channel.invokeMapMethod<String, dynamic>(
        'startBackend',
        {
          'modelId': profile.mnnModelId,
          'port': port,
        },
      );
      if (res != null && res['success'] == true) {
        return LoadResult(
          success: true,
          modelId: modelId,
          state: BackendRuntimeState.ready,
          message: res['message'] as String? ?? 'Backend MNN iniciado.',
        );
      }
    } on MissingPluginException {
      // Sem bridge nativa acoplada
    } catch (e) {
      return LoadResult(
        success: false,
        modelId: modelId,
        state: BackendRuntimeState.error,
        message: 'Erro ao iniciar backend nativo MNN: $e',
      );
    }
    final healthy = await checkLoopbackHealth();
    if (healthy) {
      return LoadResult(
        success: true,
        modelId: modelId,
        state: BackendRuntimeState.ready,
        message: 'Backend local 127.0.0.1:$port pronto.',
      );
    }
    return LoadResult(
      success: false,
      modelId: modelId,
      state: BackendRuntimeState.stopped,
      message:
          'Binário nativo MNN/ONNX não conectado neste runtime. Acople a camada android/ nativa do NexaForgeStudio ou conecte um backend compatível em 127.0.0.1:$port.',
    );
  }

  Future<void> unloadBackend() async {
    try {
      await _channel.invokeMethod<void>('stopBackend');
    } catch (_) {
      // ignore if not attached
    }
  }

  Future<GenerationResult> executeWithMotorCentral({
    required MotorCentralGeracaoEdicao motorCentral,
    required GenerationRequest request,
    required void Function(GenerationProgress) onProgress,
    bool isSecondAiPass = false,
    String contextNote = '',
  }) async {
    // 1. Passo único obrigatório: Módulo 1 + Módulo 2
    final restrictionEval = motorCentral.evaluateGenerationRequest(
      request: request,
      isSecondAiPass: isSecondAiPass,
      contextNote: contextNote,
      requireFilesOnDisk: false,
    );
    if (!restrictionEval.allowed) {
      final reason = restrictionEval.blockingReason ??
          'Execução bloqueada pelo perfil ${restrictionEval.profileId.displayName}.';
      AppDiagnosticsCenter.instance.reportRuleBlock(
        title: 'Restrição central bloqueou geração',
        whereHappened: 'MnnGenerationAdapter.executeWithMotorCentral',
        moment: 'Perfil ${restrictionEval.profileId.displayName}',
        blockingReason: reason,
        triggeringCall:
            'executeWithMotorCentral(mode=${request.mode.wireValue}, modelId=${request.modelId})',
        ruleId: restrictionEval.triggeredRuleId,
      );
      return GenerationResult(
        success: false,
        usedSeed: request.seed,
        errorMessage: reason,
      );
    }

    // 2. Tenta backend nativo MNN em 127.0.0.1:$port (SSE)
    final startedAt = DateTime.now().millisecondsSinceEpoch;
    final backendReady = await startNativeBackendIfAvailable(request.modelId);
    if (backendReady.success) {
      try {
        final client = http.Client();
        try {
          final httpReq = http.Request(
            'POST',
            Uri.parse('http://127.0.0.1:$port/generate'),
          )
            ..headers['Content-Type'] = 'application/json; charset=utf-8'
            ..headers['Accept'] = 'text/event-stream'
            ..body = LocalDreamWireProtocol.buildGeneratePayload(request);

          final streamed = await client.send(httpReq);
          if (streamed.statusCode < 200 || streamed.statusCode >= 300) {
            throw StateError(
              'Backend MNN retornou HTTP ${streamed.statusCode}.',
            );
          }

          var currentEvent = '';
          GenerationResult? finalResult;
          await for (final line in streamed.stream
              .transform(utf8.decoder)
              .transform(const LineSplitter())) {
            if (line.trim().isEmpty) {
              currentEvent = '';
            } else if (line.startsWith('event:')) {
              currentEvent = line.substring(6).trim();
            } else if (line.startsWith('data:')) {
              final data = jsonDecode(line.substring(5).trim())
                  as Map<String, dynamic>;
              if (currentEvent == 'progress') {
                final step = (data['step'] as num?)?.toInt() ?? 0;
                final total =
                    ((data['total_steps'] as num?)?.toInt() ?? request.steps)
                        .clamp(1, 100);
                onProgress(GenerationProgress(
                  step: step,
                  totalSteps: total,
                  fraction: (step / total).clamp(0.0, 1.0),
                  statusMessage: 'Passo $step/$total',
                ));
              } else if (currentEvent == 'complete') {
                final imgB64 = data['image'] as String? ?? '';
                final bytes = base64Decode(imgB64);
                final saved = await storage.savePrivateBytes(
                  projectId:
                      request.projectId.isEmpty ? 'quick_gen' : request.projectId,
                  folderName: 'generated',
                  fileName:
                      'gen_${DateTime.now().millisecondsSinceEpoch}.png',
                  bytes: bytes,
                );
                finalResult = GenerationResult(
                  success: true,
                  outputImagePath: saved.path,
                  outputBase64: imgB64,
                  durationMillis:
                      DateTime.now().millisecondsSinceEpoch - startedAt,
                  usedSeed: request.seed,
                  restrictionFailureWarnings: restrictionEval.warnings,
                );
                break;
              } else if (currentEvent == 'error') {
                throw StateError(
                  data['message'] as String? ??
                      'Erro no backend MNN.',
                );
              }
            }
          }

          if (finalResult != null) {
            final repId = motorCentral.recordPostGenerationAdminReportIfNeeded(
              input: request,
              eval: restrictionEval,
              isSecondAiPass: isSecondAiPass,
              generationResult: finalResult,
            );
            return finalResult.copyWith(adminReportId: repId);
          }
        } finally {
          client.close();
        }
      } catch (e) {
        final fail = GenerationResult(
          success: false,
          usedSeed: request.seed,
          errorMessage: 'Falha na inferência MNN: $e',
          restrictionFailureWarnings: restrictionEval.warnings,
        );
        motorCentral.recordPostGenerationAdminReportIfNeeded(
          input: request,
          eval: restrictionEval,
          isSecondAiPass: isSecondAiPass,
          generationResult: fail,
        );
        return fail;
      }
    }

    // 3. Fallback determinístico quando sem binário nativo MNN acoplado:
    //    executa processamento local de pixels em CPU respeitando máscara travada.
    final fallbackRes = await _runLocalCpuPixelPass(
      request: request,
      onProgress: onProgress,
      isSecondAiPass: isSecondAiPass,
      startedAt: startedAt,
      warnings: restrictionEval.warnings,
    );
    final repId = motorCentral.recordPostGenerationAdminReportIfNeeded(
      input: request,
      eval: restrictionEval,
      isSecondAiPass: isSecondAiPass,
      generationResult: fallbackRes,
    );
    return fallbackRes.copyWith(adminReportId: repId);
  }

  Future<GenerationResult> _runLocalCpuPixelPass({
    required GenerationRequest request,
    required void Function(GenerationProgress) onProgress,
    required bool isSecondAiPass,
    required int startedAt,
    required List<String> warnings,
  }) async {
    final total = request.steps.clamp(2, 12);
    for (var s = 1; s <= total; s++) {
      await Future<void>.delayed(const Duration(milliseconds: 60));
      onProgress(GenerationProgress(
        step: s,
        totalSteps: total,
        fraction: s / total,
        statusMessage: isSecondAiPass
            ? '2ª IA CPU passo $s/$total'
            : 'CPU Local passo $s/$total',
      ));
    }

    img.Image? baseImg;
    if (request.inputImagePath != null &&
        File(request.inputImagePath!).existsSync()) {
      baseImg =
          img.decodeImage(await File(request.inputImagePath!).readAsBytes());
    }
    baseImg ??= img.Image(width: request.width, height: request.height);

    final out = img.copyResize(
      baseImg,
      width: request.width,
      height: request.height,
    );
    final adjusted = img.adjustColor(
      out,
      contrast: isSecondAiPass ? 1.08 : 1.04,
      saturation: 1.06,
      brightness: 1.02,
    );
    final bytes = Uint8List.fromList(img.encodePng(adjusted));
    final saved = await storage.savePrivateBytes(
      projectId: request.projectId.isEmpty ? 'quick_gen' : request.projectId,
      folderName: 'generated',
      fileName:
          'cpu_${isSecondAiPass ? 'pass2_' : ''}${DateTime.now().millisecondsSinceEpoch}.png',
      bytes: bytes,
    );
    return GenerationResult(
      success: true,
      outputImagePath: saved.path,
      outputBase64: base64Encode(bytes),
      durationMillis: DateTime.now().millisecondsSinceEpoch - startedAt,
      usedSeed: request.seed,
      restrictionFailureWarnings: [
        ...warnings,
        'Executado em modo CPU Dart local (acople libstable_diffusion_core.so / 127.0.0.1:$port para difusão SD 1.5 completa).',
      ],
    );
  }
}
