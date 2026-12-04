package com.nexaforge.studio

import androidx.exifinterface.media.ExifInterface
import com.nexaforge.studio.engine.image_processing.CropAspectPreset
import com.nexaforge.studio.engine.image_processing.ImageEditMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageEditMathTest {

    @Test
    fun supportedMimeTypes_acceptsStandardFormatsAndRejectsInvalidOnes() {
        assertTrue(ImageEditMath.isSupportedMimeType("image/jpeg"))
        assertTrue(ImageEditMath.isSupportedMimeType("image/jpeg; charset=utf-8"))
        assertTrue(ImageEditMath.isSupportedMimeType("image/png"))
        assertTrue(ImageEditMath.isSupportedMimeType("image/webp"))
        assertTrue(ImageEditMath.isSupportedMimeType("image/heic"))
        assertFalse(ImageEditMath.isSupportedMimeType("image/svg+xml"))
        assertFalse(ImageEditMath.isSupportedMimeType("application/pdf"))
        assertFalse(ImageEditMath.isSupportedMimeType(null))
        assertTrue(ImageEditMath.isAmbiguousOrGenericMimeType(null))
        assertTrue(ImageEditMath.isAmbiguousOrGenericMimeType("image/*"))
        assertTrue(ImageEditMath.isAmbiguousOrGenericMimeType("application/octet-stream"))
        assertFalse(ImageEditMath.isAmbiguousOrGenericMimeType("application/pdf"))
    }

    @Test
    fun calculateInSampleSize_downsamplesVeryLargeImagesSafely() {
        assertEquals(1, ImageEditMath.calculateInSampleSize(1024, 768, maxEdgePx = 2048))
        assertEquals(2, ImageEditMath.calculateInSampleSize(4000, 3000, maxEdgePx = 2048))
        assertEquals(4, ImageEditMath.calculateInSampleSize(8000, 6000, maxEdgePx = 2048))
    }

    @Test
    fun exifOrientationToTransform_mapsRotationsAndFlipsAccurately() {
        val rot90 = ImageEditMath.exifOrientationToTransform(ExifInterface.ORIENTATION_ROTATE_90)
        assertEquals(90f, rot90.rotationDegrees, 0.01f)
        assertFalse(rot90.flipHorizontal)

        val rot270 = ImageEditMath.exifOrientationToTransform(ExifInterface.ORIENTATION_ROTATE_270)
        assertEquals(270f, rot270.rotationDegrees, 0.01f)

        val flipH = ImageEditMath.exifOrientationToTransform(ExifInterface.ORIENTATION_FLIP_HORIZONTAL)
        assertTrue(flipH.flipHorizontal)
    }

    @Test
    fun computeCenterCropRect_maintainsTargetAspectWithinImageBounds() {
        val square = ImageEditMath.computeCenterCropRect(1600, 1200, CropAspectPreset.SQUARE)
        assertEquals(1200, square.width)
        assertEquals(1200, square.height)
        assertEquals(200, square.left)
        assertEquals(0, square.top)

        val portrait = ImageEditMath.computeCenterCropRect(1000, 1000, CropAspectPreset.PORTRAIT_4_5)
        assertEquals(800, portrait.width)
        assertEquals(1000, portrait.height)
    }
}
