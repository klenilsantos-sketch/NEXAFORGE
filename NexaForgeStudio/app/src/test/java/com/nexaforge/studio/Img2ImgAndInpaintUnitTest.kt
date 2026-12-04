package com.nexaforge.studio

import com.nexaforge.studio.domain.model.GenerationMode
import com.nexaforge.studio.domain.model.GenerationRequest
import com.nexaforge.studio.domain.model.LocalDreamWireProtocol
import com.nexaforge.studio.engine.generation.AlphaLayer
import com.nexaforge.studio.engine.generation.GenerationRequestMapper
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Img2ImgAndInpaintUnitTest {

    @Test
    fun requestValidateAndWireProtocol_supportImg2ImgAndInpaintFields() {
        val missingImage = GenerationRequest(
            mode = GenerationMode.IMG2IMG,
            promptPositive = "enhance lighting",
            width = 384,
            height = 384
        )
        assertNotNull(missingImage.validate())

        val missingMask = missingImage.copy(
            mode = GenerationMode.INPAINT,
            inputImageBase64 = "QUJD"
        )
        assertNotNull(missingMask.validate())

        val validInpaint = missingMask.copy(
            maskBase64 = "WFla",
            denoiseStrength = 0.72f
        )
        assertNull(validInpaint.validate())

        val wireJson = JSONObject(LocalDreamWireProtocol.buildGeneratePayload(validInpaint))
        assertEquals("QUJD", wireJson.getString("image"))
        assertEquals("WFla", wireJson.getString("mask"))
        assertEquals(0.72, wireJson.getDouble("denoise_strength"), 0.01)
    }

    @Test
    fun combineRegionAlphaLayers_zerosOutLockedRegionsAndBuildsOpaqueGrayscale() {
        // 4x1 strip: px 0..1 unlocked editable, px 2..3 locked face (must stay preserved = 0)
        val editablePerson = AlphaLayer(
            alpha = intArrayOf(255, 255, 255, 255),
            locked = false
        )
        val lockedFace = AlphaLayer(
            alpha = intArrayOf(0, 0, 255, 255),
            locked = true
        )

        val combined = GenerationRequestMapper.combineRegionAlphaLayers(
            layers = listOf(editablePerson, lockedFace),
            width = 4,
            height = 1
        )
        assertEquals(listOf(255, 255, 0, 0), combined.toList())

        val grayscaleArgb = GenerationRequestMapper.buildGrayscaleMaskArgbPixels(combined)
        // Must have alpha=255 and RGB=(255,255,255) for edit, RGB=(0,0,0) for preserve
        assertEquals(0xFFFFFFFF.toInt(), grayscaleArgb[0])
        assertEquals(0xFFFFFFFF.toInt(), grayscaleArgb[1])
        assertEquals(0xFF000000.toInt(), grayscaleArgb[2])
        assertEquals(0xFF000000.toInt(), grayscaleArgb[3])
    }

    @Test
    fun computePreservedVsEditedComparison_measuresPreservedFidelityAgainstEditedRegion() {
        val original = intArrayOf(
            0xFF202020.toInt(), // edited pixel
            0xFF202020.toInt(), // edited pixel
            0xFF103050.toInt(), // preserved pixel
            0xFF103050.toInt()  // preserved pixel
        )
        val generated = intArrayOf(
            0xFFF0F0F0.toInt(), // strongly changed inside mask
            0xFFE0E0E0.toInt(), // strongly changed inside mask
            0xFF103050.toInt(), // identical inside preserved area
            0xFF103050.toInt()  // identical inside preserved area
        )
        val mask = intArrayOf(255, 255, 0, 0)

        val cmp = GenerationRequestMapper.computePreservedVsEditedComparisonFromArgb(
            originalArgb = original,
            generatedArgb = generated,
            maskAlpha = mask
        )
        assertEquals(2, cmp.preservedPixelCount)
        assertEquals(2, cmp.editedPixelCount)
        assertEquals(0f, cmp.meanPreservedDelta, 0.001f)
        assertEquals(100f, cmp.preservationScorePercent, 0.1f)
        assertTrue(cmp.meanEditedDelta > 0.7f)
        assertFalse(cmp.meanPreservedDelta > 0.01f)
    }

    @Test
    fun scaleAlphaMaskNearest_resizesMaskAcrossDistinctDimensionsPreservingLockedZeros() {
        // Máscara 2x2: metade esquerda editável (255), metade direita travada (0)
        val srcMask = intArrayOf(
            255, 0,
            255, 0
        )
        val scaled = GenerationRequestMapper.scaleAlphaMaskNearest(
            maskAlpha = srcMask,
            srcWidth = 2,
            srcHeight = 2,
            dstWidth = 4,
            dstHeight = 4
        )
        assertEquals(16, scaled.size)
        for (y in 0 until 4) {
            assertEquals(255, scaled[y * 4 + 0])
            assertEquals(255, scaled[y * 4 + 1])
            assertEquals(0, scaled[y * 4 + 2])
            assertEquals(0, scaled[y * 4 + 3])
        }
    }
}
