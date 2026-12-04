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
import kotlin.math.sqrt

enum class Ia2Decision(val label: String) {
    APPROVED_AS_IS("Aprovado sem modificação desnecessária"),
    REFINED_WITH_LOCAL_MODEL("Refinado com nova passagem local real")
}

data class Ia2QualityAssessment(
    val needsRefinement: Boolean,
    val reasons: List<String>,
    val measuredLumaStdDev: Float,
    val measuredLaplacianSharpness: Float,
    val comparisonAgainstOriginal: PreservedVsEditedComparison?
)

data class Ia2EvaluationReport(
    val decision: Ia2Decision,
    val executedLocalModelPass: Boolean,
    val refinedImagePath: String,
    val durationMillis: Long,
    val usedModelId: String,
    val measuredLumaStdDev: Float,
    val measuredLaplacianSharpness: Float,
    val comparison: PreservedVsEditedComparison?,
    val observations: List<String>
)

/**
 * 2ª IA Pós-Geração (Avaliação Real + Refinamento Local em CPU):
 * Recebe:
 *  - Imagem original (quando disponível)
 *  - Imagem produzida pela 1ª IA
 *  - Prompt positivo, prompt negativo e contexto da edição anterior
 *  - Máscaras aprovadas (maskAlpha / SelectionPackage)
 *
 * Conduta:
 *  1) Mede objetivamente dispersão de luminância, nitidez Laplaciana e delta
 *     entre original e saída da 1ª IA (incluindo preservação fora da máscara).
 *  2) Se o resultado já estiver adequado (e `forceSecondPass == false`), aprova-o
 *     com `Ia2Decision.APPROVED_AS_IS` sem reprocessamento desnecessário.
 *  3) Se houver problemas detectados (ou solicitação explícita de nova passagem),
 *     descarrega o motor anterior da RAM e executa uma passagem neural real
 *     local (`INPAINT` ou `IMG2IMG`) mantendo prompt positivo, negativo e máscaras.
 */
class Ia2PostGenerationEvaluator(
    private val generateImageUseCase: GenerateImageUseCase,
    private val requestMapper: GenerationRequestMapper
) {
    suspend fun evaluateAndRefineIfNeeded(
        originalImagePath: String?,
        firstPassImagePath: String,
        baseRequest: GenerationRequest,
        secondPassModelId: String,
        maskAlpha: IntArray?,
        maskWidth: Int = baseRequest.width,
        maskHeight: Int = baseRequest.height,
        editContextNote: String = "",
        denoiseStrength: Float = (baseRequest.denoiseStrength * 0.68f).coerceIn(0.25f, 0.72f),
        forceSecondPass: Boolean = false,
        onProgress: (GenerationProgress) -> Unit = {}
    ): Ia2EvaluationReport = withContext(Dispatchers.IO) {
        val firstFile = File(firstPassImagePath)
        require(firstFile.isFile && firstFile.length() > 0L) {
            "Imagem da 1ª IA ausente para avaliação da 2ª IA: $firstPassImagePath"
        }

        val firstBmp = BitmapFactory.decodeFile(firstFile.absolutePath)
            ?: throw IllegalStateException("Falha ao decodificar saída da 1ª IA para avaliação.")
        val origBmp = originalImagePath
            ?.takeIf { it.isNotBlank() && File(it).isFile }
            ?.let { origPath ->
                val origFile = File(origPath)
                runCatching {
                    GenerationRequestMapper.decodeOrientedBitmap(
                        origFile,
                        maxOf(firstBmp.width, firstBmp.height) * 2
                    )
                }.getOrElse {
                    BitmapFactory.decodeFile(origFile.absolutePath)
                }
            }

        val firstMetrics = measureImageQualityMetrics(firstBmp)
        val baselineComparison = if (origBmp != null) {
            GenerationRequestMapper.compareBitmapsByMask(
                original = origBmp,
                generated = firstBmp,
                maskAlpha = maskAlpha,
                maskWidth = maskWidth,
                maskHeight = maskHeight
            )
        } else {
            null
        }
        origBmp?.recycle()
        firstBmp.recycle()

        val assessment = assessQualityThresholds(
            lumaStdDev = firstMetrics.lumaStdDev,
            laplacianSharpness = firstMetrics.laplacianSharpness,
            mode = baseRequest.mode,
            comparisonAgainstOriginal = baselineComparison
        )

        val contextLabel = editContextNote.trim().ifBlank {
            "Modo ${baseRequest.mode.wireValue} • Prompt: '${baseRequest.promptPositive.take(60)}'"
        }

        if (!forceSecondPass && !assessment.needsRefinement) {
            val obs = buildList {
                add("2ª IA analisou imagem original, saída da 1ª IA, prompts e máscaras ($contextLabel).")
                add("Resultado aprovado sem reprocessamento desnecessário (contraste Luma σ=${format2(firstMetrics.lumaStdDev)}, nitidez Laplaciana=${format2(firstMetrics.laplacianSharpness)}).")
                if (baselineComparison != null) {
                    add("Preservação medida vs original: ${baselineComparison.preservationScorePercent}% • Δ editado: ${baselineComparison.meanEditedDelta}.")
                }
                add("Para aplicar uma 2ª passagem neural mesmo assim, toque em 'Forçar passagem local na 2ª IA'.")
            }
            return@withContext Ia2EvaluationReport(
                decision = Ia2Decision.APPROVED_AS_IS,
                executedLocalModelPass = false,
                refinedImagePath = firstPassImagePath,
                durationMillis = 0L,
                usedModelId = baseRequest.modelId,
                measuredLumaStdDev = firstMetrics.lumaStdDev,
                measuredLaplacianSharpness = firstMetrics.laplacianSharpness,
                comparison = baselineComparison,
                observations = obs
            )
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
            generateImageUseCase.execute(
                input = mapped.request,
                onProgress = onProgress,
                isSecondAiPass = true,
                contextNote = editContextNote
            )
        } finally {
            generateImageUseCase.releaseGenerator()
        }

        if (!result.success || result.outputImagePath.isNullOrBlank()) {
            throw IllegalStateException(
                result.errorMessage ?: "Falha na execução real da 2ª IA ($secondPassModelId)."
            )
        }

        val firstReload = BitmapFactory.decodeFile(firstPassImagePath)
        val secondBmp = BitmapFactory.decodeFile(result.outputImagePath)
        val comparison = if (firstReload != null && secondBmp != null) {
            GenerationRequestMapper.compareBitmapsByMask(
                original = firstReload,
                generated = secondBmp,
                maskAlpha = maskAlpha,
                maskWidth = maskWidth,
                maskHeight = maskHeight
            )
        } else {
            null
        }
        val secondMetrics = if (secondBmp != null) measureImageQualityMetrics(secondBmp) else ImageQualityMetrics(0f, 0f)
        firstReload?.recycle()
        secondBmp?.recycle()

        val obs = buildList {
            if (forceSecondPass && !assessment.needsRefinement) {
                add("2ª IA executou nova passagem local por solicitação explícita ($contextLabel).")
            } else {
                add("2ª IA detectou necessidade de refinamento: ${assessment.reasons.joinToString("; ")}.")
            }
            add("Modelo MNN local executado: $secondPassModelId (mesmos prompts + máscaras aprovadas).")
            add("Métricas pós-refinamento — Luma σ=${format2(secondMetrics.lumaStdDev)} • Nitidez Laplaciana=${format2(secondMetrics.laplacianSharpness)}.")
            if (comparison != null) {
                add("Delta médio na área editada (1ª → 2ª IA): ${comparison.meanEditedDelta} • Área preservada: ${comparison.preservationScorePercent}%.")
            }
        }

        Ia2EvaluationReport(
            decision = Ia2Decision.REFINED_WITH_LOCAL_MODEL,
            executedLocalModelPass = true,
            refinedImagePath = result.outputImagePath,
            durationMillis = result.durationMillis,
            usedModelId = secondPassModelId,
            measuredLumaStdDev = secondMetrics.lumaStdDev,
            measuredLaplacianSharpness = secondMetrics.laplacianSharpness,
            comparison = comparison,
            observations = obs
        )
    }

    suspend fun runSecondPassSequentially(
        firstPassImagePath: String,
        baseRequest: GenerationRequest,
        secondPassModelId: String,
        maskAlpha: IntArray?,
        maskWidth: Int = baseRequest.width,
        maskHeight: Int = baseRequest.height,
        denoiseStrength: Float = (baseRequest.denoiseStrength * 0.72f).coerceIn(0.25f, 0.75f),
        onProgress: (GenerationProgress) -> Unit = {}
    ): Ia2EvaluationReport {
        return evaluateAndRefineIfNeeded(
            originalImagePath = baseRequest.inputImagePath,
            firstPassImagePath = firstPassImagePath,
            baseRequest = baseRequest,
            secondPassModelId = secondPassModelId,
            maskAlpha = maskAlpha,
            maskWidth = maskWidth,
            maskHeight = maskHeight,
            denoiseStrength = denoiseStrength,
            forceSecondPass = true,
            onProgress = onProgress
        )
    }

    data class ImageQualityMetrics(
        val lumaStdDev: Float,
        val laplacianSharpness: Float
    )

    private fun measureImageQualityMetrics(bmp: android.graphics.Bitmap): ImageQualityMetrics {
        val w = bmp.width
        val h = bmp.height
        if (w < 3 || h < 3) return ImageQualityMetrics(0f, 0f)
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)

        var lumSum = 0.0
        var lumSqSum = 0.0
        var lapSum = 0.0
        val count = (w * h).toDouble()

        for (i in px.indices) {
            val l = luma(px[i]).toDouble()
            lumSum += l
            lumSqSum += l * l
        }

        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val i = y * w + x
                val c = luma(px[i])
                val avg = (luma(px[i - 1]) + luma(px[i + 1]) + luma(px[i - w]) + luma(px[i + w])) * 0.25f
                lapSum += abs(c - avg)
            }
        }

        val mean = lumSum / count
        val variance = (lumSqSum / count - mean * mean).coerceAtLeast(0.0)
        return ImageQualityMetrics(
            lumaStdDev = sqrt(variance).toFloat(),
            laplacianSharpness = (lapSum / count).toFloat()
        )
    }

    private fun luma(argb: Int): Float {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        return 0.299f * r + 0.587f * g + 0.114f * b
    }

    private fun format2(value: Float): String = String.format(Locale.US, "%.2f", value)

    companion object {
        fun assessQualityThresholds(
            lumaStdDev: Float,
            laplacianSharpness: Float,
            mode: GenerationMode,
            comparisonAgainstOriginal: PreservedVsEditedComparison?
        ): Ia2QualityAssessment {
            val reasons = mutableListOf<String>()
            if (lumaStdDev < 8.0f) {
                reasons += "imagem com baixíssimo contraste tonal (σ=${String.format(Locale.US, "%.2f", lumaStdDev)})"
            }
            if (laplacianSharpness < 3.5f) {
                reasons += "baixa definição/nitidez medida (Laplaciano=${String.format(Locale.US, "%.2f", laplacianSharpness)})"
            }
            if (comparisonAgainstOriginal != null) {
                if (mode != GenerationMode.TXT2IMG && comparisonAgainstOriginal.meanEditedDelta < 0.02f) {
                    reasons += "alteração na região alvo muito sutil (Δ=${comparisonAgainstOriginal.meanEditedDelta})"
                }
                if (mode == GenerationMode.INPAINT &&
                    comparisonAgainstOriginal.preservedPixelCount > 0 &&
                    comparisonAgainstOriginal.preservationScorePercent < 75.0f
                ) {
                    reasons += "desvio detectado fora da máscara preservada (${comparisonAgainstOriginal.preservationScorePercent}%)"
                }
            }
            return Ia2QualityAssessment(
                needsRefinement = reasons.isNotEmpty(),
                reasons = reasons,
                measuredLumaStdDev = lumaStdDev,
                measuredLaplacianSharpness = laplacianSharpness,
                comparisonAgainstOriginal = comparisonAgainstOriginal
            )
        }
    }
}
