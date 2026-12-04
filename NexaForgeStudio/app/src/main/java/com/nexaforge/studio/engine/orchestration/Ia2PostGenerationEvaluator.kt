package com.nexaforge.studio.engine.orchestration

import android.graphics.BitmapFactory
import com.nexaforge.studio.domain.model.GenerationMode
import com.nexaforge.studio.domain.model.GenerationProgress
import com.nexaforge.studio.domain.model.GenerationRequest
import com.nexaforge.studio.domain.model.GenerationResult
import com.nexaforge.studio.domain.model.PreservedVsEditedComparison
import com.nexaforge.studio.domain.usecase.GenerateImageUseCase
import com.nexaforge.studio.engine.generation.GenerationRequestMapper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.abs

data class Ia2EvaluationReport(
    val refinedImagePath: String,
    val durationMillis: Long,
    val usedModelId: String,
    val measuredLaplacianSharpness: Float,
    val comparison: PreservedVsEditedComparison?,
    val observations: List<String>
)

/**
 * 2ª IA Pós-Geração (Execução Sequencial Real em CPU):
 * 1) Descarrega completamente o motor da 1ª IA da RAM (`releaseGenerator()`).
 * 2) Executa uma segunda passagem neural real (`IMG2IMG` ou `INPAINT` com o mesmo
 *    prompt positivo e negativo) usando um segundo modelo MNN instalado (ou o mesmo
 *    com nova semente/denoise menor quando apenas um pacote estiver instalado).
 * 3) Mede variação real de pixels e nitidez Laplaciana sem fabricar pontuações artificiais.
 */
class Ia2PostGenerationEvaluator(
    private val generateImageUseCase: GenerateImageUseCase,
    private val requestMapper: GenerationRequestMapper
) {
    suspend fun runSecondPassSequentially(
        firstPassImagePath: String,
        baseRequest: GenerationRequest,
        secondPassModelId: String,
        maskAlpha: IntArray?,
        denoiseStrength: Float = (baseRequest.denoiseStrength * 0.72f).coerceIn(0.25f, 0.75f),
        onProgress: (GenerationProgress) -> Unit = {}
    ): Ia2EvaluationReport = withContext(Dispatchers.IO) {
        val firstFile = File(firstPassImagePath)
        require(firstFile.isFile && firstFile.length() > 0L) {
            "Imagem da 1ª IA ausente para 2ª passagem: $firstPassImagePath"
        }

        // Garante ciclo sequencial de 4 GB RAM: libera o motor da 1ª passagem antes da 2ª
        generateImageUseCase.releaseGenerator()

        val effectiveMode = if (baseRequest.mode == GenerationMode.INPAINT && baseRequest.selection?.approved == true) {
            GenerationMode.INPAINT
        } else {
            GenerationMode.IMG2IMG
        }

        val mapped = requestMapper.map(
            projectId = baseRequest.projectId,
            modelId = secondPassModelId,
            mode = effectiveMode,
            promptPositive = baseRequest.promptPositive,
            promptNegative = baseRequest.promptNegative,
            weightedSegments = baseRequest.weightedSegments,
            inputImagePath = firstPassImagePath,
            selection = if (effectiveMode == GenerationMode.INPAINT) baseRequest.selection else null,
            width = baseRequest.width,
            height = baseRequest.height,
            steps = baseRequest.steps,
            cfg = baseRequest.cfg,
            seed = baseRequest.seed + 1L,
            scheduler = baseRequest.scheduler,
            denoiseStrength = denoiseStrength
        )

        val result: GenerationResult = try {
            generateImageUseCase.execute(mapped.request, onProgress)
        } finally {
            generateImageUseCase.releaseGenerator()
        }

        if (!result.success || result.outputImagePath.isNullOrBlank()) {
            throw IllegalStateException(
                result.errorMessage ?: "Falha na execução real da 2ª IA ($secondPassModelId)."
            )
        }

        val firstBmp = BitmapFactory.decodeFile(firstPassImagePath)
        val secondBmp = BitmapFactory.decodeFile(result.outputImagePath)
        val comparison = if (firstBmp != null && secondBmp != null) {
            GenerationRequestMapper.compareBitmapsByMask(
                original = firstBmp,
                generated = secondBmp,
                maskAlpha = maskAlpha
            )
        } else {
            null
        }
        val sharpness = if (secondBmp != null) measureLaplacianSharpness(secondBmp) else 0f
        firstBmp?.recycle()
        secondBmp?.recycle()

        val obs = mutableListOf(
            "2ª IA executada com modelo MNN real ($secondPassModelId) mantendo os mesmos prompts.",
            "Nitidez Laplaciana medida: ${String.format(Locale.US, "%.2f", sharpness)}."
        )
        if (comparison != null) {
            obs += "Delta médio na área editada: ${comparison.meanEditedDelta} • Área preservada: ${comparison.preservationScorePercent}%."
        }

        Ia2EvaluationReport(
            refinedImagePath = result.outputImagePath,
            durationMillis = result.durationMillis,
            usedModelId = secondPassModelId,
            measuredLaplacianSharpness = sharpness,
            comparison = comparison,
            observations = obs
        )
    }

    private fun measureLaplacianSharpness(bmp: android.graphics.Bitmap): Float {
        val w = bmp.width
        val h = bmp.height
        if (w < 3 || h < 3) return 0f
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        var sum = 0.0
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val i = y * w + x
                val c = luma(px[i])
                val avg = (luma(px[i - 1]) + luma(px[i + 1]) + luma(px[i - w]) + luma(px[i + w])) * 0.25f
                sum += abs(c - avg)
            }
        }
        return (sum / (w * h)).toFloat()
    }

    private fun luma(argb: Int): Float {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        return 0.299f * r + 0.587f * g + 0.114f * b
    }
}
