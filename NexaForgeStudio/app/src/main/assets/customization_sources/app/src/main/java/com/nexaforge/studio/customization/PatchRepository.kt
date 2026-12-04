package com.nexaforge.studio.customization

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.UUID

data class WorkspaceFileSnapshot(
    val entry: CatalogFileEntry,
    val activeContent: String,
    val draftContent: String,
    val activeSha256: String,
    val draftSha256: String,
    val hasPendingDraft: Boolean,
    val lifecycleStatus: ChangeLifecycleStatus,
    val isSaved: Boolean,
    val isValidated: Boolean,
    val isCompiled: Boolean,
    val isAppliedInRuntime: Boolean,
    val requiresApkRebuild: Boolean,
    val lastValidationReport: ValidationReport? = null
)

data class PatchVersionRecord(
    val versionId: String,
    val relativePath: String,
    val author: String,
    val timestampMillis: Long,
    val reason: String,
    val sha256: String,
    val status: ChangeLifecycleStatus,
    val requiresApkRebuild: Boolean,
    val backupId: String?,
    val diffSummary: String
)

data class PatchBackupRecord(
    val backupId: String,
    val relativePath: String,
    val createdAtMillis: Long,
    val reason: String,
    val author: String,
    val previousSha256: String,
    val origin: String
)

data class ApplyChangeResult(
    val accepted: Boolean,
    val status: ChangeLifecycleStatus,
    val requiresApkRebuild: Boolean,
    val isCompiled: Boolean,
    val isAppliedInRuntime: Boolean,
    val backupId: String?,
    val versionRecord: PatchVersionRecord?,
    val validationReport: ValidationReport,
    val message: String
)

data class PatchExportResult(
    val success: Boolean,
    val patchJson: String,
    val sha256After: String,
    val includesPersonalPhotos: Boolean,
    val message: String
)

data class PatchImportResult(
    val success: Boolean,
    val targetPath: String?,
    val backupId: String?,
    val status: ChangeLifecycleStatus,
    val requiresApkRebuild: Boolean,
    val message: String
)

class PatchRepository(
    private val workspaceRoot: File,
    private val realSourceLoader: ((String) -> String?)? = null
) {

    constructor(context: Context) : this(
        workspaceRoot = File(context.filesDir, "nexaforge_customization"),
        realSourceLoader = { relativePath ->
            runCatching {
                context.assets.open("customization_sources/$relativePath")
                    .bufferedReader(Charsets.UTF_8)
                    .use { it.readText() }
            }.getOrNull()
        }
    )

    private val activeDir = File(workspaceRoot, "active")
    private val draftsDir = File(workspaceRoot, "drafts")
    private val backupsDir = File(workspaceRoot, "backups")
    private val historyFile = File(workspaceRoot, "history.json")
    private val backupsIndexFile = File(workspaceRoot, "backups_index.json")
    private val customCatalogFile = File(workspaceRoot, "custom_catalog.json")
    private val validationCacheFile = File(workspaceRoot, "validation_cache.json")

    init {
        workspaceRoot.mkdirs()
        activeDir.mkdirs()
        draftsDir.mkdirs()
        backupsDir.mkdirs()
    }

    fun getWorkspaceRoot(): File = workspaceRoot

    fun listCatalogFiles(moduleFilter: SourceModule? = null): List<CatalogFileEntry> {
        val merged = SourceCatalog.builtInEntries + loadCustomCatalogEntries()
        return if (moduleFilter == null) {
            merged
        } else {
            merged.filter { it.module == moduleFilter }
        }
    }

    fun findEntry(relativePath: String): CatalogFileEntry? {
        val normalized = SourceCatalog.normalizeRelativePath(relativePath)
        return listCatalogFiles().firstOrNull { it.relativePath == normalized }
    }

    fun loadSnapshot(relativePath: String): WorkspaceFileSnapshot {
        val entry = findEntry(relativePath)
            ?: throw IllegalArgumentException("Arquivo não encontrado no catálogo: $relativePath")
        val activeFile = SourceCatalog.resolveSafeWorkspaceFile(activeDir, entry.relativePath)
        val draftFile = SourceCatalog.resolveSafeWorkspaceFile(draftsDir, entry.relativePath)

        val activeContent = if (activeFile.exists() && activeFile.isFile) {
            activeFile.readText(Charsets.UTF_8)
        } else {
            resolveRealBaselineContent(entry)
        }
        val draftContent = if (draftFile.exists() && draftFile.isFile) {
            draftFile.readText(Charsets.UTF_8)
        } else {
            activeContent
        }

        val activeSha = sha256Hex(activeContent)
        val draftSha = sha256Hex(draftContent)
        val hasPendingDraft = draftFile.exists() && draftSha != activeSha
        val latestRecord = getVersionHistory(entry.relativePath).firstOrNull()
        val cachedValidatedSha = readValidationCache()[entry.relativePath]

        val isValidated = cachedValidatedSha == draftSha
        val requiresRebuild = entry.reloadNature.requiresApkRebuild
        val isAppliedRuntime = !requiresRebuild && latestRecord?.status == ChangeLifecycleStatus.APLICADO && !hasPendingDraft

        val lifecycle = when {
            isAppliedRuntime -> ChangeLifecycleStatus.APLICADO
            isValidated -> ChangeLifecycleStatus.VALIDADO
            else -> ChangeLifecycleStatus.SALVO
        }

        return WorkspaceFileSnapshot(
            entry = entry,
            activeContent = activeContent,
            draftContent = draftContent,
            activeSha256 = activeSha,
            draftSha256 = draftSha,
            hasPendingDraft = hasPendingDraft,
            lifecycleStatus = lifecycle,
            isSaved = draftFile.exists() || activeFile.exists(),
            isValidated = isValidated,
            isCompiled = false, // Código fonte editado no dispositivo nunca é compilado no runtime
            isAppliedInRuntime = isAppliedRuntime,
            requiresApkRebuild = requiresRebuild
        )
    }

    fun saveDraft(
        relativePath: String,
        newContent: String
    ): WorkspaceFileSnapshot {
        val entry = findEntry(relativePath)
            ?: throw IllegalArgumentException("Arquivo não encontrado no catálogo: $relativePath")
        val draftFile = SourceCatalog.resolveSafeWorkspaceFile(draftsDir, entry.relativePath)
        draftFile.parentFile?.mkdirs()
        draftFile.writeText(newContent, Charsets.UTF_8)
        return loadSnapshot(entry.relativePath)
    }

    fun createManualBackup(
        relativePath: String,
        content: String,
        author: String,
        reason: String
    ): PatchBackupRecord {
        val entry = findEntry(relativePath)
            ?: throw IllegalArgumentException("Arquivo não encontrado no catálogo: $relativePath")
        val cleanAuthor = author.trim().ifBlank { "usuario_local" }
        val cleanReason = reason.trim().ifBlank { "Backup manual solicitado pelo usuário" }
        val draftFile = SourceCatalog.resolveSafeWorkspaceFile(draftsDir, entry.relativePath)
        draftFile.parentFile?.mkdirs()
        draftFile.writeText(content, Charsets.UTF_8)
        return createAutomaticBackup(
            entry = entry,
            previousContent = content,
            author = cleanAuthor,
            reason = cleanReason,
            origin = "manual"
        )
    }

    fun validateDraft(
        relativePath: String,
        candidateContent: String
    ): ValidationReport {
        val entry = findEntry(relativePath)
            ?: throw IllegalArgumentException("Arquivo não encontrado no catálogo: $relativePath")
        val report = CodeChangeValidator.validate(entry, candidateContent)
        if (report.passed) {
            updateValidationCache(entry.relativePath, sha256Hex(candidateContent))
        }
        return report
    }

    fun applyChange(
        relativePath: String,
        newContent: String,
        author: String,
        reason: String
    ): ApplyChangeResult {
        val entry = findEntry(relativePath)
            ?: throw IllegalArgumentException("Arquivo não encontrado no catálogo: $relativePath")
        val cleanAuthor = author.trim().ifBlank { "usuario_local" }
        val cleanReason = reason.trim().ifBlank { "Alteração via Central de Personalização" }

        val report = CodeChangeValidator.validate(entry, newContent)
        if (!report.passed) {
            return ApplyChangeResult(
                accepted = false,
                status = ChangeLifecycleStatus.SALVO,
                requiresApkRebuild = entry.reloadNature.requiresApkRebuild,
                isCompiled = false,
                isAppliedInRuntime = false,
                backupId = null,
                versionRecord = null,
                validationReport = report,
                message = "Alteração recusada na validação: ${report.errors.firstOrNull() ?: "erro estrutural"}."
            )
        }

        val currentSnapshot = loadSnapshot(entry.relativePath)
        val diffStats = CodeChangeValidator.buildUnifiedDiff(
            before = currentSnapshot.activeContent,
            after = newContent,
            beforeLabel = "a/${entry.relativePath}",
            afterLabel = "b/${entry.relativePath}"
        )

        val backup = createAutomaticBackup(
            entry = entry,
            previousContent = currentSnapshot.activeContent,
            author = cleanAuthor,
            reason = "Backup automático antes de aplicar: $cleanReason",
            origin = "automatico"
        )

        val draftFile = SourceCatalog.resolveSafeWorkspaceFile(draftsDir, entry.relativePath)
        val activeFile = SourceCatalog.resolveSafeWorkspaceFile(activeDir, entry.relativePath)
        draftFile.parentFile?.mkdirs()
        activeFile.parentFile?.mkdirs()
        draftFile.writeText(newContent, Charsets.UTF_8)
        activeFile.writeText(newContent, Charsets.UTF_8)

        val newSha = sha256Hex(newContent)
        updateValidationCache(entry.relativePath, newSha)

        val requiresRebuild = entry.reloadNature.requiresApkRebuild
        val resultingStatus = if (requiresRebuild) {
            ChangeLifecycleStatus.VALIDADO
        } else {
            ChangeLifecycleStatus.APLICADO
        }
        val appliedInRuntime = resultingStatus == ChangeLifecycleStatus.APLICADO

        val versionRecord = PatchVersionRecord(
            versionId = "ver_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}",
            relativePath = entry.relativePath,
            author = cleanAuthor,
            timestampMillis = System.currentTimeMillis(),
            reason = cleanReason,
            sha256 = newSha,
            status = resultingStatus,
            requiresApkRebuild = requiresRebuild,
            backupId = backup.backupId,
            diffSummary = "+${diffStats.additions}/-${diffStats.deletions} linhas"
        )
        appendVersionHistory(versionRecord)

        val msg = if (requiresRebuild) {
            "Patch validado com backup (${backup.backupId}). Por ser ${entry.language.label}, exige novo build do APK para compilar e entrar em produção."
        } else {
            "Alteração validada, salva com backup (${backup.backupId}) e aplicada no workspace local."
        }

        return ApplyChangeResult(
            accepted = true,
            status = resultingStatus,
            requiresApkRebuild = requiresRebuild,
            isCompiled = false,
            isAppliedInRuntime = appliedInRuntime,
            backupId = backup.backupId,
            versionRecord = versionRecord,
            validationReport = report,
            message = msg
        )
    }

    fun createNewCustomFile(
        rawRelativePath: String,
        purpose: String,
        initialContent: String,
        author: String
    ): ApplyChangeResult {
        val normalized = SourceCatalog.validateCreationPath(rawRelativePath)
        if (findEntry(normalized) != null) {
            throw IllegalArgumentException("Já existe um arquivo no catálogo com o caminho $normalized.")
        }
        val language = SourceCatalog.inferLanguage(normalized)
        val module = SourceCatalog.inferModule(normalized, language)
        val reloadNature = if (language == SourceLanguage.KOTLIN || language == SourceLanguage.CPP) {
            ReloadNature.REQUIRES_APK_REBUILD
        } else {
            ReloadNature.HOT_EDITABLE_ASSET
        }
        val entry = CatalogFileEntry(
            relativePath = normalized,
            displayName = normalized.substringAfterLast('/'),
            module = module,
            language = language,
            purpose = purpose.trim().ifBlank { "Módulo/função criada na Central de Personalização" },
            reloadNature = reloadNature,
            dependencies = emptyList(),
            callers = emptyList(),
            isProtectedCore = false,
            defaultContent = initialContent,
            isUserCreated = true
        )

        val report = CodeChangeValidator.validate(entry, initialContent)
        if (!report.passed) {
            return ApplyChangeResult(
                accepted = false,
                status = ChangeLifecycleStatus.SALVO,
                requiresApkRebuild = reloadNature.requiresApkRebuild,
                isCompiled = false,
                isAppliedInRuntime = false,
                backupId = null,
                versionRecord = null,
                validationReport = report,
                message = "Novo arquivo recusado na validação: ${report.errors.firstOrNull() ?: "erro"}."
            )
        }

        val currentCustom = loadCustomCatalogEntries().toMutableList()
        currentCustom.add(entry)
        saveCustomCatalogEntries(currentCustom)

        return applyChange(
            relativePath = entry.relativePath,
            newContent = initialContent,
            author = author,
            reason = "Criação segura de arquivo/função (${entry.displayName})"
        )
    }

    fun safeDeleteFile(relativePath: String, author: String): Pair<Boolean, String> {
        val entry = findEntry(relativePath)
            ?: return false to "Arquivo não encontrado: $relativePath"
        val (allowed, reason) = SourceCatalog.canSafelyDelete(entry)
        if (!allowed) {
            return false to reason
        }

        val snapshot = loadSnapshot(entry.relativePath)
        val backup = createAutomaticBackup(
            entry = entry,
            previousContent = snapshot.activeContent,
            author = author.trim().ifBlank { "usuario_local" },
            reason = "Backup automático antes de excluir ${entry.relativePath}",
            origin = "exclusao_segura"
        )

        val activeFile = SourceCatalog.resolveSafeWorkspaceFile(activeDir, entry.relativePath)
        val draftFile = SourceCatalog.resolveSafeWorkspaceFile(draftsDir, entry.relativePath)
        if (activeFile.exists()) activeFile.delete()
        if (draftFile.exists()) draftFile.delete()

        val updatedCustom = loadCustomCatalogEntries().filterNot { it.relativePath == entry.relativePath }
        saveCustomCatalogEntries(updatedCustom)

        return true to "Arquivo excluído com segurança após backup ${backup.backupId}."
    }

    fun rollbackToBackup(backupId: String, author: String): ApplyChangeResult {
        val backups = getBackups()
        val targetBackup = backups.firstOrNull { it.backupId == backupId }
            ?: throw IllegalArgumentException("Backup não encontrado: $backupId")
        val backupPayload = SourceCatalog.resolveSafeWorkspaceFile(
            File(backupsDir, targetBackup.backupId),
            targetBackup.relativePath
        )
        if (!backupPayload.exists()) {
            throw IllegalStateException("Conteúdo físico do backup ausente: $backupId")
        }
        val restoredContent = backupPayload.readText(Charsets.UTF_8)
        val restoredSha = sha256Hex(restoredContent)
        if (restoredSha != targetBackup.previousSha256) {
            throw IllegalStateException("Integridade do backup comprometida (SHA-256 divergente).")
        }

        if (findEntry(targetBackup.relativePath) == null) {
            val normalized = SourceCatalog.validateCreationPath(targetBackup.relativePath)
            val language = SourceCatalog.inferLanguage(normalized)
            val module = SourceCatalog.inferModule(normalized, language)
            val reloadNature = if (language == SourceLanguage.KOTLIN || language == SourceLanguage.CPP) {
                ReloadNature.REQUIRES_APK_REBUILD
            } else {
                ReloadNature.HOT_EDITABLE_ASSET
            }
            val restoredEntry = CatalogFileEntry(
                relativePath = normalized,
                displayName = normalized.substringAfterLast('/'),
                module = module,
                language = language,
                purpose = "Arquivo restaurado via backup ${targetBackup.backupId}",
                reloadNature = reloadNature,
                dependencies = emptyList(),
                callers = emptyList(),
                isProtectedCore = false,
                defaultContent = restoredContent,
                isUserCreated = true
            )
            val currentCustom = loadCustomCatalogEntries().toMutableList()
            currentCustom.add(restoredEntry)
            saveCustomCatalogEntries(currentCustom)
        }

        return applyChange(
            relativePath = targetBackup.relativePath,
            newContent = restoredContent,
            author = author,
            reason = "Rollback para backup ${targetBackup.backupId}"
        )
    }

    fun rollbackToBaseline(relativePath: String, author: String): ApplyChangeResult {
        val entry = findEntry(relativePath)
            ?: throw IllegalArgumentException("Arquivo não encontrado no catálogo: $relativePath")
        return applyChange(
            relativePath = entry.relativePath,
            newContent = resolveRealBaselineContent(entry),
            author = author,
            reason = "Restauração da versão original de referência (baseline)"
        )
    }

    private fun resolveRealBaselineContent(entry: CatalogFileEntry): String {
        val customLoaded = realSourceLoader?.invoke(entry.relativePath)
        if (!customLoaded.isNullOrBlank()) return customLoaded

        val diskCandidates = listOf(
            File(entry.relativePath),
            File("NexaForgeStudio/${entry.relativePath}")
        )
        diskCandidates.firstOrNull { it.isFile && it.canRead() }?.let { file ->
            runCatching { file.readText(Charsets.UTF_8) }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?.let { return it }
        }
        return entry.defaultContent
    }

    fun exportPatchBundle(
        relativePath: String,
        patchNote: String,
        author: String,
        excludePersonalPhotos: Boolean
    ): PatchExportResult {
        val snapshot = loadSnapshot(relativePath)
        if (excludePersonalPhotos && SourceCatalog.containsBlockedPersonalPhotoReference(snapshot.draftContent)) {
            return PatchExportResult(
                success = false,
                patchJson = "",
                sha256After = "",
                includesPersonalPhotos = false,
                message = "Exportação bloqueada: detectada referência a diretório/URI de foto pessoal."
            )
        }
        val diff = CodeChangeValidator.buildUnifiedDiff(
            before = snapshot.activeContent,
            after = snapshot.draftContent,
            beforeLabel = "a/${snapshot.entry.relativePath}",
            afterLabel = "b/${snapshot.entry.relativePath}"
        )
        val payload = JSONObject().apply {
            put("format", "nexaforge_patch_v1")
            put("relativePath", snapshot.entry.relativePath)
            put("module", snapshot.entry.module.name)
            put("language", snapshot.entry.language.name)
            put("author", author.trim().ifBlank { "usuario_local" })
            put("note", patchNote.trim().ifBlank { "Patch exportado pela Central de Personalização" })
            put("timestampMillis", System.currentTimeMillis())
            put("requiresApkRebuild", snapshot.requiresApkRebuild)
            put("includesPersonalPhotos", false)
            put("personalPhotosExcludedPolicy", excludePersonalPhotos)
            put("sha256Before", snapshot.activeSha256)
            put("sha256After", snapshot.draftSha256)
            put("unifiedDiff", diff.unifiedDiff)
            put("content", snapshot.draftContent)
        }

        return PatchExportResult(
            success = true,
            patchJson = payload.toString(2),
            sha256After = snapshot.draftSha256,
            includesPersonalPhotos = false,
            message = "Patch exportado em JSON com SHA-256 e sem fotos pessoais."
        )
    }

    fun importPatchBundle(
        patchJson: String,
        author: String,
        excludePersonalPhotos: Boolean
    ): PatchImportResult {
        val obj = runCatching { JSONObject(patchJson) }.getOrElse {
            return PatchImportResult(
                success = false,
                targetPath = null,
                backupId = null,
                status = ChangeLifecycleStatus.SALVO,
                requiresApkRebuild = false,
                message = "Patch JSON inválido."
            )
        }

        if (obj.optString("format") != "nexaforge_patch_v1") {
            return PatchImportResult(
                success = false,
                targetPath = null,
                backupId = null,
                status = ChangeLifecycleStatus.SALVO,
                requiresApkRebuild = false,
                message = "Formato de patch não suportado."
            )
        }

        if (excludePersonalPhotos && obj.optBoolean("includesPersonalPhotos", false)) {
            return PatchImportResult(
                success = false,
                targetPath = null,
                backupId = null,
                status = ChangeLifecycleStatus.SALVO,
                requiresApkRebuild = false,
                message = "Patch rejeitado: contém indicação de fotos pessoais anexadas."
            )
        }

        val rawPath = obj.optString("relativePath")
        val normalizedPath = runCatching { SourceCatalog.normalizeRelativePath(rawPath) }.getOrElse {
            return PatchImportResult(
                success = false,
                targetPath = null,
                backupId = null,
                status = ChangeLifecycleStatus.SALVO,
                requiresApkRebuild = false,
                message = "Caminho no patch bloqueado por segurança: ${it.message}"
            )
        }

        val content = obj.optString("content", "")
        val declaredSha = obj.optString("sha256After", "")
        val computedSha = sha256Hex(content)
        if (declaredSha.isNotBlank() && declaredSha != computedSha) {
            return PatchImportResult(
                success = false,
                targetPath = normalizedPath,
                backupId = null,
                status = ChangeLifecycleStatus.SALVO,
                requiresApkRebuild = false,
                message = "Integridade do patch falhou: SHA-256 declarado difere do conteúdo."
            )
        }

        val existing = findEntry(normalizedPath)
        val result = if (existing != null) {
            applyChange(
                relativePath = existing.relativePath,
                newContent = content,
                author = author,
                reason = "Importação de patch: ${obj.optString("note", "sem nota")}"
            )
        } else {
            runCatching {
                createNewCustomFile(
                    rawRelativePath = normalizedPath,
                    purpose = obj.optString("note", "Arquivo importado via patch"),
                    initialContent = content,
                    author = author
                )
            }.getOrElse {
                return PatchImportResult(
                    success = false,
                    targetPath = normalizedPath,
                    backupId = null,
                    status = ChangeLifecycleStatus.SALVO,
                    requiresApkRebuild = false,
                    message = it.message ?: "Destino não permitido para criação via patch."
                )
            }
        }

        return PatchImportResult(
            success = result.accepted,
            targetPath = normalizedPath,
            backupId = result.backupId,
            status = result.status,
            requiresApkRebuild = result.requiresApkRebuild,
            message = result.message
        )
    }

    fun getVersionHistory(relativePath: String? = null): List<PatchVersionRecord> {
        if (!historyFile.exists()) return emptyList()
        val arr = runCatching { JSONArray(historyFile.readText(Charsets.UTF_8)) }.getOrNull() ?: return emptyList()
        val list = mutableListOf<PatchVersionRecord>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val path = o.optString("relativePath")
            if (relativePath == null || path == relativePath) {
                val statusName = o.optString("status", ChangeLifecycleStatus.SALVO.name)
                val status = ChangeLifecycleStatus.entries.firstOrNull { it.name == statusName }
                    ?: ChangeLifecycleStatus.SALVO
                list += PatchVersionRecord(
                    versionId = o.optString("versionId"),
                    relativePath = path,
                    author = o.optString("author"),
                    timestampMillis = o.optLong("timestampMillis"),
                    reason = o.optString("reason"),
                    sha256 = o.optString("sha256"),
                    status = status,
                    requiresApkRebuild = o.optBoolean("requiresApkRebuild", false),
                    backupId = o.optString("backupId").takeIf { it.isNotBlank() },
                    diffSummary = o.optString("diffSummary")
                )
            }
        }
        return list.sortedByDescending { it.timestampMillis }
    }

    fun getBackups(relativePath: String? = null): List<PatchBackupRecord> {
        if (!backupsIndexFile.exists()) return emptyList()
        val arr = runCatching { JSONArray(backupsIndexFile.readText(Charsets.UTF_8)) }.getOrNull() ?: return emptyList()
        val list = mutableListOf<PatchBackupRecord>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val path = o.optString("relativePath")
            if (relativePath == null || path == relativePath) {
                list += PatchBackupRecord(
                    backupId = o.optString("backupId"),
                    relativePath = path,
                    createdAtMillis = o.optLong("createdAtMillis"),
                    reason = o.optString("reason"),
                    author = o.optString("author"),
                    previousSha256 = o.optString("previousSha256"),
                    origin = o.optString("origin")
                )
            }
        }
        return list.sortedByDescending { it.createdAtMillis }
    }

    fun getDeletedCustomBackups(): List<PatchBackupRecord> {
        return getBackups()
            .filter { it.origin == "exclusao_segura" && findEntry(it.relativePath) == null }
            .distinctBy { it.relativePath }
    }

    fun sha256Hex(content: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(content.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun createAutomaticBackup(
        entry: CatalogFileEntry,
        previousContent: String,
        author: String,
        reason: String,
        origin: String
    ): PatchBackupRecord {
        val backupId = "bkp_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(5)}"
        val backupTarget = SourceCatalog.resolveSafeWorkspaceFile(File(backupsDir, backupId), entry.relativePath)
        backupTarget.parentFile?.mkdirs()
        backupTarget.writeText(previousContent, Charsets.UTF_8)

        val record = PatchBackupRecord(
            backupId = backupId,
            relativePath = entry.relativePath,
            createdAtMillis = System.currentTimeMillis(),
            reason = reason,
            author = author,
            previousSha256 = sha256Hex(previousContent),
            origin = origin
        )
        appendBackupRecord(record)
        return record
    }

    private fun appendVersionHistory(record: PatchVersionRecord) {
        val arr = if (historyFile.exists()) {
            runCatching { JSONArray(historyFile.readText(Charsets.UTF_8)) }.getOrElse { JSONArray() }
        } else {
            JSONArray()
        }
        arr.put(
            JSONObject().apply {
                put("versionId", record.versionId)
                put("relativePath", record.relativePath)
                put("author", record.author)
                put("timestampMillis", record.timestampMillis)
                put("reason", record.reason)
                put("sha256", record.sha256)
                put("status", record.status.name)
                put("requiresApkRebuild", record.requiresApkRebuild)
                put("backupId", record.backupId ?: "")
                put("diffSummary", record.diffSummary)
            }
        )
        historyFile.writeText(arr.toString(2), Charsets.UTF_8)
    }

    private fun appendBackupRecord(record: PatchBackupRecord) {
        val arr = if (backupsIndexFile.exists()) {
            runCatching { JSONArray(backupsIndexFile.readText(Charsets.UTF_8)) }.getOrElse { JSONArray() }
        } else {
            JSONArray()
        }
        arr.put(
            JSONObject().apply {
                put("backupId", record.backupId)
                put("relativePath", record.relativePath)
                put("createdAtMillis", record.createdAtMillis)
                put("reason", record.reason)
                put("author", record.author)
                put("previousSha256", record.previousSha256)
                put("origin", record.origin)
            }
        )
        backupsIndexFile.writeText(arr.toString(2), Charsets.UTF_8)
    }

    private fun loadCustomCatalogEntries(): List<CatalogFileEntry> {
        if (!customCatalogFile.exists()) return emptyList()
        val arr = runCatching { JSONArray(customCatalogFile.readText(Charsets.UTF_8)) }.getOrNull() ?: return emptyList()
        val list = mutableListOf<CatalogFileEntry>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val module = SourceModule.entries.firstOrNull { it.name == o.optString("module") } ?: SourceModule.FUNCOES
            val language = SourceLanguage.entries.firstOrNull { it.name == o.optString("language") } ?: SourceLanguage.MARKDOWN
            val reload = ReloadNature.entries.firstOrNull { it.name == o.optString("reloadNature") } ?: ReloadNature.HOT_EDITABLE_ASSET
            list += CatalogFileEntry(
                relativePath = o.optString("relativePath"),
                displayName = o.optString("displayName"),
                module = module,
                language = language,
                purpose = o.optString("purpose"),
                reloadNature = reload,
                dependencies = emptyList(),
                callers = emptyList(),
                isProtectedCore = false,
                defaultContent = o.optString("defaultContent"),
                isUserCreated = true
            )
        }
        return list
    }

    private fun saveCustomCatalogEntries(entries: List<CatalogFileEntry>) {
        val arr = JSONArray()
        entries.forEach { e ->
            arr.put(
                JSONObject().apply {
                    put("relativePath", e.relativePath)
                    put("displayName", e.displayName)
                    put("module", e.module.name)
                    put("language", e.language.name)
                    put("purpose", e.purpose)
                    put("reloadNature", e.reloadNature.name)
                    put("defaultContent", e.defaultContent)
                }
            )
        }
        customCatalogFile.writeText(arr.toString(2), Charsets.UTF_8)
    }

    private fun readValidationCache(): MutableMap<String, String> {
        if (!validationCacheFile.exists()) return mutableMapOf()
        val obj = runCatching { JSONObject(validationCacheFile.readText(Charsets.UTF_8)) }.getOrNull()
            ?: return mutableMapOf()
        val map = mutableMapOf<String, String>()
        obj.keys().forEach { key ->
            map[key] = obj.optString(key)
        }
        return map
    }

    private fun updateValidationCache(relativePath: String, sha256: String) {
        val map = readValidationCache()
        map[relativePath] = sha256
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k, v) }
        validationCacheFile.writeText(obj.toString(2), Charsets.UTF_8)
    }
}
