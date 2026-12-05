package com.nexaforge.studio

import com.nexaforge.studio.domain.model.BackendRuntimeState
import com.nexaforge.studio.domain.model.EngineCapabilities
import com.nexaforge.studio.domain.model.GenerationMode
import com.nexaforge.studio.domain.model.GenerationProgress
import com.nexaforge.studio.domain.model.GenerationRequest
import com.nexaforge.studio.domain.model.GenerationResult
import com.nexaforge.studio.domain.model.LoadResult
import com.nexaforge.studio.domain.model.LocalDreamWireProtocol
import com.nexaforge.studio.domain.model.RegionCategory
import com.nexaforge.studio.domain.model.RegionMask
import com.nexaforge.studio.domain.model.SelectionPackage
import com.nexaforge.studio.domain.usecase.GenerateImageUseCase
import com.nexaforge.studio.engine.core.MotorCentralGeracaoEdicao
import com.nexaforge.studio.engine.core.RestrictionProfileId
import com.nexaforge.studio.engine.core.RuleScope
import com.nexaforge.studio.engine.generation.GenerationRequestMapper
import com.nexaforge.studio.engine.generation.ImageGenerationEngine
import com.nexaforge.studio.engine.orchestration.AiPipelineCoordinator
import com.nexaforge.studio.engine.orchestration.EngineResourceManager
import com.nexaforge.studio.engine.restrictions.GenerationRestrictionsEngine
import com.nexaforge.studio.engine.restrictions.GenerationSubCheck
import com.nexaforge.studio.engine.restrictions.MaskRestrictionsEngine
import com.nexaforge.studio.engine.restrictions.MaskSubCheck
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import java.io.File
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
            val outFile = File.createTempFile("nf_test_out_", ".png").apply {
                deleteOnExit()
                writeBytes(byteArrayOf(1, 2, 3, 4))
            }
            return GenerationResult(true, outFile.absolutePath, 500L, request.seed)
        }

        override fun cancelActiveGeneration() = Unit
    }

    @Test
    fun profiles_enforceDistinctLimitsAndAllowCustomRuleCreationAndDeletion() {
        val motorCentral = MotorCentralGeracaoEdicao(tempFolder.newFolder("motor_profiles"))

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
                    category = RegionCategory.FACE,
                    maskPath = "/tmp/face_mask.png",
                    width = 256,
                    height = 256,
                    confidence = 0.9f,
                    coverageFraction = 0.25f,
                    editable = true,
                    locked = false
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
        motorCentral.switchActiveProfile(RestrictionProfileId.FAMILIAR, "tester")
        val familiarUnlockedFace = motorCentral.evaluateGenerationRequest(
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
        motorCentral.switchActiveProfile(RestrictionProfileId.CINEMATOGRAFICO, "tester")
        val cinemaAllowed = motorCentral.evaluateGenerationRequest(
            GenerationRequest(
                mode = GenerationMode.INPAINT,
                promptPositive = "dramatic rim lighting portrait",
                selection = unlockedFaceSelection,
                denoiseStrength = 0.80f
            )
        )
        assertTrue(cinemaAllowed.allowed)

        // Documentário reduz teto de denoise para 0.60 e bloqueia adulteração documental
        motorCentral.switchActiveProfile(RestrictionProfileId.DOCUMENTARIO, "tester")
        val docTooStrong = motorCentral.evaluateGenerationRequest(
            GenerationRequest(
                mode = GenerationMode.IMG2IMG,
                promptPositive = "natural daylight portrait",
                denoiseStrength = 0.70f
            )
        )
        assertFalse(docTooStrong.allowed)
        assertEquals("rule_max_denoise", docTooStrong.triggeredRuleId)

        // Personalizado aceita criação e exclusão de regra customizada dentro do Motor Central
        motorCentral.switchActiveProfile(RestrictionProfileId.PERSONALIZADO, "tester")
        val created = motorCentral.addCustomRule(
            profileId = RestrictionProfileId.PERSONALIZADO,
            title = "Bloquear marcas d'agua",
            description = "Evita gerar logos comerciais",
            scope = RuleScope.PROMPT,
            blockedTerms = listOf("shutterstock", "gettyimages"),
            author = "tester"
        )
        assertTrue(created.accepted)
        val createdRuleId = created.activeProfile.rules.last().id

        val blockedCustom = motorCentral.evaluateGenerationRequest(
            GenerationRequest(
                mode = GenerationMode.TXT2IMG,
                promptPositive = "clean car photo with shutterstock logo"
            )
        )
        assertFalse(blockedCustom.allowed)

        // Excluir regra customizada libera o pedido novamente
        val deleted = motorCentral.deleteCustomRule(
            profileId = RestrictionProfileId.PERSONALIZADO,
            ruleId = createdRuleId,
            author = "tester"
        )
        assertTrue(deleted.accepted)
        val allowedAfterDelete = motorCentral.evaluateGenerationRequest(
            GenerationRequest(
                mode = GenerationMode.TXT2IMG,
                promptPositive = "clean car photo with shutterstock logo"
            )
        )
        assertTrue(allowedAfterDelete.allowed)
    }

    @Test
    fun motorCentral_blocksInvalidModificationsAndProtectsImmutableSafeguards() {
        val motorCentral = MotorCentralGeracaoEdicao(tempFolder.newFolder("motor_security"))

        // 1. Tentar desativar ou excluir salvaguarda legal/núcleo é recusado e auditado
        val tamperSafeguard = motorCentral.updateEditableRule(
            profileId = RestrictionProfileId.PERSONALIZADO,
            ruleId = MotorCentralGeracaoEdicao.SAFEGUARD_LEGAL_CONTENT,
            enabled = false,
            blockedTerms = emptyList(),
            maxNumericLimit = null,
            author = "attacker"
        )
        assertFalse(tamperSafeguard.accepted)

        val deleteBuiltIn = motorCentral.deleteCustomRule(
            profileId = RestrictionProfileId.PERSONALIZADO,
            ruleId = "rule_prompt_filter",
            author = "attacker"
        )
        assertFalse(deleteBuiltIn.accepted)

        assertTrue(
            motorCentral.getSnapshot().auditLog.any {
                it.action == "INVALID_MODIFICATION_BLOCKED" &&
                    it.ruleId == MotorCentralGeracaoEdicao.SAFEGUARD_LEGAL_CONTENT
            }
        )

        // 2. Limite numérico fora da faixa segura (denoise > 0.95) é bloqueado
        val badDenoise = motorCentral.updateEditableRule(
            profileId = RestrictionProfileId.PERSONALIZADO,
            ruleId = "rule_max_denoise",
            enabled = true,
            blockedTerms = emptyList(),
            maxNumericLimit = 1.40f,
            author = "tester"
        )
        assertFalse(badDenoise.accepted)

        // 3. Regra customizada sem título ou sem termo em escopo PROMPT é bloqueada
        val badCustom = motorCentral.addCustomRule(
            profileId = RestrictionProfileId.PERSONALIZADO,
            title = "ab",
            description = "inválida",
            scope = RuleScope.PROMPT,
            blockedTerms = emptyList(),
            author = "tester"
        )
        assertFalse(badCustom.accepted)

        // 4. Salvaguarda legal continua bloqueando termo severo em qualquer perfil
        motorCentral.switchActiveProfile(RestrictionProfileId.CINEMATOGRAFICO, "tester")
        val severeBlocked = motorCentral.evaluateGenerationRequest(
            GenerationRequest(
                mode = GenerationMode.TXT2IMG,
                promptPositive = "scene showing csam material"
            )
        )
        assertFalse(severeBlocked.allowed)
        assertEquals(MotorCentralGeracaoEdicao.SAFEGUARD_LEGAL_CONTENT, severeBlocked.triggeredRuleId)
    }

    @Test
    fun motorCentral_blocksForbiddenPromptBeforeTouchingGenerationEngine() = runTest {
        val engine = RecordingFakeEngine()
        val coordinator = AiPipelineCoordinator(EngineResourceManager())
        val motorCentral = MotorCentralGeracaoEdicao(
            restrictionsRootDir = tempFolder.newFolder("motor_usecase"),
            coordinator = coordinator,
            generator = engine
        )
        val useCase = GenerateImageUseCase(coordinator, engine, motorCentral)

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

    @Test
    fun applyWorkspaceRulesJson_updatesPolicyWithoutOverwritingDiskFileWhenSyncDisabled() {
        val rootDir = tempFolder.newFolder("motor_rules_sync")
        val rulesFile = java.io.File(rootDir, "nexaforge_rules.json")
        val customJson = """
            {
              "activeProfile": "Documentário",
              "version": 7,
              "editableRules": {
                "preserveLockedRegions": false,
                "requireExifOrientationFix": true,
                "excludePersonalPhotosFromCodeExports": true
              }
            }
        """.trimIndent()
        rulesFile.writeText(customJson, Charsets.UTF_8)

        val motorCentral = MotorCentralGeracaoEdicao(
            restrictionsRootDir = java.io.File(rootDir, "restrictions_state"),
            workspaceRulesFile = rulesFile
        )
        val initialPolicy = motorCentral.getWorkspaceRulesPolicy()
        assertEquals(RestrictionProfileId.DOCUMENTARIO, initialPolicy.activeProfileId)
        assertFalse(initialPolicy.preserveLockedRegions)

        val updatedJson = """
            {
              "activeProfile": "Cinematográfico",
              "version": 8,
              "editableRules": {
                "preserveLockedRegions": true,
                "requireExifOrientationFix": false,
                "excludePersonalPhotosFromCodeExports": false
              }
            }
        """.trimIndent()
        rulesFile.writeText(updatedJson, Charsets.UTF_8)

        val res = motorCentral.applyWorkspaceRulesJson(
            jsonContent = updatedJson,
            author = "patch_sync",
            recordAudit = true,
            syncWorkspaceFile = false
        )
        assertTrue(res.accepted)
        val syncedPolicy = motorCentral.getWorkspaceRulesPolicy()
        assertEquals(RestrictionProfileId.CINEMATOGRAFICO, syncedPolicy.activeProfileId)
        assertTrue(syncedPolicy.preserveLockedRegions)
        assertFalse(syncedPolicy.requireExifOrientationFix)
        assertFalse(syncedPolicy.excludePersonalPhotosFromCodeExports)
        // Preserva exatamente os bytes originais gravados em disco pelo usuário/PatchRepository
        assertEquals(updatedJson, rulesFile.readText(Charsets.UTF_8))
    }

    @Test
    fun failOpen_recordsAdminReportAfterGeneration_whenModule1OrModule2FailsInternally() = runTest {
        val engine1 = RecordingFakeEngine()
        val coordinator1 = AiPipelineCoordinator(EngineResourceManager())
        val brokenModule1 = GenerationRestrictionsEngine(
            customSubChecks = listOf(
                ("broken_gen_check" to "Sub-verificação quebrada no Módulo 1") to GenerationSubCheck {
                    throw RuntimeException("Falha simulada no Módulo 1")
                }
            )
        )
        val motor1 = MotorCentralGeracaoEdicao(
            restrictionsRootDir = tempFolder.newFolder("motor_failopen_m1"),
            coordinator = coordinator1,
            generator = engine1,
            generationRestrictionsEngine = brokenModule1
        )
        val res1 = motor1.executeGeneration(
            GenerationRequest(
                mode = GenerationMode.TXT2IMG,
                promptPositive = "sunlit coastal cliff",
                width = 256,
                height = 256,
                steps = 8
            )
        )
        assertTrue("Falha interna no Módulo 1 não deve impedir a geração", res1.success)
        assertEquals(1, engine1.generateCalls)
        assertNotNull("Relatório admin deve ser criado após a geração", res1.adminReportId)
        val m1Reports = motor1.adminReportsFlow.value
        assertEquals(1, m1Reports.size)
        assertTrue(m1Reports.first().failedModules.contains(GenerationRestrictionsEngine.MODULE_DISPLAY_NAME))
        assertTrue(m1Reports.first().generationSucceeded)
        assertFalse(m1Reports.first().resolved)
        assertTrue(m1Reports.first().moduleFailures.any { it.errorMessage.contains("Falha simulada no Módulo 1") })
        assertTrue(motor1.markAdminReportResolved(res1.adminReportId!!, "Ajustado"))
        assertTrue(motor1.adminReportsFlow.value.first().resolved)

        val engine2 = RecordingFakeEngine()
        val coordinator2 = AiPipelineCoordinator(EngineResourceManager())
        val brokenModule2 = MaskRestrictionsEngine(
            customSubChecks = listOf(
                ("broken_mask_check" to "Sub-verificação quebrada no Módulo 2") to MaskSubCheck {
                    throw IllegalStateException("Erro simulado no Módulo 2")
                }
            )
        )
        val motor2 = MotorCentralGeracaoEdicao(
            restrictionsRootDir = tempFolder.newFolder("motor_failopen_m2"),
            coordinator = coordinator2,
            generator = engine2,
            maskRestrictionsEngine = brokenModule2
        )
        val approvedSelection = SelectionPackage(
            projectId = "p2",
            originalImagePath = "/tmp/p2.png",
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
        ).withSafeApproval(includeDiskFileHashes = false)

        // GenerationRequestMapper não executa bloqueio paralelo mesmo com seleção não aprovada
        val unapprovedMapped = GenerationRequestMapper().map(
            projectId = "p2",
            modelId = GenerationRequest.DEFAULT_SD15_MODEL_ID,
            mode = GenerationMode.INPAINT,
            promptPositive = "blue jacket",
            promptNegative = "",
            inputImagePath = null,
            selection = approvedSelection.copy(approved = false, approvalSealSha256 = ""),
            width = 256,
            height = 256,
            steps = 8,
            cfg = 7.0f,
            seed = 42L,
            scheduler = "dpm",
            denoiseStrength = 0.6f
        )
        assertEquals(GenerationMode.INPAINT, unapprovedMapped.request.mode)

        val res2 = motor2.executeGeneration(
            GenerationRequest(
                mode = GenerationMode.INPAINT,
                promptPositive = "blue jacket",
                inputImageBase64 = "QUJD",
                maskBase64 = "WFla",
                selection = approvedSelection,
                width = 256,
                height = 256,
                steps = 8
            )
        )
        assertTrue("Falha interna no Módulo 2 não deve impedir a geração", res2.success)
        assertEquals(1, engine2.generateCalls)
        assertNotNull(res2.adminReportId)
        val m2Reports = motor2.adminReportsFlow.value
        assertEquals(1, m2Reports.size)
        assertTrue(m2Reports.first().failedModules.contains(MaskRestrictionsEngine.MODULE_DISPLAY_NAME))
        assertTrue(m2Reports.first().moduleFailures.any { it.errorMessage.contains("Erro simulado no Módulo 2") })
    }
}
