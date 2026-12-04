package com.nexaforge.studio

import com.nexaforge.studio.domain.usecase.RefineSelectionUseCase
import com.nexaforge.studio.engine.segmentation.BrushStrokePoint
import com.nexaforge.studio.engine.segmentation.MaskOperations
import com.nexaforge.studio.engine.segmentation.MaskRefinementOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MaskOperationsAndRefinementUnitTest {

    @Test
    fun brushAddAndErase_modifiesTargetRegionAlphaBuffer() {
        val w = 32
        val h = 32
        val blank = IntArray(w * h) { 0 }

        val painted = MaskOperations.applyBrushStrokes(
            alpha = blank,
            width = w,
            height = h,
            strokes = listOf(BrushStrokePoint(0.5f, 0.5f)),
            radiusPx = 6f,
            isAdd = true
        )
        assertTrue(MaskOperations.computeCoverageFraction(painted) > 0.05f)
        assertEquals(255, painted[(h / 2) * w + (w / 2)])

        val erased = MaskOperations.applyBrushStrokes(
            alpha = painted,
            width = w,
            height = h,
            strokes = listOf(BrushStrokePoint(0.5f, 0.5f)),
            radiusPx = 8f,
            isAdd = false
        )
        assertEquals(0, erased[(h / 2) * w + (w / 2)])
        assertEquals(0f, MaskOperations.computeCoverageFraction(erased), 0.001f)
    }

    @Test
    fun expandContractSmoothAndInvert_behaveMathematically() {
        val w = 16
        val h = 16
        val centerBox = IntArray(w * h) { 0 }
        for (y in 6..9) {
            for (x in 6..9) {
                centerBox[y * w + x] = 255
            }
        }
        val baseCov = MaskOperations.computeCoverageFraction(centerBox)

        val expanded = MaskOperations.expandMask(centerBox, w, h, radiusPx = 2)
        assertTrue(MaskOperations.computeCoverageFraction(expanded) > baseCov)

        val contracted = MaskOperations.contractMask(centerBox, w, h, radiusPx = 1)
        assertTrue(MaskOperations.computeCoverageFraction(contracted) < baseCov)

        val smoothed = MaskOperations.smoothMask(centerBox, w, h, radiusPx = 1)
        assertTrue(smoothed[5 * w + 6] in 1..254)

        val inverted = MaskOperations.invertMask(centerBox)
        assertEquals(255, inverted[0])
        assertEquals(0, inverted[7 * w + 7])
    }

    @Test
    fun refineEdgesGuidedByLuminance_closesInternalHoleAndCleansIsolatedNoise() {
        val w = 16
        val h = 16
        val alpha = IntArray(w * h) { 0 }
        val luma = IntArray(w * h) { 40 }

        // Bloco de primeiro plano sólido (4..11, 4..11) com luminância consistente
        for (y in 4..11) {
            for (x in 4..11) {
                alpha[y * w + x] = 255
                luma[y * w + x] = 200
            }
        }
        // Buraco interno pontual em (7,7) e ilha isolada fora em (1,1)
        alpha[7 * w + 7] = 0
        alpha[1 * w + 1] = 255

        val metrics = MaskOperations.refineEdgesGuidedByLuminance(alpha, luma, w, h)
        assertTrue("Deveria fechar ao menos 1 buraco interno", metrics.holesClosedCount >= 1)
        assertTrue("Pixel do buraco interno deve ser preenchido", metrics.refinedAlpha[7 * w + 7] >= 180)
        assertTrue("Ruído isolado fora da máscara deve ser limpo", metrics.refinedAlpha[1 * w + 1] <= 48)

        val keepHoles = MaskOperations.refineEdgesGuidedByLuminance(
            alpha = alpha,
            luminance = luma,
            width = w,
            height = h,
            options = MaskRefinementOptions(edgeFeatherRadius = 2, closeHoles = false, cleanIsolatedNoise = false)
        )
        assertEquals(0, keepHoles.holesClosedCount)
    }

    @Test
    fun subtractLockedMasks_removesLockedAreaAndSafetyMarginPixels() {
        val w = 16
        val h = 16
        val target = IntArray(w * h) { 255 }
        val locked = IntArray(w * h) { 0 }
        for (y in 6..9) {
            for (x in 6..9) {
                locked[y * w + x] = 255
            }
        }

        val (cleaned, prevented) = MaskOperations.subtractLockedMasks(
            alpha = target,
            lockedAlphas = listOf(locked),
            safetyMarginPx = 1,
            width = w,
            height = h
        )
        assertTrue("Deveria bloquear ao menos a área travada + margem", prevented >= 36)
        assertEquals(0, cleaned[7 * w + 7])
        assertEquals(0, cleaned[5 * w + 5])
        assertEquals(255, cleaned[0])
    }

    @Test
    fun refineSelectionUseCase_provesNoGeneratorDependency() {
        assertTrue(RefineSelectionUseCase.GENERATOR_FORBIDDEN)
        val ctorParams = RefineSelectionUseCase::class.java.constructors.first().parameterTypes
        assertFalse(ctorParams.any { it.simpleName.contains("Generation", ignoreCase = true) })
        assertFalse(
            RefineSelectionUseCase::class.java.declaredMethods.any {
                it.name.contains("generate", ignoreCase = true)
            }
        )
    }
}

