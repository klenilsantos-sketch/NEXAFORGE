package com.nexaforge.studio

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nexaforge.studio.core.storage.PrivateImageStorage
import com.nexaforge.studio.engine.image_processing.CropAspectPreset
import com.nexaforge.studio.engine.image_processing.ImageImportAndEditProcessor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class ImageImportAndEditorTest {

    private lateinit var context: Context
    private lateinit var tempDir: File
    private lateinit var storage: PrivateImageStorage
    private lateinit var processor: ImageImportAndEditProcessor

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        tempDir = File(context.cacheDir, "test_etapa4_${System.nanoTime()}").apply { mkdirs() }
        storage = PrivateImageStorage(File(tempDir, "projects"))
        processor = ImageImportAndEditProcessor(storage)
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    fun importLargeJpegWithExif90_downsamplesAndRotatesCorrectly() = runTest {
        val rawFile = File(tempDir, "large_portrait.jpg")
        val rawBitmap = Bitmap.createBitmap(4200, 2100, Bitmap.Config.ARGB_8888)
        rawFile.outputStream().use { out ->
            rawBitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
        }
        rawBitmap.recycle()

        val exif = ExifInterface(rawFile.absolutePath)
        exif.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
        exif.saveAttributes()

        val imported = processor.importFromUri(
            context = context,
            projectId = "proj-exif",
            uri = Uri.fromFile(rawFile),
            maxEdgePx = 2048
        )

        assertEquals(4, imported.metadata.inSampleSize)
        assertEquals(ExifInterface.ORIENTATION_ROTATE_90, imported.metadata.exifOrientation)
        // Rotated 90 degrees swaps width and height
        assertTrue(imported.bitmap.height > imported.bitmap.width)
        assertTrue(imported.workingFile.exists())

        val cropped = processor.cropWithPreset(imported.bitmap, CropAspectPreset.SQUARE)
        assertEquals(cropped.width, cropped.height)

        val rotated = processor.rotateClockwise90(cropped)
        assertEquals(cropped.height, rotated.width)
    }

    @Test
    fun importSupportsPngAndWebpFormats() = runTest {
        val pngFile = File(tempDir, "sample.png")
        val webpFile = File(tempDir, "sample.webp")
        val bmp = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888)
        pngFile.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        @Suppress("DEPRECATION")
        webpFile.outputStream().use { bmp.compress(Bitmap.CompressFormat.WEBP, 90, it) }
        bmp.recycle()

        val pngRes = processor.importFromUri(context, "proj-fmt", Uri.fromFile(pngFile))
        val webpRes = processor.importFromUri(context, "proj-fmt", Uri.fromFile(webpFile))
        assertEquals(640, pngRes.metadata.workingWidth)
        assertEquals(640, webpRes.metadata.workingWidth)
    }

    @Test(expected = IllegalArgumentException::class)
    fun importRejectsUnsupportedFormat() = runTest {
        val badFile = File(tempDir, "document.pdf").apply { writeText("not an image") }
        processor.importFromUri(context, "proj-bad", Uri.fromFile(badFile))
    }

    @Test
    fun importTask_respectsCoroutineCancellation() = runTest {
        val rawFile = File(tempDir, "cancel_test.png")
        val bmp = Bitmap.createBitmap(1200, 1200, Bitmap.Config.ARGB_8888)
        rawFile.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()

        val job = async {
            processor.importFromUri(context, "proj-cancel", Uri.fromFile(rawFile))
        }
        job.cancelAndJoin()
        assertTrue(job.isCancelled)
    }
}
