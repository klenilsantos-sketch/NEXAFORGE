package com.nexaforge.studio

import com.nexaforge.studio.domain.model.BackendParameterLimits
import com.nexaforge.studio.domain.model.BackendRuntimeState
import com.nexaforge.studio.domain.model.EngineCapabilities
import com.nexaforge.studio.domain.model.GenerationMode
import com.nexaforge.studio.domain.model.GenerationProgress
import com.nexaforge.studio.domain.model.GenerationRequest
import com.nexaforge.studio.domain.model.GenerationResult
import com.nexaforge.studio.domain.model.LoadResult
import com.nexaforge.studio.domain.model.LocalDreamWireProtocol
import com.nexaforge.studio.domain.model.PreservedVsEditedComparison
import com.nexaforge.studio.domain.model.RegionCategory
import com.nexaforge.studio.domain.model.RegionMask
import com.nexaforge.studio.domain.model.SelectionPackage
import com.nexaforge.studio.domain.usecase.GenerateImageUseCase
import com.nexaforge.studio.domain.usecase.RunSelectionUseCase
import com.nexaforge.studio.engine.generation.ImageGenerationEngine
import com.nexaforge.studio.engine.orchestration.AiPipelineCoordinator
import com.nexaforge.studio.engine.orchestration.EngineResourceManager
import com.nexaforge.studio.engine.orchestration.Ia2PostGenerationEvaluator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PipelineAndParameterLimitsUnitTest {

    private class FakeGenerationEngine(
        private val supportsImg2Img: Boolean = true
    ) : ImageGenerationEngine {
        override val backendState: StateFlow<BackendRuntimeState> =
            MutableStateFlow(BackendRuntimeState.READY)

        var generateCalled = false

        override suspend fun inspectCapabilities(): EngineCapabilities {
            return EngineCapabilities(
                backendName = "Fake MNN SD 1.5 CPU",
                supportedModes = if (supportsImg2Img) {
                    listOf(GenerationMode.TXT2IMG, GenerationMode.IMG2IMG, GenerationMode.INPAINT)
                } else {
                    listOf(GenerationMode.TXT2IMG)
                },
                supportedSchedulers = LocalDreamWireProtocol.SUPPORTED_SCHEDULERS,
                maxWidth = 512,
                maxHeight = 512,
                cpuOnly = true,
                nativeExecutablePresent = true,
                tokenizerAssetPresent = true,
                installedModelIds = listOf("sd15-cpu-default"),
                missingRequirements = emptyList(),
                supportsImg2Img = supportsImg2Img
            )
        }

        override suspend fun loadModel(modelId: String): LoadResult =
            LoadResult(true, modelId, BackendRuntimeState.READY, "OK")

        override suspend fun unloadModel() = Unit

        override suspend fun generate(
            request: GenerationRequest,
            onProgress: (GenerationProgress) -> Unit
        ): GenerationResult {
            generateCalled = true
            onProgress(GenerationProgress(1, request.steps, 1.0f, "Concluído"))
            val outFile = File.createTempFile("nf_pipeline_out_", ".png").apply {
                deleteOnExit()
                writeBytes(byteArrayOf(1, 2, 3, 4))
            }
            return GenerationResult(
                success = true,
                outputImagePath = outFile.absolutePath,
                durationMillis = 1234L,
                usedSeed = request.seed
            )
        }

        override fun cancelActiveGeneration() = Unit
    }

    @Test
    fun backendParameterLimits_rejectsUnsupportedCombinationsAndValidatesDefaultProfiles() {
        val txtOnlyCaps = EngineCapabilities(
            backendName = "MNN CPU",
            supportedModes = listOf(GenerationMode.TXT2IMG),
            supportedSchedulers = listOf("dpm", "euler"),
            maxWidth = 512,
            maxHeight = 512,
            cpuOnly = true,
            nativeExecutablePresent = true,
            tokenizerAssetPresent = true,
            installedModelIds = listOf("sd15-cpu-default"),
            missingRequirements = emptyList(),
            supportsImg2Img = false
        )
        val limits = BackendParameterLimits.fromCapabilities(txtOnlyCaps)

        BackendParameterLimits.DEFAULT_PROFILES.forEach { preset ->
            val req = GenerationRequest(
                promptPositive = "landscape study",
                width = preset.width,
                height = preset.height,
                steps = preset.steps,
                cfg = preset.cfg,
                scheduler = if (preset.scheduler in limits.supportedSchedulers) preset.scheduler else "dpm"
            )
            assertNull("Perfil ${preset.id} deve respeitar limites CPU", limits.validateAgainstBackend(req))
        }

        val badScheduler = GenerationRequest(promptPositive = "test", scheduler = "unsupported_sampler")
        assertTrue(limits.validateAgainstBackend(badScheduler)?.contains("Scheduler") == true)

        val badMode = GenerationRequest(
            mode = GenerationMode.IMG2IMG,
            promptPositive = "test",
            inputImageBase64 = "QUJD"
        )
        assertTrue(limits.validateAgainstBackend(badMode)?.contains("Modo") == true)

        val badSteps = GenerationRequest(promptPositive = "test", steps = 40)
        assertTrue(limits.validateAgainstBackend(badSteps)?.contains("Steps") == true)

        val badSize = GenerationRequest(promptPositive = "test", width = 640, height = 640)
        assertNotNull(limits.validateAgainstBackend(badSize))
    }

    @Test
    fun generateImageUseCase_enforcesSelectionApprovalGateAndUnloadsPriorHeavyEngine() = runTest {
        val resourceManager = EngineResourceManager()
        val coordinator = AiPipelineCoordinator(resourceManager)
        val fakeEngine = FakeGenerationEngine(supportsImg2Img = true)
        val useCase = GenerateImageUseCase(coordinator, fakeEngine)

        var ia1Unloaded = false
        resourceManager.withHeavyEngine(
            engineId = RunSelectionUseCase.ENGINE_ID,
            onUnload = { ia1Unloaded = true }
        ) {
            "ia1_active"
        }

        val unapprovedSelection = SelectionPackage(
            projectId = "p1",
            originalImagePath = "/tmp/orig.png",
            imageWidth = 256,
            imageHeight = 256,
            exifOrientationCorrected = true,
            masks = emptyList(),
            landmarks = emptyList(),
            confidenceByRegion = emptyMap(),
            unrecognizedRegions = emptyList(),
            manualEdits = emptyList(),
            version = 1,
            approved = false,
            engineSummary = "IA 1"
        )

        val blockedUnapproved = useCase.execute(
            GenerationRequest(
                mode = GenerationMode.INPAINT,
                promptPositive = "portrait",
                inputImageBase64 = "QUJD",
                maskBase64 = "WFla",
                selection = unapprovedSelection,
                width = 256,
                height = 256,
                steps = 8
            )
        )
        assertFalse("Geração deve ser bloqueada se seleção não foi aprovada", blockedUnapproved.success)
        assertFalse("Motor de geração não pode rodar antes da aprovação", fakeEngine.generateCalled)

        // Flag booleana sem selo SHA-256 também deve ser bloqueada pela aprovação segura no Módulo 2
        val blockedFakeApproval = useCase.execute(
            GenerationRequest(
                mode = GenerationMode.INPAINT,
                promptPositive = "portrait",
                inputImageBase64 = "QUJD",
                maskBase64 = "WFla",
                selection = unapprovedSelection.copy(approved = true),
                width = 256,
                height = 256,
                steps = 8
            )
        )
        assertFalse("Aprovação sem selo SHA-256 deve ser bloqueada", blockedFakeApproval.success)
        assertFalse("Motor de geração não pode rodar com aprovação sem selo", fakeEngine.generateCalled)

        // INPAINT com seleção contendo apenas máscaras travadas deve ser recusado no Módulo 2 (Motor Central)
        val lockedOnlySelection = unapprovedSelection.copy(
            masks = listOf(
                RegionMask(
                    regionId = "face",
                    label = "Rosto",
                    category = RegionCategory.FACE,
                    maskPath = "/tmp/missing_face.png",
                    width = 256,
                    height = 256,
                    confidence = 0.9f,
                    coverageFraction = 0.2f,
                    editable = true,
                    locked = true
                )
            )
        ).withSafeApproval(includeDiskFileHashes = false)
        val lockedRes = useCase.execute(
            GenerationRequest(
                mode = GenerationMode.INPAINT,
                promptPositive = "portrait",
                inputImageBase64 = "QUJD",
                maskBase64 = "WFla",
                selection = lockedOnlySelection,
                width = 256,
                height = 256,
                steps = 8
            )
        )
        assertFalse("INPAINT sem nenhuma máscara desbloqueada deve ser bloqueado", lockedRes.success)
        assertFalse("Motor de geração não deve rodar quando todas as máscaras estão bloqueadas", fakeEngine.generateCalled)

        // Com seleção aprovada com selo seguro e parâmetros válidos: descarrega IA 1 e executa geração
        val approvedSelection = unapprovedSelection.withSafeApproval(includeDiskFileHashes = false)
        val res = useCase.execute(
            GenerationRequest(
                mode = GenerationMode.INPAINT,
                promptPositive = "portrait",
                inputImageBase64 = "QUJD",
                maskBase64 = "WFla",
                selection = approvedSelection,
                width = 256,
                height = 256,
                steps = 8
            )
        )
        assertTrue(res.success)
        assertTrue("Engine anterior IA 1 deve ser descarregada antes de gerar", ia1Unloaded)
        assertTrue(fakeEngine.generateCalled)
        assertEquals(1234L, res.durationMillis)
    }

    @Test
    fun ia2Evaluator_approvesHealthyOutputsWithoutRefinementAndFlagsDefectiveOutputs() {
        val healthyInpaint = Ia2PostGenerationEvaluator.assessQualityThresholds(
            lumaStdDev = 34.2f,
            laplacianSharpness = 9.4f,
            mode = GenerationMode.INPAINT,
            comparisonAgainstOriginal = PreservedVsEditedComparison(
                preservedPixelCount = 900,
                editedPixelCount = 300,
                meanPreservedDelta = 0.004f,
                meanEditedDelta = 0.28f,
                preservationScorePercent = 99.6f
            )
        )
        assertFalse("Resultado saudável deve ser aprovado sem modificação desnecessária", healthyInpaint.needsRefinement)
        assertTrue(healthyInpaint.reasons.isEmpty())

        val blurryAndDrifted = Ia2PostGenerationEvaluator.assessQualityThresholds(
            lumaStdDev = 4.5f,
            laplacianSharpness = 2.1f,
            mode = GenerationMode.INPAINT,
            comparisonAgainstOriginal = PreservedVsEditedComparison(
                preservedPixelCount = 900,
                editedPixelCount = 300,
                meanPreservedDelta = 0.35f,
                meanEditedDelta = 0.01f,
                preservationScorePercent = 65.0f
            )
        )
        assertTrue("Saída borrada ou com desvio fora da máscara deve exigir refinamento", blurryAndDrifted.needsRefinement)
        assertEquals(4, blurryAndDrifted.reasons.size)
    }
}
