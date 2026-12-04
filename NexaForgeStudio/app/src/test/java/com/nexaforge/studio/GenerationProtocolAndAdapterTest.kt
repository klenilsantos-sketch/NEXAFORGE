package com.nexaforge.studio

import com.nexaforge.studio.domain.model.EngineCapabilities
import com.nexaforge.studio.domain.model.GenerationMode
import com.nexaforge.studio.domain.model.GenerationRequest
import com.nexaforge.studio.domain.model.LocalDreamWireProtocol
import com.nexaforge.studio.domain.model.SseEventParsed
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GenerationProtocolAndAdapterTest {

    @Test
    fun generationRequestValidate_enforcesPromptResolutionMultiplesCpuCapStepsAndCfg() {
        val valid = GenerationRequest(
            promptPositive = "mountain landscape, soft morning light",
            width = 384,
            height = 384,
            steps = 12,
            cfg = 7.0f
        )
        assertNull(valid.validate(maxCpuEdgePx = 512))

        val blankPrompt = valid.copy(promptPositive = "   ")
        assertNotNull(blankPrompt.validate())

        val nonMultipleOf8 = valid.copy(width = 380)
        assertTrue(nonMultipleOf8.validate()?.contains("múltiplos de 8") == true)

        val aboveCpuCap = valid.copy(width = 768, height = 768)
        assertTrue(aboveCpuCap.validate(maxCpuEdgePx = 512)?.contains("512x512") == true)

        val invalidSteps = valid.copy(steps = 0)
        assertTrue(invalidSteps.validate()?.contains("Steps") == true)

        val invalidCfg = valid.copy(cfg = 25f)
        assertTrue(invalidCfg.validate()?.contains("CFG") == true)
    }

    @Test
    fun wireProtocolBuildGeneratePayload_serializesExpectedJsonKeys() {
        val req = GenerationRequest(
            promptPositive = "studio portrait, crisp focus",
            promptNegative = "blurry, watermark",
            width = 384,
            height = 384,
            steps = 12,
            cfg = 7.5f,
            seed = 12345L,
            scheduler = "dpm_karras",
            denoiseStrength = 0.65f
        )

        val jsonText = LocalDreamWireProtocol.buildGeneratePayload(req)
        val json = JSONObject(jsonText)

        assertEquals("studio portrait, crisp focus", json.getString("prompt"))
        assertEquals("blurry, watermark", json.getString("negative_prompt"))
        assertEquals(384, json.getInt("width"))
        assertEquals(384, json.getInt("height"))
        assertEquals(12, json.getInt("steps"))
        assertEquals(7.5, json.getDouble("cfg"), 0.01)
        assertEquals(12345L, json.getLong("seed"))
        assertEquals("dpm_karras", json.getString("scheduler"))
        assertEquals(0.65, json.getDouble("denoise_strength"), 0.01)
        assertFalse(json.getBoolean("use_opencl"))
        assertFalse(json.has("image"))
        assertFalse(json.has("mask"))
    }

    @Test
    fun wireProtocolParseSseEvent_handlesProgressCompleteErrorAndMalformedJson() {
        val progress = LocalDreamWireProtocol.parseSseEvent(
            eventName = "progress",
            dataJson = """{"step":6,"total_steps":12}"""
        )
        assertTrue(progress is SseEventParsed.Progress)
        progress as SseEventParsed.Progress
        assertEquals(6, progress.step)
        assertEquals(12, progress.totalSteps)
        assertEquals(0.5f, progress.fraction, 0.001f)

        val complete = LocalDreamWireProtocol.parseSseEvent(
            eventName = "complete",
            dataJson = """{"image":"QUJD","format":"png","generation_time_ms":4200,"width":384,"height":384}"""
        )
        assertTrue(complete is SseEventParsed.Complete)
        complete as SseEventParsed.Complete
        assertEquals("QUJD", complete.imageBase64)
        assertEquals("png", complete.format)
        assertEquals(4200L, complete.durationMillis)
        assertEquals(384, complete.width)
        assertEquals(384, complete.height)

        val error = LocalDreamWireProtocol.parseSseEvent(
            eventName = "error",
            dataJson = """{"message":"OOM during UNet pass"}"""
        )
        assertTrue(error is SseEventParsed.Error)
        assertEquals("OOM during UNet pass", (error as SseEventParsed.Error).message)

        assertNull(LocalDreamWireProtocol.parseSseEvent("progress", "not-valid-json"))
        assertNull(LocalDreamWireProtocol.parseSseEvent("progress", "{broken: [1, 2]}"))
        assertNull(LocalDreamWireProtocol.parseSseEvent("unknown_event", """{"ok":true}"""))
    }

    @Test
    fun engineCapabilitiesCanGenerateNow_requiresInstalledModelsEvenWithBinaryAndTokenizer() {
        val withoutWeights = EngineCapabilities(
            backendName = "MNN SD 1.5 CPU",
            supportedModes = listOf(GenerationMode.TXT2IMG),
            supportedSchedulers = LocalDreamWireProtocol.SUPPORTED_SCHEDULERS,
            maxWidth = 512,
            maxHeight = 512,
            cpuOnly = true,
            nativeExecutablePresent = true,
            tokenizerAssetPresent = true,
            installedModelIds = emptyList(),
            missingRequirements = listOf("Pesos SD 1.5 ausentes")
        )
        assertFalse(withoutWeights.canGenerateNow)

        val withWeights = withoutWeights.copy(
            installedModelIds = listOf("sd15-cpu-default"),
            missingRequirements = emptyList()
        )
        assertTrue(withWeights.canGenerateNow)
    }
}
