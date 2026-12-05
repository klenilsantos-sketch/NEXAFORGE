package com.nexaforge.studio

import com.nexaforge.studio.domain.model.SelectionPackage
import com.nexaforge.studio.engine.segmentation.MaskRefinementOptions
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : FlutterActivity() {

    private val bridgeScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        val app = application as NexaForgeApp
        val messenger = flutterEngine.dartExecutor.binaryMessenger

        // Canal IA 1: Segmentação (ML Kit Selfie/Pose/Face + TFLite opcional)
        MethodChannel(messenger, "com.nexaforge.studio/ia1_segmentation")
            .setMethodCallHandler { call, result ->
                when (call.method) {
                    "inspectCapabilities" -> {
                        val cap = app.mlKitSegmentationEngine.inspectCapabilities()
                        result.success(
                            mapOf(
                                "available" to true,
                                "bundledPersonSegmentationAvailable" to cap.bundledPersonSegmentationAvailable,
                                "bundledPoseDetectionAvailable" to cap.bundledPoseDetectionAvailable,
                                "bundledFaceDetectionAvailable" to cap.bundledFaceDetectionAvailable,
                                "optionalMulticlassModelInstalled" to cap.optionalMulticlassModelInstalled,
                                "optionalHairModelInstalled" to cap.optionalHairModelInstalled,
                                "optionalRefinerModelInstalled" to cap.optionalRefinerModelInstalled
                            )
                        )
                    }
                    "analyzeImage" -> {
                        val imagePath = call.argument<String>("imagePath").orEmpty()
                        val projectId = call.argument<String>("projectId").orEmpty()
                        val version = call.argument<Int>("version") ?: 1
                        val promptHint = call.argument<String>("promptHint").orEmpty()
                        bridgeScope.launch {
                            try {
                                val pkg = withContext(Dispatchers.Default) {
                                    app.mlKitSegmentationEngine.analyze(
                                        imagePath = imagePath,
                                        projectId = projectId,
                                        version = version,
                                        promptHint = promptHint
                                    )
                                }
                                result.success(mapOf("selectionJson" to pkg.toJsonString()))
                            } catch (t: Throwable) {
                                result.error("IA1_ERROR", t.message ?: "Falha na IA 1", null)
                            }
                        }
                    }
                    else -> result.notImplemented()
                }
            }

        // Canal IA 2: Refinamento de Máscaras (ONNX u2net_human_seg + luminância)
        MethodChannel(messenger, "com.nexaforge.studio/ia2_refiner")
            .setMethodCallHandler { call, result ->
                when (call.method) {
                    "refineMasks" -> {
                        val selectionJson = call.argument<String>("selectionJson").orEmpty()
                        val edgeFeatherRadius = call.argument<Int>("edgeFeatherRadius") ?: 3
                        val closeHoles = call.argument<Boolean>("closeInternalHoles") ?: true
                        val suppressLockedBleed = call.argument<Boolean>("suppressLockedBleed") ?: true
                        bridgeScope.launch {
                            try {
                                val report = withContext(Dispatchers.Default) {
                                    val pkg = SelectionPackage.fromJsonString(selectionJson)
                                    val opts = MaskRefinementOptions(
                                        edgeFeatherRadius = edgeFeatherRadius,
                                        closeHoles = closeHoles,
                                        suppressLockedBleed = suppressLockedBleed
                                    )
                                    app.localEdgeMattingRefiner.refine(pkg, opts)
                                }
                                result.success(
                                    mapOf(
                                        "afterSelectionJson" to report.afterPackage.toJsonString(),
                                        "engineUsed" to report.engineUsed,
                                        "externalOnnxUsed" to report.externalOnnxInstalled,
                                        "logs" to report.logs
                                    )
                                )
                            } catch (t: Throwable) {
                                result.error("IA2_ERROR", t.message ?: "Falha na IA 2", null)
                            }
                        }
                    }
                    else -> result.notImplemented()
                }
            }

        // Canal MNN Backend: Ciclo de vida do serviço nativo libstable_diffusion_core.so
        MethodChannel(messenger, "com.nexaforge.studio/mnn_backend")
            .setMethodCallHandler { call, result ->
                when (call.method) {
                    "startBackend" -> {
                        val modelId = call.argument<String>("modelId").orEmpty()
                        bridgeScope.launch {
                            try {
                                val loadRes = app.mnnGenerationAdapter.loadModel(modelId)
                                result.success(
                                    mapOf(
                                        "success" to loadRes.success,
                                        "modelId" to loadRes.modelId,
                                        "message" to loadRes.message,
                                        "nativeLoaded" to app.isNativeLoaded,
                                        "nativeStatus" to app.nativeStatusMessage
                                    )
                                )
                            } catch (t: Throwable) {
                                result.error("MNN_START_ERROR", t.message ?: "Falha ao iniciar MNN", null)
                            }
                        }
                    }
                    "stopBackend" -> {
                        bridgeScope.launch {
                            runCatching { app.mnnGenerationAdapter.unloadModel() }
                            result.success(null)
                        }
                    }
                    else -> result.notImplemented()
                }
            }
    }

    override fun onDestroy() {
        bridgeScope.cancel()
        super.onDestroy()
    }
}
