/*
 * Adapted from MagicWX (`com.qihao.open.rwkv.util.InpaintBlendUtils`) & Local Dream (`xororz/local-dream`).
 * Licenses: PolyForm Noncommercial License 1.0.0 (MagicWX) / CC BY-NC 4.0 (Local Dream).
 *
 * Performs two-pass 3-4 Chamfer distance transform + smoothstep feathering so
 * 512px inpaint/img2img outputs blend back seamlessly onto the original bitmap
 * without hard borders or leaking outside the painted/approved mask.
 */
package com.nexaforge.studio.engine.generation

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import kotlin.math.roundToInt

object InpaintBlendUtils {

    private const val ALPHA_MAP_MAX_DIM = 1024
    private const val MASK_PAINTED_MIN_ALPHA = 128
    private const val MASK_PAINTED_MIN_LUMA = 128

    private const val CHAMFER_STRAIGHT = 3
    private const val CHAMFER_DIAGONAL = 4

    private const val FEATHER_DIVISOR = 32
    private const val MIN_FEATHER_PX = 16

    @Volatile
    var nativeChamferDistanceProvider: ((IntArray, Int, Int) -> IntArray?)? = null

    fun blendInpaintResult(
        originalBitmap: Bitmap,
        cropRect: Rect,
        maskBitmap: Bitmap?,
        resultBitmap: Bitmap
    ): Bitmap {
        require(cropRect.width() > 0 && cropRect.height() > 0) { "cropRect inválido: $cropRect" }
        require(
            cropRect.left >= 0 && cropRect.top >= 0 &&
                cropRect.right <= originalBitmap.width && cropRect.bottom <= originalBitmap.height
        ) {
            "cropRect fora dos limites: $cropRect vs ${originalBitmap.width}x${originalBitmap.height}"
        }

        val composited = originalBitmap.copy(Bitmap.Config.ARGB_8888, true)
        val patch = if (resultBitmap.width == cropRect.width() && resultBitmap.height == cropRect.height()) {
            resultBitmap
        } else {
            Bitmap.createScaledBitmap(resultBitmap, cropRect.width(), cropRect.height(), true)
        }
        try {
            drawInpaintPatch(composited, patch, maskBitmap, cropRect.left, cropRect.top)
        } finally {
            if (patch !== resultBitmap) patch.recycle()
        }
        return composited
    }

    internal fun drawInpaintPatch(
        target: Bitmap,
        patch: Bitmap,
        mask: Bitmap?,
        left: Int,
        top: Int
    ) {
        val canvas = Canvas(target)
        val fade = FadeEdges(
            left = left > 0,
            top = top > 0,
            right = left + patch.width < target.width,
            bottom = top + patch.height < target.height
        )
        val alphaMap = mask?.let { buildFeatheredAlphaMap(it, patch.width, patch.height, fade) }
        if (alphaMap == null) {
            canvas.drawBitmap(patch, left.toFloat(), top.toFloat(), null)
            return
        }

        val maskedPatch = patch.copy(Bitmap.Config.ARGB_8888, true)
        maskedPatch.setHasAlpha(true)
        Canvas(maskedPatch).drawBitmap(
            alphaMap,
            null,
            Rect(0, 0, maskedPatch.width, maskedPatch.height),
            Paint(Paint.FILTER_BITMAP_FLAG).apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            }
        )
        canvas.drawBitmap(maskedPatch, left.toFloat(), top.toFloat(), null)
        alphaMap.recycle()
        maskedPatch.recycle()
    }

    private data class FadeEdges(
        val left: Boolean,
        val top: Boolean,
        val right: Boolean,
        val bottom: Boolean
    )

    private fun smoothstep(t: Float): Float = t * t * (3f - 2f * t)

    internal fun buildFeatheredAlphaMap(
        mask: Bitmap,
        patchW: Int,
        patchH: Int,
        fade: FadeEdges = FadeEdges(left = false, top = false, right = false, bottom = false)
    ): Bitmap? {
        val downscale = minOf(1f, ALPHA_MAP_MAX_DIM.toFloat() / maxOf(patchW, patchH).coerceAtLeast(1))
        val w = (patchW * downscale).roundToInt().coerceAtLeast(1)
        val h = (patchH * downscale).roundToInt().coerceAtLeast(1)
        val scaledMask = if (mask.width != w || mask.height != h) {
            Bitmap.createScaledBitmap(mask, w, h, true)
        } else {
            mask
        }
        val pixels = IntArray(w * h)
        scaledMask.getPixels(pixels, 0, w, 0, 0, w, h)
        if (scaledMask !== mask) scaledMask.recycle()

        val dist = chamferDistanceFromMask(pixels, w, h) ?: return null

        val featherPx = maxOf(MIN_FEATHER_PX, maxOf(patchW, patchH) / FEATHER_DIVISOR)
        val featherLow = (featherPx * downscale).coerceAtLeast(1f)
        val feather = featherLow * CHAMFER_STRAIGHT

        for (y in 0 until h) {
            for (x in 0 until w) {
                val i = y * w + x
                val maskOpacity = 1f - smoothstep((dist[i] / feather).coerceAtMost(1f))
                var edgePx = Int.MAX_VALUE
                if (fade.left) edgePx = minOf(edgePx, x)
                if (fade.top) edgePx = minOf(edgePx, y)
                if (fade.right) edgePx = minOf(edgePx, w - 1 - x)
                if (fade.bottom) edgePx = minOf(edgePx, h - 1 - y)
                val edgeOpacity = if (edgePx == Int.MAX_VALUE) {
                    1f
                } else {
                    smoothstep((edgePx / featherLow).coerceAtMost(1f))
                }
                val opacity = maskOpacity * edgeOpacity
                pixels[i] = ((opacity * 0xFF).roundToInt().coerceIn(0, 255) shl 24) or 0xFFFFFF
            }
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, w, 0, 0, w, h)
        }
    }

    fun computeChamferDistanceForMask(maskPixels: IntArray, w: Int, h: Int): IntArray? {
        return chamferDistanceFromMask(maskPixels, w, h)
    }

    internal fun chamferDistanceFromMask(maskPixels: IntArray, w: Int, h: Int): IntArray? {
        if (w <= 0 || h <= 0 || maskPixels.size < w * h) return null
        val nativeResult = runCatching { nativeChamferDistanceProvider?.invoke(maskPixels, w, h) }.getOrNull()
        if (nativeResult != null && nativeResult.size == maskPixels.size) {
            return nativeResult
        }

        val far = Int.MAX_VALUE / 2
        val dist = IntArray(maskPixels.size)
        var anyPainted = false
        for (i in dist.indices) {
            if (isMaskPainted(maskPixels[i])) {
                anyPainted = true
            } else {
                dist[i] = far
            }
        }
        if (!anyPainted) return null

        for (y in 0 until h) {
            for (x in 0 until w) {
                val i = y * w + x
                var d = dist[i]
                if (d == 0) continue
                if (x > 0) d = minOf(d, dist[i - 1] + CHAMFER_STRAIGHT)
                if (y > 0) {
                    d = minOf(d, dist[i - w] + CHAMFER_STRAIGHT)
                    if (x > 0) d = minOf(d, dist[i - w - 1] + CHAMFER_DIAGONAL)
                    if (x < w - 1) d = minOf(d, dist[i - w + 1] + CHAMFER_DIAGONAL)
                }
                dist[i] = d
            }
        }

        for (y in h - 1 downTo 0) {
            for (x in w - 1 downTo 0) {
                val i = y * w + x
                var d = dist[i]
                if (d == 0) continue
                if (x < w - 1) d = minOf(d, dist[i + 1] + CHAMFER_STRAIGHT)
                if (y < h - 1) {
                    d = minOf(d, dist[i + w] + CHAMFER_STRAIGHT)
                    if (x < w - 1) d = minOf(d, dist[i + w + 1] + CHAMFER_DIAGONAL)
                    if (x > 0) d = minOf(d, dist[i + w - 1] + CHAMFER_DIAGONAL)
                }
                dist[i] = d
            }
        }
        return dist
    }

    internal fun isMaskPainted(pixel: Int): Boolean {
        if ((pixel ushr 24) < MASK_PAINTED_MIN_ALPHA) return false
        val r = (pixel shr 16) and 0xFF
        val g = (pixel shr 8) and 0xFF
        val b = pixel and 0xFF
        return maxOf(r, g, b) >= MASK_PAINTED_MIN_LUMA
    }
}
