package com.nexaforge.studio.engine.segmentation

import android.graphics.Bitmap
import android.graphics.Color
import com.nexaforge.studio.core.storage.PrivateImageStorage
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.roundToInt

/**
 * Conversor Android Bitmap <-> buffer alfa/luminância utilizado por edições manuais e refinamento IA 2.
 */
object BitmapMaskCodec {

    fun extractAlphaArray(maskBitmap: Bitmap): IntArray {
        val w = maskBitmap.width
        val h = maskBitmap.height
        val pixels = IntArray(w * h)
        maskBitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        return IntArray(pixels.size) { i -> Color.alpha(pixels[i]) }
    }

    fun extractLuminanceArray(sourceBitmap: Bitmap, targetWidth: Int, targetHeight: Int): IntArray {
        val scaled = if (sourceBitmap.width != targetWidth || sourceBitmap.height != targetHeight) {
            Bitmap.createScaledBitmap(sourceBitmap, targetWidth, targetHeight, true)
        } else {
            sourceBitmap
        }
        val pixels = IntArray(targetWidth * targetHeight)
        scaled.getPixels(pixels, 0, targetWidth, 0, 0, targetWidth, targetHeight)
        if (scaled !== sourceBitmap) {
            scaled.recycle()
        }
        return IntArray(pixels.size) { i ->
            val p = pixels[i]
            val r = Color.red(p)
            val g = Color.green(p)
            val b = Color.blue(p)
            (0.299f * r + 0.587f * g + 0.114f * b).roundToInt().coerceIn(0, 255)
        }
    }

    fun alphaArrayToBitmap(alpha: IntArray, width: Int, height: Int): Bitmap {
        val pixels = IntArray(alpha.size) { i -> Color.argb(alpha[i].coerceIn(0, 255), 255, 255, 255) }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }

    fun saveAlphaMaskPng(
        privateImageStorage: PrivateImageStorage,
        projectId: String,
        folder: String,
        fileName: String,
        alpha: IntArray,
        width: Int,
        height: Int
    ): File {
        val bmp = alphaArrayToBitmap(alpha, width, height)
        return try {
            val baos = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.PNG, 100, baos)
            privateImageStorage.savePrivateBytes(
                projectId = projectId,
                folderName = folder,
                fileName = fileName,
                bytes = baos.toByteArray()
            )
        } finally {
            bmp.recycle()
        }
    }
}
