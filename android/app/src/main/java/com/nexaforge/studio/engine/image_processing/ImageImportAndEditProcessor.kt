package com.nexaforge.studio.engine.image_processing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.exifinterface.media.ExifInterface
import com.nexaforge.studio.core.storage.PrivateImageStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.roundToInt

enum class CropAspectPreset(val label: String, val ratioWidth: Int?, val ratioHeight: Int?) {
    SQUARE("1:1", 1, 1),
    PORTRAIT_4_5("4:5", 4, 5),
    LANDSCAPE_16_9("16:9", 16, 9),
    INSET_80("Central 80%", null, null)
}

data class PixelCropRect(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int
)

data class ExifTransformSpec(
    val rotationDegrees: Float,
    val flipHorizontal: Boolean,
    val flipVertical: Boolean
)

data class ImageTechnicalMetadata(
    val mimeType: String,
    val originalWidth: Int,
    val originalHeight: Int,
    val workingWidth: Int,
    val workingHeight: Int,
    val inSampleSize: Int,
    val exifOrientation: Int,
    val exifOrientationLabel: String,
    val cameraModel: String?,
    val capturedAt: String?
)

data class ImportedImageResult(
    val bitmap: Bitmap,
    val workingFile: File,
    val metadata: ImageTechnicalMetadata
)

object ImageEditMath {

    val SUPPORTED_MIME_TYPES: Set<String> = setOf(
        "image/jpeg",
        "image/jpg",
        "image/png",
        "image/webp",
        "image/heic",
        "image/heif"
    )

    fun normalizeMimeType(mimeType: String?): String? {
        if (mimeType.isNullOrBlank()) return null
        return mimeType.substringBefore(';').lowercase().trim().takeIf { it.isNotEmpty() }
    }

    fun isSupportedMimeType(mimeType: String?): Boolean {
        val normalized = normalizeMimeType(mimeType) ?: return false
        return SUPPORTED_MIME_TYPES.contains(normalized)
    }

    fun isAmbiguousOrGenericMimeType(mimeType: String?): Boolean {
        val normalized = normalizeMimeType(mimeType) ?: return true
        return normalized == "image/*" ||
            normalized == "application/octet-stream" ||
            normalized == "*/*"
    }

    fun calculateInSampleSize(
        rawWidth: Int,
        rawHeight: Int,
        maxEdgePx: Int = 2048
    ): Int {
        if (rawWidth <= 0 || rawHeight <= 0 || maxEdgePx <= 0) return 1
        var sampleSize = 1
        val maxRawEdge = max(rawWidth, rawHeight)
        while ((maxRawEdge / sampleSize) > maxEdgePx) {
            sampleSize *= 2
        }
        return sampleSize.coerceAtLeast(1)
    }

    fun exifOrientationToTransform(orientation: Int): ExifTransformSpec = when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> ExifTransformSpec(90f, flipHorizontal = false, flipVertical = false)
        ExifInterface.ORIENTATION_ROTATE_180 -> ExifTransformSpec(180f, flipHorizontal = false, flipVertical = false)
        ExifInterface.ORIENTATION_ROTATE_270 -> ExifTransformSpec(270f, flipHorizontal = false, flipVertical = false)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> ExifTransformSpec(0f, flipHorizontal = true, flipVertical = false)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> ExifTransformSpec(0f, flipHorizontal = false, flipVertical = true)
        ExifInterface.ORIENTATION_TRANSPOSE -> ExifTransformSpec(90f, flipHorizontal = true, flipVertical = false)
        ExifInterface.ORIENTATION_TRANSVERSE -> ExifTransformSpec(270f, flipHorizontal = true, flipVertical = false)
        else -> ExifTransformSpec(0f, flipHorizontal = false, flipVertical = false)
    }

    fun orientationLabel(orientation: Int): String = when (orientation) {
        ExifInterface.ORIENTATION_NORMAL -> "Normal (0°)"
        ExifInterface.ORIENTATION_ROTATE_90 -> "Rotacionada 90°"
        ExifInterface.ORIENTATION_ROTATE_180 -> "Rotacionada 180°"
        ExifInterface.ORIENTATION_ROTATE_270 -> "Rotacionada 270°"
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> "Espelhada H"
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> "Espelhada V"
        ExifInterface.ORIENTATION_TRANSPOSE -> "Transposta"
        ExifInterface.ORIENTATION_TRANSVERSE -> "Transversa"
        else -> "Normal (0°)"
    }

    fun computeCenterCropRect(
        imageWidth: Int,
        imageHeight: Int,
        preset: CropAspectPreset
    ): PixelCropRect {
        require(imageWidth > 1 && imageHeight > 1) { "Dimensões inválidas para recorte." }
        if (preset == CropAspectPreset.INSET_80) {
            val cropW = (imageWidth * 0.8f).roundToInt().coerceIn(1, imageWidth)
            val cropH = (imageHeight * 0.8f).roundToInt().coerceIn(1, imageHeight)
            val left = ((imageWidth - cropW) / 2).coerceAtLeast(0)
            val top = ((imageHeight - cropH) / 2).coerceAtLeast(0)
            return PixelCropRect(left, top, cropW, cropH)
        }

        val rw = preset.ratioWidth ?: 1
        val rh = preset.ratioHeight ?: 1
        val targetAspect = rw.toFloat() / rh.toFloat()
        val currentAspect = imageWidth.toFloat() / imageHeight.toFloat()

        val (cropW, cropH) = if (currentAspect > targetAspect) {
            val w = (imageHeight * targetAspect).roundToInt().coerceIn(1, imageWidth)
            w to imageHeight
        } else {
            val h = (imageWidth / targetAspect).roundToInt().coerceIn(1, imageHeight)
            imageWidth to h
        }
        val left = ((imageWidth - cropW) / 2).coerceAtLeast(0)
        val top = ((imageHeight - cropH) / 2).coerceAtLeast(0)
        return PixelCropRect(left, top, cropW, cropH)
    }
}

class ImageImportAndEditProcessor(
    private val privateImageStorage: PrivateImageStorage
) {

    suspend fun importFromUri(
        context: Context,
        projectId: String,
        uri: Uri,
        maxEdgePx: Int = 2048
    ): ImportedImageResult = withContext(Dispatchers.IO) {
        coroutineContext.ensureActive()

        val detectedMime = ImageEditMath.normalizeMimeType(resolveMimeType(context, uri))
        if (!ImageEditMath.isAmbiguousOrGenericMimeType(detectedMime) &&
            !ImageEditMath.isSupportedMimeType(detectedMime)
        ) {
            throw IllegalArgumentException(
                "Formato não suportado ($detectedMime). Use JPEG, PNG, WEBP ou HEIF."
            )
        }

        val tempSource = privateImageStorage.savePrivateBytes(
            projectId = projectId,
            folderName = "original",
            fileName = "source_import_tmp",
            bytes = ByteArray(0)
        )

        try {
            copyUriToFile(context, uri, tempSource)
            if (tempSource.length() <= 0L) {
                throw IOException("O arquivo selecionado está vazio ou não pôde ser lido.")
            }

            coroutineContext.ensureActive()

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(tempSource.absolutePath, bounds)

            val resolvedMime = ImageEditMath.normalizeMimeType(bounds.outMimeType) ?: detectedMime
            if (!ImageEditMath.isSupportedMimeType(resolvedMime) && (bounds.outWidth <= 0 || bounds.outHeight <= 0)) {
                throw IllegalArgumentException(
                    "Formato não suportado (${resolvedMime ?: "desconhecido"}). Use JPEG, PNG, WEBP ou HEIF."
                )
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                throw IllegalArgumentException("Arquivo de imagem inválido ou corrompido.")
            }

            val exif = runCatching { ExifInterface(tempSource.absolutePath) }.getOrNull()
            val orientation = exif?.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            ) ?: ExifInterface.ORIENTATION_NORMAL
            val cameraModel = exif?.getAttribute(ExifInterface.TAG_MODEL)?.trim()?.takeIf { it.isNotEmpty() }
            val capturedAt = exif?.getAttribute(ExifInterface.TAG_DATETIME)?.trim()?.takeIf { it.isNotEmpty() }

            val sampleSize = ImageEditMath.calculateInSampleSize(
                rawWidth = bounds.outWidth,
                rawHeight = bounds.outHeight,
                maxEdgePx = maxEdgePx
            )

            coroutineContext.ensureActive()

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeFile(tempSource.absolutePath, decodeOpts)
                ?: throw IOException("Falha ao decodificar imagem.")

            val oriented = applyExifOrientation(decoded, orientation)

            coroutineContext.ensureActive()

            val workingFile = writeBitmapToPrivateStorage(
                projectId = projectId,
                folderName = "original",
                fileName = "working_copy.png",
                bitmap = oriented
            )

            val metadata = ImageTechnicalMetadata(
                mimeType = resolvedMime ?: "image/*",
                originalWidth = bounds.outWidth,
                originalHeight = bounds.outHeight,
                workingWidth = oriented.width,
                workingHeight = oriented.height,
                inSampleSize = sampleSize,
                exifOrientation = orientation,
                exifOrientationLabel = ImageEditMath.orientationLabel(orientation),
                cameraModel = cameraModel,
                capturedAt = capturedAt
            )

            ImportedImageResult(
                bitmap = oriented,
                workingFile = workingFile,
                metadata = metadata
            )
        } finally {
            if (tempSource.exists()) {
                tempSource.delete()
            }
        }
    }

    suspend fun rotateClockwise90(source: Bitmap): Bitmap = withContext(Dispatchers.Default) {
        coroutineContext.ensureActive()
        val matrix = Matrix().apply { postRotate(90f) }
        Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    suspend fun cropWithPreset(source: Bitmap, preset: CropAspectPreset): Bitmap = withContext(Dispatchers.Default) {
        coroutineContext.ensureActive()
        val rect = ImageEditMath.computeCenterCropRect(source.width, source.height, preset)
        Bitmap.createBitmap(source, rect.left, rect.top, rect.width, rect.height)
    }

    suspend fun saveWorkingCopy(
        projectId: String,
        bitmap: Bitmap,
        fileName: String = "working_copy.png"
    ): File = withContext(Dispatchers.IO) {
        coroutineContext.ensureActive()
        writeBitmapToPrivateStorage(
            projectId = projectId,
            folderName = "original",
            fileName = fileName,
            bitmap = bitmap
        )
    }

    suspend fun loadBitmapFromPrivateFile(path: String): Bitmap? = withContext(Dispatchers.IO) {
        val file = File(path)
        if (!file.exists() || !file.isFile) return@withContext null
        BitmapFactory.decodeFile(file.absolutePath)
    }

    private suspend fun copyUriToFile(context: Context, uri: Uri, dest: File) {
        val resolver = context.contentResolver
        val openedStream = runCatching { resolver.openInputStream(uri) }.getOrNull()
        if (openedStream != null) {
            openedStream.use { input ->
                dest.outputStream().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                    }
                }
            }
            return
        }

        val pfd = runCatching { resolver.openFileDescriptor(uri, "r") }.getOrNull()
            ?: throw IOException("Não foi possível abrir o arquivo selecionado.")
        pfd.use { descriptor ->
            FileInputStream(descriptor.fileDescriptor).use { input ->
                dest.outputStream().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                    }
                }
            }
        }
    }

    private fun resolveMimeType(context: Context, uri: Uri): String? {
        val direct = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        if (!direct.isNullOrBlank()) return direct
        val ext = MimeTypeMap.getFileExtensionFromUrl(uri.toString())?.lowercase()
        return if (!ext.isNullOrBlank()) {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
        } else {
            null
        }
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val spec = ImageEditMath.exifOrientationToTransform(orientation)
        if (spec.rotationDegrees == 0f && !spec.flipHorizontal && !spec.flipVertical) {
            return bitmap
        }
        val matrix = Matrix()
        if (spec.flipHorizontal || spec.flipVertical) {
            matrix.postScale(
                if (spec.flipHorizontal) -1f else 1f,
                if (spec.flipVertical) -1f else 1f
            )
        }
        if (spec.rotationDegrees != 0f) {
            matrix.postRotate(spec.rotationDegrees)
        }
        val transformed = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (transformed !== bitmap) {
            bitmap.recycle()
        }
        return transformed
    }

    private fun writeBitmapToPrivateStorage(
        projectId: String,
        folderName: String,
        fileName: String,
        bitmap: Bitmap
    ): File {
        val baos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, baos)
        return privateImageStorage.savePrivateBytes(
            projectId = projectId,
            folderName = folderName,
            fileName = fileName,
            bytes = baos.toByteArray()
        )
    }
}
