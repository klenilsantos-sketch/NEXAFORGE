package com.nexaforge.studio

import com.nexaforge.studio.customization.ChangeLifecycleStatus
import com.nexaforge.studio.customization.CodeChangeValidator
import com.nexaforge.studio.customization.PatchRepository
import com.nexaforge.studio.customization.SourceCatalog
import com.nexaforge.studio.customization.SourceModule
import org.json.JSONObject
import org.junit.Assert.assertEquals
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
                "preserveLockedRegions": true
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
    fun codeChangeValidator_generatesAccurateUnifiedDiffAndBlocksCoreSafeguardTampering() {
        val diff = CodeChangeValidator.buildUnifiedDiff(
            before = "linha 1\nlinha 2",
            after = "linha 1\nlinha 2 editada\nlinha 3"
        )
        assertTrue(diff.hasChanges)
        assertTrue(diff.additions >= 2)
        assertTrue(diff.deletions >= 1)
        assertTrue(diff.unifiedDiff.contains("+linha 2 editada"))

        val coreRules = SourceCatalog.builtInEntries.first {
            it.relativePath == "rules/safeguards_core.json"
        }
        val tamperedSafeguards = """
            {
              "immutableSafeguards": [],
              "legalSafeguardsEditable": true
            }
        """.trimIndent()
        val report = CodeChangeValidator.validate(coreRules, tamperedSafeguards)
        assertFalse("Salvaguardas centrais não podem ser esvaziadas ou liberadas", report.passed)
    }
}
