package com.nexaforge.studio.engine.generation

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.util.Base64
import androidx.exifinterface.media.ExifInterface
import com.nexaforge.studio.core.diagnostics.AppDiagnosticsCenter
import com.nexaforge.studio.core.diagnostics.DiagnosticSeverity
import com.nexaforge.studio.domain.model.GenerationMode
import com.nexaforge.studio.domain.model.GenerationRequest
import com.nexaforge.studio.domain.model.PreservedVsEditedComparison
import com.nexaforge.studio.domain.model.RegionMask
import com.nexaforge.studio.domain.model.SelectionPackage
import com.nexaforge.studio.engine.core.RestrictionProfileId
import com.nexaforge.studio.engine.core.RestrictionProfileState
import com.nexaforge.studio.engine.core.WorkspaceRulesPolicy
import com.nexaforge.studio.engine.restrictions.MaskRestrictionStage
import com.nexaforge.studio.engine.restrictions.MaskRestrictionsEngine
import com.nexaforge.studio.engine.segmentation.BitmapMaskCodec
import kotlinx.coroutines.CancellationException
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

data class AlphaLayer(
    val alpha: IntArray,
    val locked: Boolean
)

data class MappedGenerationPayload(
    val request: GenerationRequest,
    val basePreviewBitmap: Bitmap? = null,
    val maskPreviewBitmap: Bitmap? = null,
    val combinedMaskAlpha: IntArray? = null,
    val maskWidth: Int = 0,
    val maskHeight: Int = 0,
    val maskCoverageFraction: Float = 0f,
    val lockedPreservedCount: Int = 0
)

/**
 * Mapeia projeto, imagem original, máscaras aprovadas e parâmetros para `GenerationRequest`
 * compatível com o backend MNN/LocalDream (Manual 2 Seções 3, 11 e 15).
 *
 * Regras:
 * - Se `selection != null`, exige `selection.approved == true`.
 * - Para `IMG2IMG`, codifica a imagem base normalizada (EXIF + escala exata múltiplos de 8) em PNG Base64.
 * - Para `INPAINT`, combina apenas regiões alvo não bloqueadas e zera regiões `locked`
 *   em bitmap RGB opaco em escala de cinza (branco = editar, preto = preservar),
 *   compatível com `RequestParser.hpp`.
 */
class GenerationRequestMapper(
    private val maskRestrictionsEngine: MaskRestrictionsEngine = MaskRestrictionsEngine()
) {

    fun map(
        projectId: String,
        modelId: String,
        mode: GenerationMode,
        promptPositive: String,
        promptNegative: String,
        weightedSegments: List<String> = emptyList(),
        inputImagePath: String?,
        selection: SelectionPackage?,
        targetRegionIds: Set<String> = emptySet(),
        width: Int,
        height: Int,
        steps: Int,
        cfg: Float,
        seed: Long,
        scheduler: String,
        denoiseStrength: Float,
        maxCpuEdgePx: Int = 512,
        activeProfile: RestrictionProfileState? = null,
        workspacePolicy: WorkspaceRulesPolicy? = null
    ): MappedGenerationPayload {
        if (selection != null || mode == GenerationMode.INPAINT) {
            val resolvedProfile = activeProfile ?: RestrictionProfileState(
                profileId = RestrictionProfileId.FAMILIAR,
                rules = emptyList()
            )
            val resolvedPolicy = workspacePolicy ?: WorkspaceRulesPolicy(
                activeProfileId = resolvedProfile.profileId,
                requireExifOrientationFix = false
            )
            val maskEval = try {
                maskRestrictionsEngine.evaluate(
                    stage = MaskRestrictionStage.PRE_INPAINT_OR_GENERATION,
                    mode = mode,
                    selection = selection,
                    originalImagePath = inputImagePath ?: selection?.originalImagePath,
                    promptPositive = promptPositive,
                    promptNegative = promptNegative,
                    targetRegionIds = targetRegionIds,
                    activeProfile = resolvedProfile,
                    workspacePolicy = resolvedPolicy,
                    requireFilesOnDisk = selection?.masks?.isNotEmpty() == true,
                    hasPreEncodedMask = false,
                    requireApprovalSeal = (selection?.approvalSealSha256?.isNotBlank() == true)
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                AppDiagnosticsCenter.reportError(
                    title = "Falha interna no Motor de Máscaras (RequestMapper)",
                    whereHappened = "GenerationRequestMapper.map -> MaskRestrictionsEngine.evaluate",
                    moment = "Mapeamento pré-inferência para modo ${mode.wireValue}",
                    whatCaused = t.message ?: t.javaClass.simpleName,
                    triggeringCall = "GenerationRequestMapper.map(mode=${mode.wireValue}, projectId=$projectId)",
                    throwable = t,
                    whyOverride = "O módulo de máscaras falhou ao executar e foi registrado no relatório sem bloquear o mapeamento.",
                    severity = DiagnosticSeverity.ERROR,
                    showPopup = false
                )
                null
            }
            if (maskEval != null) {
                require(maskEval.allowed) {
                    maskEval.blockingReason ?: "Seleção ou máscara recusada pelo Motor de Máscaras (Módulo 2)."
                }
            }
        }

        val alignedWidth = ((width.coerceIn(128, maxCpuEdgePx)) / 8) * 8
        val alignedHeight = ((height.coerceIn(128, maxCpuEdgePx)) / 8) * 8

        if (mode == GenerationMode.TXT2IMG) {
            val req = GenerationRequest(
                projectId = projectId,
                modelId = modelId,
                mode = mode,
                promptPositive = promptPositive,
                promptNegative = promptNegative,
                weightedSegments = weightedSegments,
                selection = selection,
                width = alignedWidth,
                height = alignedHeight,
                steps = steps,
                cfg = cfg,
                seed = seed,
                scheduler = scheduler,
                denoiseStrength = denoiseStrength
            )
            req.validate(maxCpuEdgePx)?.let { throw IllegalArgumentException(it) }
            return MappedGenerationPayload(request = req)
        }

        val resolvedImagePath = inputImagePath?.takeIf { it.isNotBlank() }
            ?: selection?.originalImagePath?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("Modo ${mode.wireValue} exige uma imagem base válida.")

        val baseFile = File(resolvedImagePath)
        require(baseFile.isFile && baseFile.length() > 0L) {
            "Imagem base não encontrada: $resolvedImagePath"
        }

        val orientedBase = decodeOrientedBitmap(baseFile, maxEdge = max(alignedWidth, alignedHeight) * 2)
        val scaledBase = scaleBitmapExact(orientedBase, alignedWidth, alignedHeight)
        if (scaledBase !== orientedBase) orientedBase.recycle()

        val imageBase64 = bitmapToPngBase64(scaledBase)

        if (mode == GenerationMode.IMG2IMG) {
            val req = GenerationRequest(
                projectId = projectId,
                modelId = modelId,
                mode = mode,
                promptPositive = promptPositive,
                promptNegative = promptNegative,
                weightedSegments = weightedSegments,
                inputImagePath = resolvedImagePath,
                inputImageBase64 = imageBase64,
                selection = selection,
                width = alignedWidth,
                height = alignedHeight,
                steps = steps,
                cfg = cfg,
                seed = seed,
                scheduler = scheduler,
                denoiseStrength = denoiseStrength
            )
            req.validate(maxCpuEdgePx)?.let {
                scaledBase.recycle()
                throw IllegalArgumentException(it)
            }
            return MappedGenerationPayload(
                request = req,
                basePreviewBitmap = scaledBase
            )
        }

        // Modo INPAINT: exige seleção aprovada com máscaras alinhadas
        val approvedSelection = requireNotNull(selection) {
            "Modo inpaint exige uma seleção aprovada."
        }
        require(approvedSelection.masks.isNotEmpty()) {
            "Nenhuma máscara disponível na seleção para inpaint."
        }

        val effectiveTargets = if (targetRegionIds.isEmpty()) {
            approvedSelection.masks.filter { !it.locked && it.editable }.map { it.regionId }.toSet()
        } else {
            targetRegionIds
        }

        val lockedCount = approvedSelection.masks.count { it.locked }
        val layers = mutableListOf<AlphaLayer>()

        approvedSelection.masks.forEach { region ->
            val includeAsEdit = !region.locked && region.regionId in effectiveTargets
            if (includeAsEdit || region.locked) {
                val alpha = loadScaledRegionAlpha(region, alignedWidth, alignedHeight)
                if (alpha != null) {
                    layers += AlphaLayer(
                        alpha = alpha,
                        locked = region.locked || !includeAsEdit
                    )
                }
            }
        }

        val combinedAlpha = combineRegionAlphaLayers(
            layers = layers,
            width = alignedWidth,
            height = alignedHeight
        )
        val editedPixels = combinedAlpha.count { it >= 128 }
        require(editedPixels > 0) {
            "A máscara combinada de inpaint está vazia após respeitar regiões bloqueadas."
        }

        val grayscalePixels = buildGrayscaleMaskArgbPixels(combinedAlpha)
        val maskBitmap = Bitmap.createBitmap(
            grayscalePixels,
            alignedWidth,
            alignedHeight,
            Bitmap.Config.ARGB_8888
        )
        val maskBase64 = bitmapToPngBase64(maskBitmap)
        val coverage = editedPixels.toFloat() / (alignedWidth * alignedHeight).coerceAtLeast(1)

        val req = GenerationRequest(
            projectId = projectId,
            modelId = modelId,
            mode = GenerationMode.INPAINT,
            promptPositive = promptPositive,
            promptNegative = promptNegative,
            weightedSegments = weightedSegments,
            inputImagePath = resolvedImagePath,
            inputImageBase64 = imageBase64,
            maskBase64 = maskBase64,
            selection = approvedSelection,
            width = alignedWidth,
            height = alignedHeight,
            steps = steps,
            cfg = cfg,
            seed = seed,
            scheduler = scheduler,
            denoiseStrength = denoiseStrength
        )
        req.validate(maxCpuEdgePx)?.let {
            scaledBase.recycle()
            maskBitmap.recycle()
            throw IllegalArgumentException(it)
        }

        return MappedGenerationPayload(
            request = req,
            basePreviewBitmap = scaledBase,
            maskPreviewBitmap = maskBitmap,
            combinedMaskAlpha = combinedAlpha,
            maskWidth = alignedWidth,
            maskHeight = alignedHeight,
            maskCoverageFraction = coverage,
            lockedPreservedCount = lockedCount
        )
    }

    private fun loadScaledRegionAlpha(
        region: RegionMask,
        targetWidth: Int,
        targetHeight: Int
    ): IntArray? {
        val file = File(region.maskPath)
        if (!file.isFile) return null
        val raw = BitmapFactory.decodeFile(file.absolutePath) ?: return null
        val scaled = if (raw.width != targetWidth || raw.height != targetHeight) {
            Bitmap.createScaledBitmap(raw, targetWidth, targetHeight, true)
        } else {
            raw
        }
        return try {
            BitmapMaskCodec.extractAlphaArray(scaled)
        } finally {
            if (scaled !== raw) scaled.recycle()
            raw.recycle()
        }
    }

    private fun decodeOrientedBitmap(file: File, maxEdge: Int): Bitmap =
        Companion.decodeOrientedBitmap(file, maxEdge)

    private fun scaleBitmapExact(source: Bitmap, targetWidth: Int, targetHeight: Int): Bitmap {
        if (source.width == targetWidth && source.height == targetHeight) return source
        return Bitmap.createScaledBitmap(source, targetWidth, targetHeight, true)
    }

    private fun bitmapToPngBase64(bitmap: Bitmap): String {
        val baos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, baos)
        return Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
    }

    companion object {
        fun decodeOrientedBitmap(file: File, maxEdge: Int): Bitmap {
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
                ?: throw IllegalStateException("Não foi possível decodificar a imagem base: ${file.name}")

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

        /**
         * Combina camadas de alfa `[0..255]`:
         * - Regiões não bloqueadas expandem a máscara branca (valor máximo).
         * - Regiões com `locked == true` forçam preservação (valor 0) onde possuem cobertura >= 128.
         */
        fun combineRegionAlphaLayers(
            layers: List<AlphaLayer>,
            width: Int,
            height: Int
        ): IntArray {
            val total = width * height
            val out = IntArray(total)
            layers.filter { !it.locked }.forEach { layer ->
                require(layer.alpha.size == total) {
                    "Camada de máscara (${layer.alpha.size}) incompatível com ${width}x${height}."
                }
                for (i in 0 until total) {
                    if (layer.alpha[i] > out[i]) {
                        out[i] = layer.alpha[i].coerceIn(0, 255)
                    }
                }
            }
            layers.filter { it.locked }.forEach { layer ->
                require(layer.alpha.size == total) {
                    "Camada bloqueada (${layer.alpha.size}) incompatível com ${width}x${height}."
                }
                for (i in 0 until total) {
                    if (layer.alpha[i] >= 128) {
                        out[i] = 0
                    }
                }
            }
            return out
        }

        /**
         * Gera pixels ARGB opacos em escala de cinza `(255, v, v, v)` para compatibilidade com
         * `decode_image` (RGB mean) no parser C++ do `libstable_diffusion_core.so`.
         */
        fun buildGrayscaleMaskArgbPixels(alpha: IntArray): IntArray {
            return IntArray(alpha.size) { i ->
                val v = alpha[i].coerceIn(0, 255)
                (0xFF shl 24) or (v shl 16) or (v shl 8) or v
            }
        }

        /**
         * Calcula variação média de RGB entre imagem original e gerada dentro da área editada
         * (máscara >= 128) versus área preservada (máscara < 128).
         */
        fun computePreservedVsEditedComparisonFromArgb(
            originalArgb: IntArray,
            generatedArgb: IntArray,
            maskAlpha: IntArray?
        ): PreservedVsEditedComparison {
            require(originalArgb.size == generatedArgb.size) {
                "Imagens de tamanhos distintos na comparação (${originalArgb.size} vs ${generatedArgb.size})."
            }
            val total = originalArgb.size
            if (maskAlpha != null) {
                require(maskAlpha.size == total) {
                    "Máscara (${maskAlpha.size}) incompatível com comparação ($total pixels)."
                }
            }

            var preservedCount = 0
            var editedCount = 0
            var preservedDeltaSum = 0.0
            var editedDeltaSum = 0.0

            for (i in 0 until total) {
                val p1 = originalArgb[i]
                val p2 = generatedArgb[i]
                val dr = abs(((p1 shr 16) and 0xFF) - ((p2 shr 16) and 0xFF))
                val dg = abs(((p1 shr 8) and 0xFF) - ((p2 shr 8) and 0xFF))
                val db = abs((p1 and 0xFF) - (p2 and 0xFF))
                val meanChannelDelta = (dr + dg + db) / (3.0 * 255.0)

                val isEdited = maskAlpha == null || maskAlpha[i] >= 128
                if (isEdited) {
                    editedCount++
                    editedDeltaSum += meanChannelDelta
                } else {
                    preservedCount++
                    preservedDeltaSum += meanChannelDelta
                }
            }

            val meanPreserved = if (preservedCount > 0) (preservedDeltaSum / preservedCount).toFloat() else 0f
            val meanEdited = if (editedCount > 0) (editedDeltaSum / editedCount).toFloat() else 0f
            val score = if (preservedCount > 0) {
                ((1f - meanPreserved) * 100f).coerceIn(0f, 100f)
            } else {
                0f
            }

            return PreservedVsEditedComparison(
                preservedPixelCount = preservedCount,
                editedPixelCount = editedCount,
                meanPreservedDelta = (meanPreserved * 1000f).roundToInt() / 1000f,
                meanEditedDelta = (meanEdited * 1000f).roundToInt() / 1000f,
                preservationScorePercent = (score * 10f).roundToInt() / 10f
            )
        }

        fun scaleAlphaMaskNearest(
            maskAlpha: IntArray,
            srcWidth: Int,
            srcHeight: Int,
            dstWidth: Int,
            dstHeight: Int
        ): IntArray {
            if (srcWidth == dstWidth && srcHeight == dstHeight && maskAlpha.size == dstWidth * dstHeight) {
                return maskAlpha
            }
            require(srcWidth > 0 && srcHeight > 0 && maskAlpha.size == srcWidth * srcHeight) {
                "Dimensões da máscara incompatíveis (${srcWidth}x${srcHeight} vs ${maskAlpha.size})."
            }
            val out = IntArray(dstWidth * dstHeight)
            for (y in 0 until dstHeight) {
                val sy = (y * srcHeight / dstHeight).coerceIn(0, srcHeight - 1)
                val rowSrc = sy * srcWidth
                val rowDst = y * dstWidth
                for (x in 0 until dstWidth) {
                    val sx = (x * srcWidth / dstWidth).coerceIn(0, srcWidth - 1)
                    out[rowDst + x] = maskAlpha[rowSrc + sx]
                }
            }
            return out
        }

        fun compareBitmapsByMask(
            original: Bitmap,
            generated: Bitmap,
            maskAlpha: IntArray?,
            maskWidth: Int? = null,
            maskHeight: Int? = null
        ): PreservedVsEditedComparison {
            val w = original.width
            val h = original.height
            val genScaled = if (generated.width != w || generated.height != h) {
                Bitmap.createScaledBitmap(generated, w, h, true)
            } else {
                generated
            }
            val origPx = IntArray(w * h)
            val genPx = IntArray(w * h)
            original.getPixels(origPx, 0, w, 0, 0, w, h)
            genScaled.getPixels(genPx, 0, w, 0, 0, w, h)
            if (genScaled !== generated) genScaled.recycle()

            val alignedMask = when {
                maskAlpha == null -> null
                maskAlpha.size == w * h -> maskAlpha
                maskWidth != null && maskHeight != null && maskAlpha.size == maskWidth * maskHeight ->
                    scaleAlphaMaskNearest(maskAlpha, maskWidth, maskHeight, w, h)
                else -> {
                    val side = kotlin.math.sqrt(maskAlpha.size.toDouble()).toInt()
                    if (side > 0 && side * side == maskAlpha.size) {
                        scaleAlphaMaskNearest(maskAlpha, side, side, w, h)
                    } else {
                        null
                    }
                }
            }
            return computePreservedVsEditedComparisonFromArgb(origPx, genPx, alignedMask)
        }
    }
}
