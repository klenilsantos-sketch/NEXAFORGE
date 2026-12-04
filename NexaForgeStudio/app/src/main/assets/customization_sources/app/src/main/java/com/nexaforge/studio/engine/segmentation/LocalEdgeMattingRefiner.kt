package com.nexaforge.studio.engine.segmentation

import android.content.Context
import android.graphics.BitmapFactory
import com.nexaforge.studio.core.storage.PrivateImageStorage
import com.nexaforge.studio.domain.model.RegionMask
import com.nexaforge.studio.domain.model.SelectionPackage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.coroutines.coroutineContext

/**
 * IA 2 (Refinamento opcional de máscaras sem geração de imagem):
 * - Recebe SelectionPackage + imagem original + edições manuais + bloqueios.
 * - Preserva regiões marcadas como locked=true ou editable=false.
 * - Corrige bordas, vazamentos e buracos via matting bilateral guiado por luminância.
 * - Informa com transparência se o modelo opcional externo u2net_human_seg.onnx está instalado ou ausente.
 */
class LocalEdgeMattingRefiner(
    private val context: Context,
    private val privateImageStorage: PrivateImageStorage
) : MaskRefinementEngine {

    private val optionalRefinerFile = File(context.filesDir, "models/local_ai/u2net_human_seg.onnx")

    override fun isExternalRefinerModelInstalled(): Boolean = optionalRefinerFile.isFile

    override suspend fun refine(selectionPackage: SelectionPackage): MaskRefinementReport =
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

            val sourceBitmap = BitmapFactory.decodeFile(sourceFile.absolutePath)
                ?: throw IOException("Falha ao carregar imagem original para refino IA 2.")

            val nextVersion = selectionPackage.version + 1
            val folder = "masks_v$nextVersion"
            val onnxInstalled = isExternalRefinerModelInstalled()
            val logs = mutableListOf<String>()

            logs += if (onnxInstalled) {
                "Arquivo u2net_human_seg.onnx presente em models/local_ai/ (sem runtime ONNX vinculado ao APK; executando refino determinístico de bordas por luminância)."
            } else {
                "u2net_human_seg.onnx ausente em models/local_ai/; executando refinador local determinístico de bordas e fechamento de buracos."
            }

            try {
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
                    val metrics = MaskOperations.refineEdgesGuidedByLuminance(
                        alpha = alpha,
                        luminance = lum,
                        width = w,
                        height = h
                    )

                    val refinedFile = BitmapMaskCodec.saveAlphaMaskPng(
                        privateImageStorage = privateImageStorage,
                        projectId = selectionPackage.projectId,
                        folder = folder,
                        fileName = "mask_refined_${mask.regionId}.png",
                        alpha = metrics.refinedAlpha,
                        width = w,
                        height = h
                    )

                    val totalPixels = (w * h).coerceAtLeast(1).toFloat()
                    val changedPct = (metrics.changedPixelsCount / totalPixels) * 100f
                    val refinedConf = (mask.confidence + if (metrics.holesClosedCount > 0) 0.02f else 0f)
                        .coerceIn(0f, 1f)

                    updatedConfidence[mask.regionId] = refinedConf
                    updatedMasks += mask.copy(
                        maskPath = refinedFile.absolutePath,
                        coverageFraction = metrics.coverageAfter,
                        confidence = refinedConf
                    )
                    diffs += RegionRefinementDiff(
                        regionId = mask.regionId,
                        label = mask.label,
                        skippedBecauseLocked = false,
                        coverageBefore = metrics.coverageBefore,
                        coverageAfter = metrics.coverageAfter,
                        changedPixelsPercent = changedPct,
                        holesClosedCount = metrics.holesClosedCount,
                        note = "Bordas suavizadas por luminância e ${metrics.holesClosedCount} buracos internos fechados."
                    )
                    logs += "[${mask.label}] v$nextVersion salva: ${String.format("%.2f", changedPct)}% pixels ajustados, ${metrics.holesClosedCount} buracos fechados."
                }

                val afterPackage = selectionPackage.copy(
                    masks = updatedMasks,
                    confidenceByRegion = updatedConfidence,
                    version = nextVersion,
                    approved = false,
                    engineSummary = if (onnxInstalled) {
                        "IA 2: Refino local + u2net_human_seg detectado (sem geração)"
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
                    engineUsed = "LocalEdgeMattingRefiner (luminance-guided + morphological cleanup)",
                    externalOnnxInstalled = onnxInstalled,
                    regionDiffs = diffs,
                    logs = logs
                )
            } finally {
                sourceBitmap.recycle()
            }
        }

    override suspend fun unload() {
        // Sem buffers nativos persistentes para descarregar
    }
}
