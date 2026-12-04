package com.nexaforge.studio.engine.segmentation

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import com.nexaforge.studio.core.diagnostics.AppDiagnosticsCenter
import com.nexaforge.studio.core.storage.PrivateImageStorage
import com.nexaforge.studio.domain.model.RegionMask
import com.nexaforge.studio.domain.model.SelectionPackage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.FloatBuffer
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * IA 2 (Refinamento de máscaras pré-geração sem gerar imagem):
 * - Recebe SelectionPackage + imagem original + edições manuais + bloqueios.
 * - Preserva integralmente regiões marcadas como locked=true ou editable=false.
 * - Quando `models/local_ai/u2net_human_seg.onnx` está instalado, executa inferência neural real
 *   via ONNX Runtime (`1x3x320x320` ImageNet NCHW) combinada com matting guiado por luminância.
 * - Quando `.onnx` está ausente (ou falha), executa matting determinístico por luminância e limpeza morfológica.
 * - Descarrega imediatamente a sessão ONNX após o refino para respeitar o teto de 4 GB RAM.
 */
class LocalEdgeMattingRefiner(
    private val context: Context,
    private val privateImageStorage: PrivateImageStorage
) : MaskRefinementEngine {

    private val optionalRefinerFile = File(context.filesDir, "models/local_ai/u2net_human_seg.onnx")

    @Volatile
    private var activeOrtSession: OrtSession? = null

    override fun isExternalRefinerModelInstalled(): Boolean =
        optionalRefinerFile.isFile && optionalRefinerFile.length() > 1024L

    override suspend fun refine(
        selectionPackage: SelectionPackage,
        options: MaskRefinementOptions
    ): MaskRefinementReport =
        withContext(Dispatchers.Default) {
            coroutineContext.ensureActive()

            val contractErrors = selectionPackage.validateContract()
            require(contractErrors.isEmpty()) {
                "SelectionPackage inválido antes do refino: ${contractErrors.joinToString("; ")}"
            }

            val sourceFile = File(selectionPackage.originalImagePath)
            require(sourceFile.exists() && sourceFile.isFile) {
                "Imagem original não encontrada: ${selectionPackage.originalImagePath}"
            }

            val sourceBitmap = decodeOrientedSourceBitmap(sourceFile, maxEdge = 1600)

            val nextVersion = selectionPackage.version + 1
            val folder = "masks_v$nextVersion"
            val onnxInstalled = isExternalRefinerModelInstalled()
            val logs = mutableListOf<String>()

            // Executa inferência neural U2-Net uma única vez por foto quando o .onnx está presente
            // e só há interesse em refinar regiões editáveis/desbloqueadas.
            var neuralMatte320: FloatArray? = null
            var usedRealOnnx = false
            val hasEditableMasks = selectionPackage.masks.any { !it.locked && it.editable }

            if (onnxInstalled && hasEditableMasks) {
                try {
                    neuralMatte320 = runU2NetOnnxSaliency(sourceBitmap)
                    usedRealOnnx = true
                    logs += "u2net_human_seg.onnx executado localmente via ONNX Runtime (320x320 NCHW) com liberação imediata de sessão."
                } catch (t: Throwable) {
                    val errMsg = t.message ?: t.javaClass.simpleName
                    logs += "Falha ao executar u2net_human_seg.onnx ($errMsg); aplicado fallback determinístico por luminância."
                    AppDiagnosticsCenter.reportError(
                        title = "Falha no refinamento ONNX da IA 2",
                        whereHappened = "LocalEdgeMattingRefiner.runU2NetOnnxSaliency",
                        moment = "Inferência u2net_human_seg.onnx pré-geração",
                        whatCaused = errMsg,
                        triggeringCall = "LocalEdgeMattingRefiner.refine(project=${selectionPackage.projectId})",
                        throwable = t
                    )
                }
            } else if (onnxInstalled) {
                logs += "u2net_human_seg.onnx presente, porém todas as regiões estão bloqueadas; nenhuma modificação aplicada."
            } else {
                logs += "u2net_human_seg.onnx ausente em models/local_ai/; executando refinador local determinístico de bordas e fechamento de buracos."
            }

            try {
                // Carrega alfas das regiões bloqueadas ou não-editáveis para impedir qualquer vazamento nas bordas
                val lockedRawRegions = selectionPackage.masks.filter { it.locked || !it.editable }
                val updatedMasks = mutableListOf<RegionMask>()
                val diffs = mutableListOf<RegionRefinementDiff>()
                val updatedConfidence = selectionPackage.confidenceByRegion.toMutableMap()

                for (mask in selectionPackage.masks) {
                    coroutineContext.ensureActive()
                    val maskFile = File(mask.maskPath)
                    if (!maskFile.exists() || !maskFile.isFile) {
                        updatedMasks += mask
                        diffs += RegionRefinementDiff(
                            regionId = mask.regionId,
                            label = mask.label,
                            skippedBecauseLocked = true,
                            coverageBefore = mask.coverageFraction,
                            coverageAfter = mask.coverageFraction,
                            changedPixelsPercent = 0f,
                            holesClosedCount = 0,
                            note = "Arquivo de máscara ausente; mantido sem alteração."
                        )
                        logs += "[${mask.label}] Arquivo ausente em ${mask.maskPath}."
                        continue
                    }

                    if (mask.locked || !mask.editable) {
                        updatedMasks += mask
                        diffs += RegionRefinementDiff(
                            regionId = mask.regionId,
                            label = mask.label,
                            skippedBecauseLocked = true,
                            coverageBefore = mask.coverageFraction,
                            coverageAfter = mask.coverageFraction,
                            changedPixelsPercent = 0f,
                            holesClosedCount = 0,
                            note = "Região bloqueada pelo usuário; preservada integralmente."
                        )
                        logs += "[${mask.label}] Ignorada (região bloqueada)."
                        continue
                    }

                    val maskBmp = BitmapFactory.decodeFile(maskFile.absolutePath)
                        ?: throw IOException("Falha ao ler máscara ${mask.regionId}.")

                    val w = maskBmp.width
                    val h = maskBmp.height
                    val alpha = BitmapMaskCodec.extractAlphaArray(maskBmp)
                    maskBmp.recycle()

                    val lum = BitmapMaskCodec.extractLuminanceArray(sourceBitmap, w, h)
                    val baseMetrics = MaskOperations.refineEdgesGuidedByLuminance(
                        alpha = alpha,
                        luminance = lum,
                        width = w,
                        height = h,
                        options = options
                    )

                    val fusedAlpha = if (usedRealOnnx && neuralMatte320 != null) {
                        fuseNeuralBorderMatte(
                            baseRefined = baseMetrics.refinedAlpha,
                            originalAlpha = alpha,
                            neuralSaliency320 = neuralMatte320,
                            width = w,
                            height = h
                        )
                    } else {
                        baseMetrics.refinedAlpha
                    }

                    var bleedPreventedPixels = 0
                    val finalAlpha = if (options.suppressLockedBleed && lockedRawRegions.isNotEmpty()) {
                        val lockedAlphas = lockedRawRegions
                            .filter { it.regionId != mask.regionId }
                            .mapNotNull { lockedRegion -> loadMaskAlphaScaled(lockedRegion.maskPath, w, h) }
                        if (lockedAlphas.isNotEmpty()) {
                            val (clean, prevented) = MaskOperations.subtractLockedMasks(
                                alpha = fusedAlpha,
                                lockedAlphas = lockedAlphas,
                                safetyMarginPx = 1,
                                width = w,
                                height = h
                            )
                            bleedPreventedPixels = prevented
                            clean
                        } else {
                            fusedAlpha
                        }
                    } else {
                        fusedAlpha
                    }

                    var finalChanged = 0
                    for (i in alpha.indices) {
                        if (abs(finalAlpha[i] - alpha[i]) >= 8) finalChanged++
                    }
                    val coverageAfter = MaskOperations.computeCoverageFraction(finalAlpha)

                    val refinedFile = BitmapMaskCodec.saveAlphaMaskPng(
                        privateImageStorage = privateImageStorage,
                        projectId = selectionPackage.projectId,
                        folder = folder,
                        fileName = "mask_refined_${mask.regionId}.png",
                        alpha = finalAlpha,
                        width = w,
                        height = h
                    )

                    val totalPixels = (w * h).coerceAtLeast(1).toFloat()
                    val changedPct = (finalChanged / totalPixels) * 100f
                    val confBoost = if (usedRealOnnx) 0.04f else if (baseMetrics.holesClosedCount > 0) 0.02f else 0f
                    val refinedConf = (mask.confidence + confBoost).coerceIn(0f, 1f)

                    updatedConfidence[mask.regionId] = refinedConf
                    updatedMasks += mask.copy(
                        maskPath = refinedFile.absolutePath,
                        coverageFraction = coverageAfter,
                        confidence = refinedConf
                    )
                    val bleedNote = if (bleedPreventedPixels > 0) {
                        " ($bleedPreventedPixels px de vazamento bloqueados)"
                    } else {
                        ""
                    }
                    val noteText = if (usedRealOnnx) {
                        "Bordas refinadas com ONNX u2net_human_seg + luminância (raio ${options.edgeFeatherRadius}) e ${baseMetrics.holesClosedCount} buracos fechados$bleedNote."
                    } else {
                        "Bordas suavizadas por luminância (raio ${options.edgeFeatherRadius}) e ${baseMetrics.holesClosedCount} buracos internos fechados$bleedNote."
                    }
                    diffs += RegionRefinementDiff(
                        regionId = mask.regionId,
                        label = mask.label,
                        skippedBecauseLocked = false,
                        coverageBefore = baseMetrics.coverageBefore,
                        coverageAfter = coverageAfter,
                        changedPixelsPercent = changedPct,
                        holesClosedCount = baseMetrics.holesClosedCount,
                        note = noteText,
                        lockedBleedPreventedPixels = bleedPreventedPixels
                    )
                    logs += "[${mask.label}] v$nextVersion salva: ${String.format("%.2f", changedPct)}% px ajustados, ${baseMetrics.holesClosedCount} buracos fechados, $bleedPreventedPixels px protegidos contra vazamento."
                }

                val afterPackage = selectionPackage.copy(
                    masks = updatedMasks,
                    confidenceByRegion = updatedConfidence,
                    version = nextVersion,
                    approved = false,
                    approvedAtMillis = 0L,
                    approvalSealSha256 = "",
                    engineSummary = if (usedRealOnnx) {
                        "IA 2: Refino neural ONNX (u2net_human_seg) + bordas (sem geração)"
                    } else {
                        "IA 2: Refino de bordas por luminância (sem gerar imagem)"
                    }
                )

                val postErrors = afterPackage.validateContract()
                check(postErrors.isEmpty()) {
                    "Contrato SelectionPackage inválido após refino IA 2: ${postErrors.joinToString("; ")}"
                }

                MaskRefinementReport(
                    beforePackage = selectionPackage,
                    afterPackage = afterPackage,
                    engineUsed = if (usedRealOnnx) {
                        "LocalEdgeMattingRefiner (ONNX Runtime u2net_human_seg + luminance bilateral)"
                    } else {
                        "LocalEdgeMattingRefiner (luminance-guided + morphological cleanup)"
                    },
                    externalOnnxInstalled = onnxInstalled,
                    regionDiffs = diffs,
                    logs = logs
                )
            } finally {
                sourceBitmap.recycle()
            }
        }

    private fun runU2NetOnnxSaliency(sourceBitmap: Bitmap): FloatArray {
        val inputSize = 320
        val scaled = if (sourceBitmap.width == inputSize && sourceBitmap.height == inputSize) {
            sourceBitmap
        } else {
            Bitmap.createScaledBitmap(sourceBitmap, inputSize, inputSize, true)
        }
        val pixels = IntArray(inputSize * inputSize)
        scaled.getPixels(pixels, 0, inputSize, 0, 0, inputSize, inputSize)
        if (scaled !== sourceBitmap) scaled.recycle()

        var maxRgb = 1f
        for (p in pixels) {
            val r = Color.red(p).toFloat()
            val g = Color.green(p).toFloat()
            val b = Color.blue(p).toFloat()
            if (r > maxRgb) maxRgb = r
            if (g > maxRgb) maxRgb = g
            if (b > maxRgb) maxRgb = b
        }

        val plane = inputSize * inputSize
        val nchw = FloatArray(3 * plane)
        val meanR = 0.485f
        val meanG = 0.456f
        val meanB = 0.406f
        val stdR = 0.229f
        val stdG = 0.224f
        val stdB = 0.225f

        for (i in 0 until plane) {
            val p = pixels[i]
            nchw[i] = ((Color.red(p) / maxRgb) - meanR) / stdR
            nchw[plane + i] = ((Color.green(p) / maxRgb) - meanG) / stdG
            nchw[2 * plane + i] = ((Color.blue(p) / maxRgb) - meanB) / stdB
        }

        val env = OrtEnvironment.getEnvironment()
        val opts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(2)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT)
        }
        val session = env.createSession(optionalRefinerFile.absolutePath, opts)
        activeOrtSession = session
        return try {
            val inputName = session.inputNames.firstOrNull()
                ?: throw IllegalStateException("Modelo ONNX sem tensor de entrada.")
            OnnxTensor.createTensor(
                env,
                FloatBuffer.wrap(nchw),
                longArrayOf(1L, 3L, inputSize.toLong(), inputSize.toLong())
            ).use { inputTensor ->
                session.run(mapOf(inputName to inputTensor)).use { results ->
                    val outTensor = results[0] as? OnnxTensor
                        ?: throw IllegalStateException("Saída ONNX inesperada para u2net_human_seg.")
                    val buf = outTensor.floatBuffer
                    val raw = FloatArray(plane)
                    val toRead = minOf(plane, buf.remaining())
                    buf.get(raw, 0, toRead)

                    var minV = Float.POSITIVE_INFINITY
                    var maxV = Float.NEGATIVE_INFINITY
                    for (i in 0 until toRead) {
                        val v = raw[i]
                        if (v < minV) minV = v
                        if (v > maxV) maxV = v
                    }
                    val span = max(1e-5f, maxV - minV)
                    FloatArray(plane) { idx ->
                        ((raw[idx] - minV) / span).coerceIn(0f, 1f)
                    }
                }
            }
        } finally {
            activeOrtSession = null
            runCatching { session.close() }
            runCatching { opts.close() }
        }
    }

    /**
     * Combina o matting neural (U2-Net 320x320) apenas na faixa de transição/borda da máscara
     * ou onde o sinal neural confirma contorno fino, preservando edições manuais sólidas no interior/exterior.
     */
    private fun fuseNeuralBorderMatte(
        baseRefined: IntArray,
        originalAlpha: IntArray,
        neuralSaliency320: FloatArray,
        width: Int,
        height: Int
    ): IntArray {
        val out = baseRefined.copyOf()
        val onnxSize = 320
        for (y in 0 until height) {
            val sy = (y * onnxSize / height.coerceAtLeast(1)).coerceIn(0, onnxSize - 1)
            val row = y * width
            val sRow = sy * onnxSize
            for (x in 0 until width) {
                val idx = row + x
                val sx = (x * onnxSize / width.coerceAtLeast(1)).coerceIn(0, onnxSize - 1)
                val neuralAlpha = (neuralSaliency320[sRow + sx] * 255f).roundToInt().coerceIn(0, 255)
                val base = baseRefined[idx]
                val orig = originalAlpha[idx]

                // Zona incerta/borda ou pixels semi-transparentes recebem ponderação neural real
                val nearEdge = base in 10..245 || orig in 10..245 || abs(neuralAlpha - base) in 24..140
                if (nearEdge) {
                    out[idx] = ((base * 0.55f) + (neuralAlpha * 0.45f)).roundToInt().coerceIn(0, 255)
                }
            }
        }
        return out
    }

    private fun loadMaskAlphaScaled(maskPath: String, targetW: Int, targetH: Int): IntArray? {
        val f = File(maskPath)
        if (!f.exists() || !f.isFile) return null
        val bmp = BitmapFactory.decodeFile(f.absolutePath) ?: return null
        val scaled = if (bmp.width != targetW || bmp.height != targetH) {
            Bitmap.createScaledBitmap(bmp, targetW, targetH, true)
        } else {
            bmp
        }
        return try {
            BitmapMaskCodec.extractAlphaArray(scaled)
        } finally {
            if (scaled !== bmp) scaled.recycle()
            bmp.recycle()
        }
    }

    private fun decodeOrientedSourceBitmap(file: File, maxEdge: Int): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var sampleSize = 1
        while (bounds.outWidth / sampleSize > maxEdge * 2 || bounds.outHeight / sampleSize > maxEdge * 2) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, opts)
            ?: throw IOException("Falha ao carregar imagem original para refino IA 2.")
        val orientation = runCatching {
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            else -> return decoded
        }
        val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        if (rotated !== decoded) decoded.recycle()
        return rotated
    }

    override suspend fun unload() {
        val session = activeOrtSession
        activeOrtSession = null
        if (session != null) {
            runCatching { session.close() }
        }
    }
}
