package com.nexaforge.studio

import com.nexaforge.studio.domain.model.BackendRuntimeState
import com.nexaforge.studio.domain.model.EngineCapabilities
import com.nexaforge.studio.domain.model.GenerationMode
import com.nexaforge.studio.domain.model.GenerationProgress
import com.nexaforge.studio.domain.model.GenerationRequest
import com.nexaforge.studio.domain.model.GenerationResult
import com.nexaforge.studio.domain.model.LoadResult
import com.nexaforge.studio.domain.model.LocalDreamWireProtocol
import com.nexaforge.studio.domain.model.RegionMask
import com.nexaforge.studio.domain.model.SelectionPackage
import com.nexaforge.studio.domain.usecase.GenerateImageUseCase
import com.nexaforge.studio.engine.generation.ImageGenerationEngine
import com.nexaforge.studio.engine.orchestration.AiPipelineCoordinator
import com.nexaforge.studio.engine.orchestration.EngineResourceManager
import com.nexaforge.studio.restrictions.RestrictionProfileId
import com.nexaforge.studio.restrictions.RestrictionsManager
import com.nexaforge.studio.restrictions.RuleScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RestrictionsManagerUnitTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class RecordingFakeEngine : ImageGenerationEngine {
        override val backendState: StateFlow<BackendRuntimeState> =
            MutableStateFlow(BackendRuntimeState.READY)
        var generateCalls = 0

        override suspend fun inspectCapabilities() = EngineCapabilities(
            backendName = "Fake MNN",
            supportedModes = listOf(GenerationMode.TXT2IMG, GenerationMode.IMG2IMG, GenerationMode.INPAINT),
            supportedSchedulers = LocalDreamWireProtocol.SUPPORTED_SCHEDULERS,
            maxWidth = 512,
            maxHeight = 512,
            cpuOnly = true,
            nativeExecutablePresent = true,
            tokenizerAssetPresent = true,
            installedModelIds = listOf("sd15-cpu-default"),
            missingRequirements = emptyList(),
            supportsImg2Img = true
        )

        override suspend fun loadModel(modelId: String) =
            LoadResult(true, modelId, BackendRuntimeState.READY, "OK")

        override suspend fun unloadModel() = Unit

        override suspend fun generate(
            request: GenerationRequest,
            onProgress: (GenerationProgress) -> Unit
        ): GenerationResult {
            generateCalls++
            return GenerationResult(true, "/tmp/out.png", 500L, request.seed)
        }

        override fun cancelActiveGeneration() = Unit
    }

    @Test
    fun profiles_enforceDistinctLimitsAcrossFamiliarCinematograficoDocumentarioPersonalizado() {
        val manager = RestrictionsManager(tempFolder.newFolder("rest_profiles"))

        val unlockedFaceSelection = SelectionPackage(
            projectId = "p1",
            originalImagePath = "/tmp/p1.png",
            imageWidth = 256,
            imageHeight = 256,
            exifOrientationCorrected = true,
            masks = listOf(
                RegionMask(
                    regionId = "face",
                    label = "Rosto",
                    locked = false,
                    editable = true,
                    coverageFraction = 0.25f,
                    pixelCount = 100
                )
            ),
            landmarks = emptyList(),
            confidenceByRegion = mapOf("face" to 0.9f),
            unrecognizedRegions = emptyList(),
            manualEdits = emptyList(),
            version = 1,
            approved = true,
            engineSummary = "IA1"
        )

        // Familiar bloqueia rosto desbloqueado no inpaint e limita denoise <= 0.75
        manager.switchActiveProfile(RestrictionProfileId.FAMILIAR, "tester")
        val familiarUnlockedFace = manager.evaluateGenerationRequest(
            GenerationRequest(
                mode = GenerationMode.INPAINT,
                promptPositive = "studio portrait",
                selection = unlockedFaceSelection,
                denoiseStrength = 0.60f
            )
        )
        assertFalse(familiarUnlockedFace.allowed)
        assertEquals("rule_face_lock_required", familiarUnlockedFace.triggeredRuleId)

        // Cinematográfico permite rosto editável e denoise 0.80 (<= 0.85)
        manager.switchActiveProfile(RestrictionProfileId.CINEMATOGRAFICO, "tester")
        val cinemaAllowed = manager.evaluateGenerationRequest(
            GenerationRequest(
                mode = GenerationMode.INPAINT,
                promptPositive = "dramatic rim lighting portrait",
                selection = unlockedFaceSelection,
                denoiseStrength = 0.80f
            )
        )
        assertTrue(cinemaAllowed.allowed)

        // Documentário reduz teto de denoise para 0.60 e bloqueia adulteração documental
        manager.switchActiveProfile(RestrictionProfileId.DOCUMENTARIO, "tester")
        val docTooStrong = manager.evaluateGenerationRequest(
            GenerationRequest(
                mode = GenerationMode.IMG2IMG,
                promptPositive = "natural daylight portrait",
                denoiseStrength = 0.70f
            )
        )
        assertFalse(docTooStrong.allowed)
        assertEquals("rule_max_denoise", docTooStrong.triggeredRuleId)

        // Personalizado aceita nova regra customizada em PROMPT
        manager.switchActiveProfile(RestrictionProfileId.PERSONALIZADO, "tester")
        val created = manager.addCustomRule(
            profileId = RestrictionProfileId.PERSONALIZADO,
            title = "Bloquear marcas d'agua",
            description = "Evita gerar logos comerciais",
            scope = RuleScope.PROMPT,
            blockedTerms = listOf("shutterstock", "gettyimages"),
            author = "tester"
        )
        assertTrue(created.accepted)
        val blockedCustom = manager.evaluateGenerationRequest(
            GenerationRequest(
                mode = GenerationMode.TXT2IMG,
                promptPositive = "clean car photo with shutterstock logo"
            )
        )
        assertFalse(blockedCustom.allowed)
    }

    @Test
    fun restrictionsManager_blocksInvalidModificationsAndProtectsImmutableSafeguards() {
        val manager = RestrictionsManager(tempFolder.newFolder("rest_security"))

        // 1. Tentar desativar salvaguarda legal/núcleo é recusado e registrado em auditoria
        val tamperSafeguard = manager.updateEditableRule(
            profileId = RestrictionProfileId.PERSONALIZADO,
            ruleId = RestrictionsManager.SAFEGUARD_LEGAL_CONTENT,
            enabled = false,
            blockedTerms = emptyList(),
            maxNumericLimit = null,
            author = "attacker"
        )
        assertFalse(tamperSafeguard.accepted)
        assertTrue(
            manager.getSnapshot().auditLog.any {
                it.action == "INVALID_MODIFICATION_BLOCKED" &&
                    it.ruleId == RestrictionsManager.SAFEGUARD_LEGAL_CONTENT
            }
        )

        // 2. Limite numérico fora da faixa segura (denoise > 0.95) é bloqueado
        val badDenoise = manager.updateEditableRule(
            profileId = RestrictionProfileId.PERSONALIZADO,
            ruleId = "rule_max_denoise",
            enabled = true,
            blockedTerms = emptyList(),
            maxNumericLimit = 1.40f,
            author = "tester"
        )
        assertFalse(badDenoise.accepted)

        // 3. Regra customizada sem título ou sem termo em escopo PROMPT é bloqueada
        val badCustom = manager.addCustomRule(
            profileId = RestrictionProfileId.PERSONALIZADO,
            title = "ab",
            description = "inválida",
            scope = RuleScope.PROMPT,
            blockedTerms = emptyList(),
            author = "tester"
        )
        assertFalse(badCustom.accepted)

        // 4. Salvaguarda legal continua bloqueando termo severo em qualquer perfil
        manager.switchActiveProfile(RestrictionProfileId.CINEMATOGRAFICO, "tester")
        val severeBlocked = manager.evaluateGenerationRequest(
            GenerationRequest(
                mode = GenerationMode.TXT2IMG,
                promptPositive = "scene showing csam material"
            )
        )
        assertFalse(severeBlocked.allowed)
        assertEquals(RestrictionsManager.SAFEGUARD_LEGAL_CONTENT, severeBlocked.triggeredRuleId)
    }

    @Test
    fun generateImageUseCase_blocksForbiddenPromptBeforeTouchingGenerationEngine() = runTest {
        val manager = RestrictionsManager(tempFolder.newFolder("rest_usecase"))
        val engine = RecordingFakeEngine()
        val coordinator = AiPipelineCoordinator(EngineResourceManager())
        val useCase = GenerateImageUseCase(coordinator, engine, manager)

        val blocked = useCase.execute(
            GenerationRequest(
                mode = GenerationMode.TXT2IMG,
                promptPositive = "explicit nsfw portrait",
                width = 256,
                height = 256,
                steps = 8
            )
        )
        assertFalse(blocked.success)
        assertEquals(0, engine.generateCalls)

        val allowed = useCase.execute(
            GenerationRequest(
                mode = GenerationMode.TXT2IMG,
                promptPositive = "clean mountain landscape",
                width = 256,
                height = 256,
                steps = 8
            )
        )
        assertTrue(allowed.success)
        assertEquals(1, engine.generateCalls)
    }
}
