package com.nexaforge.studio

import com.nexaforge.studio.prompt.PromptSnapshot
import com.nexaforge.studio.prompt.PromptUndoRedoStack
import com.nexaforge.studio.prompt.PromptWeightEditor
import com.nexaforge.studio.prompt.SavedPromptEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptWeightEditorUnitTest {

    @Test
    fun weightsZeroSevenOneZeroAndOneThree_serializeOnlySelectedSpanAndRoundTripCleanly() {
        val initial = "portrait, detailed eyes, soft lighting"

        // Seleciona "detailed eyes" e aplica peso 1.3
        val eyesStart = initial.indexOf("detailed eyes")
        val eyesEnd = eyesStart + "detailed eyes".length
        val eyesSel = PromptWeightEditor.resolveSelection(initial, eyesStart, eyesEnd)
        assertNotNull(eyesSel)
        eyesSel!!
        assertEquals("detailed eyes", eyesSel.cleanText)
        assertEquals(1.0f, eyesSel.currentWeight, 0.001f)

        val after13 = PromptWeightEditor.applyWeightToSelection(initial, eyesSel, 1.3f)
        assertEquals("portrait, (detailed eyes:1.3), soft lighting", after13)

        // Seleciona "soft lighting" e aplica peso 0.7 (sem afetar "detailed eyes")
        val lightStart = after13.indexOf("soft lighting")
        val lightEnd = lightStart + "soft lighting".length
        val lightSel = PromptWeightEditor.resolveSelection(after13, lightStart, lightEnd)!!
        val after07 = PromptWeightEditor.applyWeightToSelection(after13, lightSel, 0.7f)
        assertEquals("portrait, (detailed eyes:1.3), (soft lighting:0.7)", after07)

        // Tocar dentro de "(detailed eyes:1.3)" e voltar para neutro 1.0 remove o wrapper apenas desse trecho
        val cursorInsideEyes = after07.indexOf("eyes")
        val reResolvedEyes = PromptWeightEditor.resolveSelection(after07, cursorInsideEyes, cursorInsideEyes)!!
        assertEquals("detailed eyes", reResolvedEyes.cleanText)
        assertEquals(1.3f, reResolvedEyes.currentWeight, 0.001f)

        val after10 = PromptWeightEditor.applyWeightToSelection(after07, reResolvedEyes, 1.0f)
        assertEquals("portrait, detailed eyes, (soft lighting:0.7)", after10)
    }

    @Test
    fun steppingParsingBracketsAndUndoRedo_behaveDeterministically() {
        assertEquals(0.8f, PromptWeightEditor.stepWeight(0.7f, 0.1f), 0.001f)
        assertEquals(0.1f, PromptWeightEditor.stepWeight(0.1f, -0.5f), 0.001f)
        assertEquals(2.0f, PromptWeightEditor.stepWeight(2.0f, 0.4f), 0.001f)

        assertEquals(1.3f, PromptWeightEditor.parseWeightInput("1,3")!!, 0.001f)
        assertEquals(0.7f, PromptWeightEditor.parseWeightInput("0.7")!!, 0.001f)
        assertNull(PromptWeightEditor.parseWeightInput("abc"))

        val bracketPrompt = "portrait, [soft lighting], (sharp focus)"
        val segments = PromptWeightEditor.listCommaSegments(bracketPrompt)
        assertEquals(3, segments.size)
        assertEquals(0.9f, segments[1].currentWeight, 0.001f)
        assertEquals(1.1f, segments[2].currentWeight, 0.001f)

        val summary = PromptWeightEditor.formatWeightsSummary("portrait, (detailed eyes:1.3), (soft lighting:0.7)")
        assertEquals("detailed eyes:1.3, soft lighting:0.7", summary)

        // Histórico JSON serializa e desserializa sem perda
        val encoded = PromptWeightEditor.encodeHistoryJson(
            listOf(SavedPromptEntry("portrait, (eyes:1.3)", "blurry", 123456L))
        )
        val decoded = PromptWeightEditor.decodeHistoryJson(encoded)
        assertEquals(1, decoded.size)
        assertEquals("portrait, (eyes:1.3)", decoded.first().positive)
        assertEquals("blurry", decoded.first().negative)

        // Undo / Redo
        val stack = PromptUndoRedoStack()
        val s0 = PromptSnapshot("portrait, detailed eyes", "blurry")
        val s1 = PromptSnapshot("portrait, (detailed eyes:1.3)", "blurry")
        stack.reset(s0)
        assertFalse(stack.canUndo)
        stack.record(s1)
        assertTrue(stack.canUndo)
        assertEquals(s0, stack.undo())
        assertTrue(stack.canRedo)
        assertEquals(s1, stack.redo())
    }
}
