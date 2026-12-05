package com.nexaforge.studio.domain.model

import org.json.JSONObject
import java.util.Locale

enum class BackendRuntimeState(val displayName: String) {
    STOPPED("Parado"),
    STARTING("Iniciando"),
    READY("Pronto"),
    GENERATING("Gerando"),
    ERROR("Erro")
}

enum class GenerationMode(val wireValue: String) {
    TXT2IMG("txt2img"),
    IMG2IMG("img2img"),
    INPAINT("inpaint")
}

enum class GenerationWireFormat(val wireValue: String) {
    RAW("raw"),
    JPEG("jpeg"),
    PNG("png")
}

enum class SelectableAiCategory {
    REALISTIC,
    THREE_D_CGI,
    EXISTING
}

data class SelectableAiProfile(
    val id: String,
    val name: String,
    val definition: String,
    val category: SelectableAiCategory,
    val shortDescription: String,
    val mnnModelId: String,
    val styleTriggerTokens: String,
    val recommendedSteps: Int,
    val recommendedCfg: Float,
    val recommendedScheduler: String,
    val hasBuiltInSafetyChecker: Boolean = false
) {
    companion object {
        val REGISTERED_SIX_AIS: List<SelectableAiProfile> = listOf(
            SelectableAiProfile(
                id = "epicrealism_cpu",
                name = "epiCRealism Photo",
                definition = "Imagem Realista",
                category = SelectableAiCategory.REALISTIC,
                shortDescription = "Geração e edição fotorrealista cinematográfica em CPU, preservando iluminação natural e tecidos.",
                mnnModelId = "absoluterealitycpu",
                styleTriggerTokens = "raw photo, photorealistic, natural skin pores, studio daylight",
                recommendedSteps = 8,
                recommendedCfg = 6.5f,
                recommendedScheduler = "dpm"
            ),
            SelectableAiProfile(
                id = "realistic_vision_cpu",
                name = "Realistic Vision Hyper",
                definition = "Imagem Realista",
                category = SelectableAiCategory.REALISTIC,
                shortDescription = "Retratos humanos realistas em CPU mantendo traços faciais, estrutura e transições de idade.",
                mnnModelId = "chilloutmixcpu",
                styleTriggerTokens = "photorealistic portrait, realistic human anatomy, natural facial traits",
                recommendedSteps = 6,
                recommendedCfg = 2.0f,
                recommendedScheduler = "euler"
            ),
            SelectableAiProfile(
                id = "modi_3d_cpu",
                name = "Mo-Di Diffusion 3D",
                definition = "Imagem 3D (Animação CGI)",
                category = SelectableAiCategory.THREE_D_CGI,
                shortDescription = "Cria e transforma fotos em imagens 3D estilo filme de animação CGI com luz volumétrica.",
                mnnModelId = "qteamixcpu",
                styleTriggerTokens = "modern disney style, 3d cgi animated movie still, volumetric lighting",
                recommendedSteps = 8,
                recommendedCfg = 7.0f,
                recommendedScheduler = "dpm"
            ),
            SelectableAiProfile(
                id = "redshift_3d_cpu",
                name = "Redshift 3D Render",
                definition = "Imagem 3D (Render PBR)",
                category = SelectableAiCategory.THREE_D_CGI,
                shortDescription = "Produz imagens 3D CGI estilo Octane/Redshift com materiais PBR e profundidade tridimensional.",
                mnnModelId = "cuteyukimixcpu",
                styleTriggerTokens = "redshift style, 3d cgi render, octane render, pbr materials",
                recommendedSteps = 8,
                recommendedCfg = 7.0f,
                recommendedScheduler = "dpm"
            ),
            SelectableAiProfile(
                id = "lama_inpaint",
                name = "LaMa Inpaint Neural",
                definition = "Remoção & Reconstrução",
                category = SelectableAiCategory.EXISTING,
                shortDescription = "Especializada em remover objetos indesejados reconstruindo fundo, roupas e mãos.",
                mnnModelId = "anythingv5cpu",
                styleTriggerTokens = "",
                recommendedSteps = 6,
                recommendedCfg = 5.5f,
                recommendedScheduler = "lcm"
            ),
            SelectableAiProfile(
                id = "lcm_tiny_sd",
                name = "LCM-Tiny-SD CPU",
                definition = "Difusão Base Rápida",
                category = SelectableAiCategory.EXISTING,
                shortDescription = "Motor leve de difusão em CPU ideal para variações rápidas e edições com mínimo uso de RAM.",
                mnnModelId = "anythingv5cpu",
                styleTriggerTokens = "",
                recommendedSteps = 6,
                recommendedCfg = 6.5f,
                recommendedScheduler = "lcm"
            )
        )
    }
}

enum class QualityProfileId(val displayName: String) {
    LEVE_CPU("Leve CPU (256×256)"),
    EQUILIBRADO_CPU("Equilibrado CPU (384×384)"),
    LIMITE_CPU("Máximo CPU (512×512)")
}

data class QualityProfilePreset(
    val id: QualityProfileId,
    val width: Int,
    val height: Int,
    val steps: Int,
    val cfg: Float,
    val scheduler: String,
    val honestyNotice: String
)

data class MeasuredProfileBenchmark(
    val profileKey: String,
    val durationMillis: Long,
    val availableRamMbBefore: Long?,
    val availableRamMbAfter: Long?,
    val recordedAtMillis: Long
)

data class BackendParameterLimits(
    val backendName: String,
    val supportedModes: List<GenerationMode>,
    val supportedSchedulers: List<String>,
    val minWidth: Int = 128,
    val maxWidth: Int = 512,
    val minHeight: Int = 128,
    val maxHeight: Int = 512,
    val dimensionMultiple: Int = 8,
    val minSteps: Int = 4,
    val maxSteps: Int = 25,
    val minCfg: Float = 1.0f,
    val maxCfg: Float = 15.0f,
    val minDenoise: Float = 0.10f,
    val maxDenoise: Float = 0.95f,
    val minBatch: Int = 1,
    val maxBatch: Int = 10
) {
    fun validateAgainstBackend(request: GenerationRequest): String? {
        if (request.mode !in supportedModes) {
            return "Modo '${request.mode.wireValue}' não é suportado pelo backend ativo ($backendName)."
        }
        if (request.scheduler !in supportedSchedulers) {
            return "Scheduler '${request.scheduler}' não suportado pelo backend (aceitos: ${supportedSchedulers.joinToString(", ")})."
        }
        if (request.width !in minWidth..maxWidth || request.height !in minHeight..maxHeight) {
            return "Resolução ${request.width}x${request.height} fora dos limites do backend (${minWidth}–${maxWidth} × ${minHeight}–${maxHeight})."
        }
        if (request.width % dimensionMultiple != 0 || request.height % dimensionMultiple != 0) {
            return "Largura e altura precisam ser múltiplos de $dimensionMultiple (${request.width}x${request.height})."
        }
        if (request.steps !in minSteps..maxSteps) {
            return "Steps (${request.steps}) fora da faixa suportada pelo backend ($minSteps..$maxSteps)."
        }
        if (request.cfg !in minCfg..maxCfg) {
            return "CFG (${request.cfg}) fora da faixa suportada pelo backend ($minCfg..$maxCfg)."
        }
        if (request.mode != GenerationMode.TXT2IMG && request.denoiseStrength !in minDenoise..maxDenoise) {
            return "Denoise (${request.denoiseStrength}) fora da faixa suportada ($minDenoise..$maxDenoise)."
        }
        if (request.batchCount !in minBatch..maxBatch) {
            return "Batch (${request.batchCount}) fora do limite ($minBatch..$maxBatch)."
        }
        return request.validate(maxCpuEdgePx = minOf(maxWidth, maxHeight))
    }

    companion object {
        val DEFAULT_PROFILES: List<QualityProfilePreset> = listOf(
            QualityProfilePreset(
                id = QualityProfileId.LEVE_CPU,
                width = 256,
                height = 256,
                steps = 8,
                cfg = 6.5f,
                scheduler = "dpm",
                honestyNotice = "Ponto de partida seguro para 4 GB RAM. Tempo depende de medição real no aparelho."
            ),
            QualityProfilePreset(
                id = QualityProfileId.EQUILIBRADO_CPU,
                width = 384,
                height = 384,
                steps = 12,
                cfg = 7.0f,
                scheduler = "dpm",
                honestyNotice = "Perfil intermediário. Acompanhe memória livre e aquecimento durante o teste."
            ),
            QualityProfilePreset(
                id = QualityProfileId.LIMITE_CPU,
                width = 512,
                height = 512,
                steps = 18,
                cfg = 7.5f,
                scheduler = "dpm_karras",
                honestyNotice = "Teto máximo CPU (512×512). Não promete velocidade ou estabilidade sem benchmark no Galaxy A17."
            )
        )

        fun fromCapabilities(capabilities: EngineCapabilities): BackendParameterLimits {
            return BackendParameterLimits(
                backendName = capabilities.backendName,
                supportedModes = capabilities.supportedModes,
                supportedSchedulers = capabilities.supportedSchedulers,
                minWidth = 128,
                maxWidth = capabilities.maxWidth.coerceIn(128, 512),
                minHeight = 128,
                maxHeight = capabilities.maxHeight.coerceIn(128, 512),
                dimensionMultiple = 8,
                minSteps = 4,
                maxSteps = if (capabilities.cpuOnly) 25 else 50,
                minCfg = 1.0f,
                maxCfg = 15.0f
            )
        }
    }
}

data class EngineCapabilities(
    val backendName: String,
    val supportedModes: List<GenerationMode>,
    val supportedSchedulers: List<String>,
    val maxWidth: Int,
    val maxHeight: Int,
    val cpuOnly: Boolean,
    val nativeExecutablePresent: Boolean,
    val tokenizerAssetPresent: Boolean,
    val installedModelIds: List<String>,
    val missingRequirements: List<String>,
    val supportsImg2Img: Boolean = false,
    val missingImg2ImgRequirements: List<String> = emptyList()
) {
    val canGenerateNow: Boolean
        get() = nativeExecutablePresent && tokenizerAssetPresent && installedModelIds.isNotEmpty()

    val canRunImg2ImgOrInpaintNow: Boolean
        get() = canGenerateNow && supportsImg2Img
}

data class PreservedVsEditedComparison(
    val preservedPixelCount: Int,
    val editedPixelCount: Int,
    val meanPreservedDelta: Float,
    val meanEditedDelta: Float,
    val preservationScorePercent: Float
)

data class LoadResult(
    val success: Boolean,
    val modelId: String,
    val state: BackendRuntimeState,
    val message: String
)

data class GenerationProgress(
    val step: Int,
    val totalSteps: Int,
    val fraction: Float,
    val statusMessage: String,
    val previewImagePath: String? = null
)

data class GenerationRequest(
    val projectId: String = "",
    val modelId: String = DEFAULT_SD15_MODEL_ID,
    val mode: GenerationMode = GenerationMode.TXT2IMG,
    val promptPositive: String,
    val promptNegative: String = "",
    val weightedSegments: List<String> = emptyList(),
    val inputImagePath: String? = null,
    val inputImageBase64: String = "",
    val maskBase64: String = "",
    val selection: SelectionPackage? = null,
    val width: Int = 384,
    val height: Int = 384,
    val steps: Int = 12,
    val cfg: Float = 7.0f,
    val seed: Long = 42L,
    val scheduler: String = "dpm",
    val denoiseStrength: Float = 0.6f,
    val batchCount: Int = 1,
    val previewFormat: GenerationWireFormat = GenerationWireFormat.JPEG,
    val outputFormat: GenerationWireFormat = GenerationWireFormat.PNG,
    val useOpenCl: Boolean = false
) {
    fun validate(maxCpuEdgePx: Int = 512): String? {
        if (promptPositive.isBlank()) return "O prompt positivo não pode ficar vazio."
        if (steps !in 1..50) return "Steps deve ficar entre 1 e 50 (atual: $steps)."
        if (cfg !in 1f..20f) return "CFG deve ficar entre 1.0 e 20.0 (atual: $cfg)."
        if (width <= 0 || height <= 0) return "Resolução inválida (${width}x${height})."
        if (width % 8 != 0 || height % 8 != 0) {
            return "Largura e altura precisam ser múltiplos de 8 (${width}x${height})."
        }
        if (width > maxCpuEdgePx || height > maxCpuEdgePx) {
            return "Perfil CPU seguro limitado a ${maxCpuEdgePx}x${maxCpuEdgePx} (solicitado ${width}x${height})."
        }
        if (batchCount !in 1..10) return "Batch deve ficar entre 1 e 10."
        if (mode != GenerationMode.TXT2IMG && inputImageBase64.isBlank()) {
            return "Modo ${mode.wireValue} exige imagem base codificada."
        }
        if (mode == GenerationMode.INPAINT && maskBase64.isBlank()) {
            return "Modo inpaint exige máscara codificada."
        }
        return null
    }

    companion object {
        const val DEFAULT_SD15_MODEL_ID = "sd15-cpu-default"
    }
}

data class GenerationResult(
    val success: Boolean,
    val outputImagePath: String? = null,
    val durationMillis: Long = 0L,
    val usedSeed: Long = 42L,
    val errorMessage: String? = null,
    val adminReportId: String? = null,
    val restrictionFailureWarnings: List<String> = emptyList()
)

sealed class SseEventParsed {
    data class Progress(
        val step: Int,
        val totalSteps: Int,
        val fraction: Float,
        val previewBase64: String?
    ) : SseEventParsed()

    data class Complete(
        val imageBase64: String,
        val format: String,
        val durationMillis: Long,
        val width: Int,
        val height: Int
    ) : SseEventParsed()

    data class Error(val message: String) : SseEventParsed()
}

/**
 * Protocolo JSON/SSE compatível com Local Dream e MagicWX (127.0.0.1).
 * Mantém serialização pura e determinística sem depender de contexto Android.
 */
object LocalDreamWireProtocol {

    val SUPPORTED_SCHEDULERS = listOf(
        "dpm",
        "dpm_karras",
        "euler",
        "euler_a",
        "lcm"
    )

    fun buildGeneratePayload(request: GenerationRequest): String {
        val json = JSONObject()
        json.put("prompt", request.promptPositive.trim())
        json.put("negative_prompt", request.promptNegative.trim())
        json.put("steps", request.steps)
        json.put("cfg", String.format(Locale.US, "%.2f", request.cfg).toDouble())
        json.put("seed", request.seed)
        json.put("width", request.width)
        json.put("height", request.height)
        json.put("scheduler", request.scheduler)
        json.put("denoise_strength", String.format(Locale.US, "%.2f", request.denoiseStrength).toDouble())
        json.put("show_diffusion_process", false)
        json.put("show_diffusion_stride", 1)
        json.put("preview_format", request.previewFormat.wireValue)
        json.put("output_format", request.outputFormat.wireValue)
        json.put("use_opencl", request.useOpenCl)
        if (request.inputImageBase64.isNotBlank()) {
            json.put("image", request.inputImageBase64)
        }
        if (request.maskBase64.isNotBlank()) {
            json.put("mask", request.maskBase64)
        }
        return json.toString()
    }

    fun parseSseEvent(eventName: String, dataJson: String): SseEventParsed? {
        val obj = runCatching { JSONObject(dataJson) }.getOrNull() ?: return null
        return when (eventName.trim().lowercase(Locale.US)) {
            "progress" -> {
                val step = obj.optInt("step", 0)
                val total = obj.optInt("total_steps", 0).coerceAtLeast(1)
                val fraction = (step.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                val preview = obj.optString("image").takeIf { it.isNotBlank() }
                SseEventParsed.Progress(
                    step = step,
                    totalSteps = total,
                    fraction = fraction,
                    previewBase64 = preview
                )
            }
            "complete" -> {
                SseEventParsed.Complete(
                    imageBase64 = obj.optString("image", ""),
                    format = obj.optString("format", "raw"),
                    durationMillis = obj.optLong("generation_time_ms", 0L),
                    width = obj.optInt("width", 512),
                    height = obj.optInt("height", 512)
                )
            }
            "error" -> {
                val msg = obj.optString("message").ifBlank { "Erro interno no backend de geração." }
                SseEventParsed.Error(msg)
            }
            else -> null
        }
    }
}
