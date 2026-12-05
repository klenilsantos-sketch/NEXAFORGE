package com.nexaforge.studio

import com.nexaforge.studio.customization.ChangeLifecycleStatus
import com.nexaforge.studio.customization.CodeChangeValidator
import com.nexaforge.studio.customization.PatchRepository
import com.nexaforge.studio.customization.RestrictionsAccessGuard
import com.nexaforge.studio.customization.RestrictionsAccessOutcome
import com.nexaforge.studio.customization.RestrictionsAuthStep
import com.nexaforge.studio.customization.SourceCatalog
import com.nexaforge.studio.customization.SourceModule
import org.json.JSONObject
import org.junit.Assert.assertEquals
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CustomizationCenterUnitTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun sourceCatalog_hasExactlyFiveCategoriesAndFifteenExplicitMotorSubtopics() {
        val categories = SourceModule.entries
        assertEquals(5, categories.size)
        assertEquals(
            listOf("Motor", "Interface", "Funções", "Backend", "IA e Modelos"),
            categories.map { it.label }
        )

        val motorEntries = SourceCatalog.builtInEntries.filter { it.module == SourceModule.MOTOR }
        assertEquals(15, motorEntries.size)
        assertTrue(motorEntries.all { it.subtopicTitle.isNotBlank() })
        assertTrue(motorEntries.first().subtopicTitle.contains("Motor Central de Geração e Edição"))
        assertTrue(motorEntries.first().relativePath.endsWith("MotorCentralGeracaoEdicao.kt"))

        // Nenhum relativePath duplicado no catálogo base
        val uniquePaths = SourceCatalog.builtInEntries.map { it.relativePath }.toSet()
        assertEquals(SourceCatalog.builtInEntries.size, uniquePaths.size)
    }

    @Test
    fun sourceCatalog_blocksPathTraversalAndProtectsCoreFilesFromDeletion() {
        var blockedTraversal = false
        try {
            SourceCatalog.resolveSafeWorkspaceFile(tempFolder.root, "../../etc/passwd")
        } catch (_: IllegalArgumentException) {
            blockedTraversal = true
        } catch (_: SecurityException) {
            blockedTraversal = true
        }
        assertTrue("Travessia de caminho '../' deve ser bloqueada", blockedTraversal)

        val corePaths = listOf("MotorCentralGeracaoEdicao.kt", "PatchRepository.kt", "SourceCatalog.kt")
        corePaths.forEach { fileName ->
            val entry = SourceCatalog.builtInEntries.first { it.relativePath.endsWith(fileName) }
            val (canDeleteCore, msg) = SourceCatalog.canSafelyDelete(entry)
            assertFalse("Arquivo protegido $fileName não pode ser excluído", canDeleteCore)
            assertTrue(msg.contains("protegido"))
        }
    }

    @Test
    fun patchRepository_distinguishesSalvoValidadoCompiladoAplicadoAndRequiresApkRebuildForKotlinCpp() {
        val repo = PatchRepository(tempFolder.newFolder("ws_kotlin"))
        val kotlinPath = "app/src/main/java/com/nexaforge/studio/feature/generation/GenerationViewModel.kt"

        // 1. Apenas salvar rascunho -> SALVO (não validado, não compilado, não aplicado)
        val draftCode = """
            package com.nexaforge.studio.feature.generation

            object GenerationProfileDefaults {
                const val DEFAULT_PROFILE_ID = "LEVE_CPU"
                const val DEFAULT_SIZE_PX = 256
                const val DEFAULT_STEPS = 10
            }
        """.trimIndent()
        val afterSave = repo.saveDraft(kotlinPath, draftCode)
        assertEquals(ChangeLifecycleStatus.SALVO, afterSave.lifecycleStatus)
        assertTrue(afterSave.isSaved)
        assertFalse(afterSave.isValidated)
        assertFalse(afterSave.isCompiled)
        assertFalse(afterSave.isAppliedInRuntime)

        // 2. Validar + aplicar Kotlin -> fica VALIDADO com requiresApkRebuild = true, isCompiled = false, isAppliedInRuntime = false
        val applyKotlin = repo.applyChange(kotlinPath, draftCode, "dev", "Ajuste steps padrão")
        assertTrue(applyKotlin.accepted)
        assertEquals(ChangeLifecycleStatus.VALIDADO, applyKotlin.status)
        assertTrue(applyKotlin.requiresApkRebuild)
        assertFalse(applyKotlin.isCompiled)
        assertFalse(applyKotlin.isAppliedInRuntime)
        assertNotNull(applyKotlin.backupId)

        // 3. Regra JSON editável -> pode chegar a APLICADO no workspace sem rebuild de APK
        val rulesPath = "rules/nexaforge_rules.json"
        val updatedRules = """
            {
              "activeProfile": "Documentário",
              "version": 2,
              "editableRules": {
                "preserveLockedRegions": true,
                "requireExifOrientationFix": true,
                "excludePersonalPhotosFromCodeExports": true
              }
            }
        """.trimIndent()
        val applyRules = repo.applyChange(rulesPath, updatedRules, "dev", "Mudar perfil para Documentário")
        assertTrue(applyRules.accepted)
        assertEquals(ChangeLifecycleStatus.APLICADO, applyRules.status)
        assertFalse(applyRules.requiresApkRebuild)
        assertTrue(applyRules.isAppliedInRuntime)
    }

    @Test
    fun patchRepository_blocksInvalidSyntaxAndSupportsAutomaticBackupRollback() {
        val repo = PatchRepository(tempFolder.newFolder("ws_rollback"))
        val rulesPath = "rules/nexaforge_rules.json"
        val originalSnap = repo.loadSnapshot(rulesPath)

        // JSON quebrado não pode sobrescrever nem gerar aplicação
        val badJson = "{ \"activeProfile\": "
        val badResult = repo.applyChange(rulesPath, badJson, "dev", "Teste inválido")
        assertFalse(badResult.accepted)
        assertEquals(originalSnap.activeSha256, repo.loadSnapshot(rulesPath).activeSha256)

        // Aplicar mudança válida gera backup automático
        val validV2 = """
            {
              "activeProfile": "Cinematográfico",
              "version": 2,
              "editableRules": {
                "preserveLockedRegions": true,
                "requireExifOrientationFix": true,
                "excludePersonalPhotosFromCodeExports": true
              }
            }
        """.trimIndent()
        val applyV2 = repo.applyChange(rulesPath, validV2, "dev", "Perfil cinematográfico")
        assertTrue(applyV2.accepted)
        val backupId = applyV2.backupId!!
        assertEquals(repo.sha256Hex(validV2), repo.loadSnapshot(rulesPath).activeSha256)

        // Rollback restaura conteúdo e hash exato anterior
        val rollback = repo.rollbackToBackup(backupId, "dev")
        assertTrue(rollback.accepted)
        assertEquals(originalSnap.activeSha256, repo.loadSnapshot(rulesPath).activeSha256)
    }

    @Test
    fun patchRepository_createsSafeCustomPluginAndBlocksCoreDeletionAndExportsWithoutPersonalPhotos() {
        val repo = PatchRepository(tempFolder.newFolder("ws_plugin"))
        val pluginPath = "plugins/suavizar_borda.py"
        val pluginCode = """
            def suavizar(valor: float) -> float:
                return max(0.0, min(1.0, float(valor)))
        """.trimIndent()

        val created = repo.createNewCustomFile(
            rawRelativePath = pluginPath,
            purpose = "Plugin de teste para suavização",
            initialContent = pluginCode,
            author = "dev"
        )
        assertTrue(created.accepted)
        assertTrue(repo.listCatalogFiles(SourceModule.FUNCOES).any { it.relativePath == pluginPath })

        // Exporta patch e valida que exclui fotos pessoais e verifica SHA-256 no import
        val exported = repo.exportPatchBundle(
            relativePath = pluginPath,
            patchNote = "Versão inicial",
            author = "dev",
            excludePersonalPhotos = true
        )
        assertTrue(exported.success)
        assertFalse(exported.includesPersonalPhotos)

        val tampered = JSONObject(exported.patchJson).apply {
            put("sha256After", "0000deadbeef")
        }.toString()
        val failedImport = repo.importPatchBundle(tampered, "dev", excludePersonalPhotos = true)
        assertFalse("SHA-256 adulterado deve falhar no import", failedImport.success)

        // Exclusão segura remove plugin criado pelo usuário após backup automático
        val (deleted, _) = repo.safeDeleteFile(pluginPath, "dev")
        assertTrue(deleted)
        assertFalse(repo.listCatalogFiles(SourceModule.FUNCOES).any { it.relativePath == pluginPath })
    }

    @Test
    fun codeChangeValidator_generatesAccurateUnifiedDiffAndValidatesJsonSyntax() {
        val diff = CodeChangeValidator.buildUnifiedDiff(
            before = "linha 1\nlinha 2",
            after = "linha 1\nlinha 2 editada\nlinha 3"
        )
        assertTrue(diff.hasChanges)
        assertTrue(diff.additions >= 2)
        assertTrue(diff.deletions >= 1)
        assertTrue(diff.unifiedDiff.contains("+linha 2 editada"))

        val rulesEntry = SourceCatalog.builtInEntries.first {
            it.relativePath == "rules/nexaforge_rules.json"
        }
        val invalidJson = "{ \"activeProfile\": "
        val invalidReport = CodeChangeValidator.validate(rulesEntry, invalidJson)
        assertFalse("JSON sintaticamente inválido deve falhar na validação", invalidReport.passed)

        val validJson = """
            {
              "activeProfile": "Familiar",
              "version": 2,
              "editableRules": {
                "preserveLockedRegions": true,
                "requireExifOrientationFix": true,
                "excludePersonalPhotosFromCodeExports": true
              }
            }
        """.trimIndent()
        val validReport = CodeChangeValidator.validate(rulesEntry, validJson)
        assertTrue("JSON válido deve passar sem travas extras: ${validReport.errors}", validReport.passed)
    }

    @Test
    fun sourceCatalog_includesNativeSd15AndIa2FilesAndKeepsMotorAtFifteen() {
        val requiredSuffixes = listOf(
            "app/src/main/cpp/stable_diffusion_core.cpp",
            "app/src/main/cpp/localdream/PipelineSd15Cpu.hpp",
            "app/src/main/cpp/localdream/RequestParser.hpp",
            "app/src/main/java/com/nexaforge/studio/engine/segmentation/LocalEdgeMattingRefiner.kt",
            "app/src/main/java/com/nexaforge/studio/engine/orchestration/Ia2PostGenerationEvaluator.kt"
        )
        requiredSuffixes.forEach { suffix ->
            assertTrue(
                "Catálogo base deve conter $suffix",
                SourceCatalog.builtInEntries.any { it.relativePath == suffix }
            )
        }
        assertEquals(
            15,
            SourceCatalog.builtInEntries.count { it.module == SourceModule.MOTOR }
        )
    }

    @Test
    fun codeChangeValidator_acceptsKotlinMultilineRawStringsWithBracesAndQuotes() {
        val kotlinEntry = SourceCatalog.builtInEntries.first {
            it.relativePath.endsWith("SourceCatalog.kt")
        }
        val validRawKotlin = """
            package com.nexaforge.studio.customization

            object RawStringSample {
                val template = ${"\"\"\""}
                    { "key": "value with 'single' quote and unmatched {" }
                ${"\"\"\""}.trimIndent()

                fun check(): String = template
            }
        """.trimIndent()
        val report = CodeChangeValidator.validate(kotlinEntry, validRawKotlin)
        assertTrue("Strings multilinha Kotlin não devem causar falso erro: ${report.errors}", report.passed)
    }

    @Test
    fun patchRepository_restoresDeletedCustomFileFromBackup() {
        val repo = PatchRepository(tempFolder.newFolder("ws_restore_deleted"))
        val pluginPath = "plugins/realce_nitidez.py"
        val pluginCode = """
            def realcar(valor: float) -> float:
                return min(1.0, max(0.0, valor * 1.15))
        """.trimIndent()

        val created = repo.createNewCustomFile(
            rawRelativePath = pluginPath,
            purpose = "Realce de nitidez local",
            initialContent = pluginCode,
            author = "dev"
        )
        assertTrue(created.accepted)

        val (deleted, _) = repo.safeDeleteFile(pluginPath, "dev")
        assertTrue(deleted)
        assertFalse(repo.listCatalogFiles(SourceModule.FUNCOES).any { it.relativePath == pluginPath })

        val deletedBackups = repo.getDeletedCustomBackups()
        val targetBackup = deletedBackups.firstOrNull { it.relativePath == pluginPath }
        assertNotNull("Backup de exclusão segura deve ser listado para restauração", targetBackup)

        val restored = repo.rollbackToBackup(targetBackup!!.backupId, "dev")
        assertTrue(restored.accepted)
        assertTrue(repo.listCatalogFiles(SourceModule.FUNCOES).any { it.relativePath == pluginPath })
        assertEquals(pluginCode, repo.loadSnapshot(pluginPath).activeContent)
    }

    @Test
    fun restrictionsAccessGuard_enforcesThreeSteps_rejectsWrongCredentials_andRelocksOnExit() {
        val logFile = File(tempFolder.newFolder("ws_auth"), "restrictions_access_log.json")
        val guard = RestrictionsAccessGuard(logFile)

        // Estado inicial bloqueado e 100% offline
        assertFalse(guard.isUnlocked())
        assertEquals(RestrictionsAuthStep.LOCKED, guard.getState().step)
        assertTrue(guard.getState().isOfflineLocalOnly)
        assertTrue(RestrictionsAccessGuard.isCentralRestrictionsFile("app/src/main/java/com/nexaforge/studio/engine/restrictions/GenerationRestrictionsEngine.kt"))
        assertTrue(RestrictionsAccessGuard.isCentralRestrictionsFile("app/src/main/java/com/nexaforge/studio/engine/restrictions/MaskRestrictionsEngine.kt"))
        assertFalse(RestrictionsAccessGuard.isCentralRestrictionsFile("app/src/main/java/com/nexaforge/studio/engine/core/MotorCentralGeracaoEdicao.kt"))
        assertFalse(RestrictionsAccessGuard.isCentralRestrictionsFile("rules/nexaforge_rules.json"))
        assertFalse(RestrictionsAccessGuard.isCentralRestrictionsFile("rules/safeguards_core.json"))
        assertFalse(RestrictionsAccessGuard.isCentralRestrictionsFile("app/src/main/java/com/nexaforge/studio/feature/home/HomeScreen.kt"))

        // Etapa 1: cancelamento mantém bloqueado e registra CANCELLED
        val step1 = guard.beginEditAuthorization("Painel RESTRIÇÕES")
        assertEquals(RestrictionsAuthStep.STEP_1_CONFIRMATION, step1.step)
        val afterCancel = guard.cancelConfirmation()
        assertFalse(afterCancel.isEditUnlocked)
        assertEquals(RestrictionsAuthStep.LOCKED, afterCancel.step)
        assertEquals(RestrictionsAccessOutcome.CANCELLED, afterCancel.attemptHistory.first().outcome)

        // Etapa 1 -> Etapa 2 (Continuar)
        guard.beginEditAuthorization("Código central de restrições")
        val step2 = guard.proceedToAuthentication()
        assertEquals(RestrictionsAuthStep.STEP_2_AUTHENTICATION, step2.step)
        assertFalse(step2.isEditUnlocked)

        // Etapa 2: credenciais incorretas -> acesso negado, mantém STEP_2 para nova tentativa, registra DENIED
        val denied1 = guard.authenticate("usuario_errado", "000000")
        assertFalse(denied1)
        assertFalse(guard.isUnlocked())
        assertEquals(RestrictionsAuthStep.STEP_2_AUTHENTICATION, guard.getState().step)
        assertEquals(RestrictionsAccessGuard.ACCESS_DENIED_MESSAGE, guard.getState().errorMessage)
        assertEquals(1, guard.getState().failedAttemptsCount)
        assertEquals(RestrictionsAccessOutcome.DENIED, guard.getState().attemptHistory.first().outcome)

        val denied2 = guard.authenticate("admin25", "999999")
        assertFalse(denied2)
        assertEquals(2, guard.getState().failedAttemptsCount)

        // Etapa 2 -> Etapa 3: credenciais corretas embutidas -> libera edição e registra GRANTED
        val granted = guard.authenticate("admin25", "251540")
        assertTrue(granted)
        assertTrue(guard.isUnlocked())
        assertEquals(RestrictionsAuthStep.STEP_3_UNLOCKED, guard.getState().step)
        assertEquals(RestrictionsAccessOutcome.GRANTED, guard.getState().attemptHistory.first().outcome)

        // Persistência local em disco sem vazar a senha em texto claro
        val rawLog = logFile.readText(Charsets.UTF_8)
        assertFalse("Senha nunca deve ser persistida no histórico local", rawLog.contains("251540"))
        val reloadedGuard = RestrictionsAccessGuard(logFile)
        assertFalse("Nova instância começa sempre bloqueada", reloadedGuard.isUnlocked())
        assertTrue(reloadedGuard.getState().attemptHistory.any { it.outcome == RestrictionsAccessOutcome.GRANTED })
        assertTrue(reloadedGuard.getState().attemptHistory.any { it.outcome == RestrictionsAccessOutcome.DENIED })

        // Ao sair do modo de edição, revoga autorização e exige nova autenticação
        val relocked = guard.lockSession("Saiu do editor de restrições")
        assertFalse(relocked.isEditUnlocked)
        assertEquals(RestrictionsAuthStep.LOCKED, relocked.step)
        assertEquals(RestrictionsAccessOutcome.SESSION_ENDED, relocked.attemptHistory.first().outcome)
        assertFalse(guard.authenticate("admin25", "251540"))
    }

    @Test
    fun patchRepository_createManualBackup_preservesRestorableSnapshot() {
        val repo = PatchRepository(tempFolder.newFolder("ws_manual_backup"))
        val rulesPath = "rules/nexaforge_rules.json"
        val original = repo.loadSnapshot(rulesPath)

        val backup = repo.createManualBackup(
            relativePath = rulesPath,
            content = original.activeContent,
            author = "admin25",
            reason = "Backup manual antes de editar restrições"
        )
        assertTrue(backup.backupId.startsWith("bkp_"))

        val modified = """
            {
              "activeProfile": "Documentário",
              "version": 99,
              "editableRules": {
                "preserveLockedRegions": true,
                "requireExifOrientationFix": true,
                "excludePersonalPhotosFromCodeExports": true
              }
            }
        """.trimIndent()
        val applied = repo.applyChange(rulesPath, modified, "admin25", "Edição de regra")
        assertTrue(applied.accepted)

        val restored = repo.rollbackToBackup(backup.backupId, "admin25")
        assertTrue(restored.accepted)
        assertEquals(original.activeSha256, repo.loadSnapshot(rulesPath).activeSha256)
    }
}

