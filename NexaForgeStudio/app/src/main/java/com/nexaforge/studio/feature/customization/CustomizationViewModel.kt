package com.nexaforge.studio.feature.customization

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nexaforge.studio.core.diagnostics.AppDiagnosticsCenter
import com.nexaforge.studio.customization.CatalogFileEntry
import com.nexaforge.studio.customization.ChangeLifecycleStatus
import com.nexaforge.studio.customization.CodeChangeValidator
import com.nexaforge.studio.customization.DiffStats
import com.nexaforge.studio.customization.PatchBackupRecord
import com.nexaforge.studio.customization.PatchRepository
import com.nexaforge.studio.customization.PatchVersionRecord
import com.nexaforge.studio.customization.SourceModule
import com.nexaforge.studio.customization.ValidationReport
import com.nexaforge.studio.customization.WorkspaceFileSnapshot
import com.nexaforge.studio.data.repository.ProjectRepository
import com.nexaforge.studio.engine.core.MotorCentralGeracaoEdicao
import com.nexaforge.studio.engine.core.RestrictionProfileId
import com.nexaforge.studio.engine.core.RestrictionsSnapshot
import com.nexaforge.studio.engine.core.RuleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class CustomizationUiState(
    val selectedModule: SourceModule = SourceModule.MOTOR,
    val searchQuery: String = "",
    val catalogEntries: List<CatalogFileEntry> = emptyList(),
    val selectedSnapshot: WorkspaceFileSnapshot? = null,
    val editorContent: String = "",
    val canUndoEditor: Boolean = false,
    val authorInput: String = "usuario_local",
    val reasonInput: String = "",
    val diffStats: DiffStats? = null,
    val showDiff: Boolean = false,
    val validationReport: ValidationReport? = null,
    val versionHistory: List<PatchVersionRecord> = emptyList(),
    val backups: List<PatchBackupRecord> = emptyList(),
    val exportedPatchJson: String? = null,
    val excludePersonalPhotosFromExports: Boolean = true,
    val restrictionsSnapshot: RestrictionsSnapshot? = null,
    val isBusy: Boolean = false,
    val statusMessage: String? = null
) {
    val hasUnsavedDraftEdits: Boolean
        get() = selectedSnapshot != null && editorContent != selectedSnapshot.draftContent
}

class CustomizationViewModel(
    private val patchRepository: PatchRepository,
    private val projectRepository: ProjectRepository,
    private val motorCentral: MotorCentralGeracaoEdicao
) : ViewModel() {

    private val _uiState = MutableStateFlow(CustomizationUiState())
    val uiState: StateFlow<CustomizationUiState> = _uiState.asStateFlow()
    private val editorUndoStack = ArrayDeque<String>()

    init {
        viewModelScope.launch {
            val prefs = runCatching { projectRepository.preferencesFlow.first() }.getOrNull()
            val restrictions = withContext(Dispatchers.IO) { motorCentral.getSnapshot() }
            _uiState.update {
                it.copy(
                    excludePersonalPhotosFromExports = prefs?.excludePersonalPhotosFromCodeExports ?: true,
                    restrictionsSnapshot = restrictions
                )
            }
            refreshCatalogAndSelectInitial(SourceModule.MOTOR)
        }
    }

    fun selectModule(module: SourceModule) {
        viewModelScope.launch {
            refreshCatalogAndSelectInitial(module)
        }
    }

    fun updateSearchQuery(query: String) {
        viewModelScope.launch {
            val module = _uiState.value.selectedModule
            val entries = withContext(Dispatchers.IO) {
                patchRepository.listCatalogFiles(module).filter { entry ->
                    query.isBlank() ||
                        entry.displayName.contains(query, ignoreCase = true) ||
                        entry.relativePath.contains(query, ignoreCase = true) ||
                        entry.purpose.contains(query, ignoreCase = true)
                }
            }
            _uiState.update { it.copy(searchQuery = query, catalogEntries = entries) }
        }
    }

    fun selectCatalogFile(relativePath: String) {
        viewModelScope.launch {
            loadFileIntoEditor(relativePath, statusNotice = null)
        }
    }

    fun updateEditorContent(newContent: String) {
        val current = _uiState.value.editorContent
        if (newContent == current) return
        if (editorUndoStack.lastOrNull() != current) {
            if (editorUndoStack.size >= 25) editorUndoStack.removeFirst()
            editorUndoStack.addLast(current)
        }
        applyEditorContentInternal(newContent, statusNotice = null)
    }

    fun clearEditorContent() {
        val current = _uiState.value.editorContent
        if (current.isEmpty()) return
        if (editorUndoStack.size >= 25) editorUndoStack.removeFirst()
        editorUndoStack.addLast(current)
        applyEditorContentInternal("", statusNotice = "Conteúdo do editor limpo (use 'Desfazer' para restaurar).")
    }

    fun pasteEditorContent(pasted: String) {
        val current = _uiState.value.editorContent
        if (pasted == current) return
        if (editorUndoStack.size >= 25) editorUndoStack.removeFirst()
        editorUndoStack.addLast(current)
        applyEditorContentInternal(pasted, statusNotice = "Conteúdo colado no editor.")
    }

    fun undoEditorEdit() {
        if (editorUndoStack.isEmpty()) return
        val previous = editorUndoStack.removeLast()
        applyEditorContentInternal(previous, statusNotice = "Alteração no editor desfeita.")
    }

    private fun applyEditorContentInternal(newContent: String, statusNotice: String?) {
        _uiState.update { state ->
            val snapshot = state.selectedSnapshot
            val diff = if (snapshot != null && state.showDiff) {
                CodeChangeValidator.buildUnifiedDiff(snapshot.activeContent, newContent)
            } else {
                state.diffStats
            }
            state.copy(
                editorContent = newContent,
                canUndoEditor = editorUndoStack.isNotEmpty(),
                diffStats = diff,
                validationReport = null,
                statusMessage = statusNotice ?: state.statusMessage
            )
        }
    }

    fun updateAuthorInput(author: String) {
        _uiState.update { it.copy(authorInput = author) }
    }

    fun updateReasonInput(reason: String) {
        _uiState.update { it.copy(reasonInput = reason) }
    }

    fun toggleDiffPreview() {
        val state = _uiState.value
        val snapshot = state.selectedSnapshot ?: return
        val nextShow = !state.showDiff
        val diff = if (nextShow) {
            CodeChangeValidator.buildUnifiedDiff(
                before = snapshot.activeContent,
                after = state.editorContent,
                beforeLabel = "ativo (${snapshot.activeSha256.take(8)})",
                afterLabel = "editor (${patchRepository.sha256Hex(state.editorContent).take(8)})"
            )
        } else {
            null
        }
        _uiState.update { it.copy(showDiff = nextShow, diffStats = diff) }
    }

    fun saveDraftOnly() {
        val current = _uiState.value
        val path = current.selectedSnapshot?.entry?.relativePath ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val updated = withContext(Dispatchers.IO) {
                patchRepository.saveDraft(path, current.editorContent)
            }
            _uiState.update {
                it.copy(
                    isBusy = false,
                    selectedSnapshot = updated,
                    editorContent = updated.draftContent,
                    statusMessage = "Rascunho salvo (Status: ${ChangeLifecycleStatus.SALVO.label}). Ainda não validado/aplicado."
                )
            }
        }
    }

    fun validateCurrentDraft() {
        val current = _uiState.value
        val path = current.selectedSnapshot?.entry?.relativePath ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val savedSnapshot = withContext(Dispatchers.IO) {
                patchRepository.saveDraft(path, current.editorContent)
                val report = patchRepository.validateDraft(path, current.editorContent)
                val reloaded = patchRepository.loadSnapshot(path)
                reloaded to report
            }
            val report = savedSnapshot.second
            val msg = if (report.passed) {
                if (report.requiresApkRebuild) {
                    "Validado estaticamente (Salvo + Validado). Código nativo ainda NÃO compilado nem aplicado — requer rebuild do APK."
                } else {
                    "Validado com sucesso. Pronto para aplicar com backup automático."
                }
            } else {
                val errText = report.errors.joinToString(" | ")
                AppDiagnosticsCenter.reportRuleBlock(
                    title = "Validação de código reprovada em '$path'",
                    whereHappened = "CustomizationViewModel.validateCurrentDraft -> CodeChangeValidator",
                    moment = "Validação estática do arquivo editado '$path'",
                    blockingReason = errText,
                    triggeringCall = "CustomizationViewModel.validateCurrentDraft(path=$path)"
                )
                "Validação reprovada: $errText"
            }
            _uiState.update {
                it.copy(
                    isBusy = false,
                    selectedSnapshot = savedSnapshot.first,
                    validationReport = report,
                    statusMessage = msg
                )
            }
        }
    }

    fun applyCurrentWithBackup() {
        val current = _uiState.value
        val path = current.selectedSnapshot?.entry?.relativePath ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val result = withContext(Dispatchers.IO) {
                patchRepository.applyChange(
                    relativePath = path,
                    newContent = current.editorContent,
                    author = current.authorInput,
                    reason = current.reasonInput
                )
            }
            if (!result.accepted) {
                AppDiagnosticsCenter.reportRuleBlock(
                    title = "Aplicação de alteração bloqueada em '$path'",
                    whereHappened = "CustomizationViewModel.applyCurrentWithBackup -> PatchRepository.applyChange",
                    moment = "Aplicação com backup automático em '$path'",
                    blockingReason = result.message,
                    triggeringCall = "CustomizationViewModel.applyCurrentWithBackup(path=$path, author=${current.authorInput})"
                )
            }
            loadFileIntoEditor(
                relativePath = path,
                statusNotice = result.message,
                validationOverride = result.validationReport
            )
        }
    }

    fun createNewFileOrFunction(
        relativePath: String,
        purpose: String,
        initialContent: String
    ) {
        val author = _uiState.value.authorInput
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    patchRepository.createNewCustomFile(
                        rawRelativePath = relativePath,
                        purpose = purpose,
                        initialContent = initialContent,
                        author = author
                    )
                }
            }
            outcome.onSuccess { applyRes ->
                if (applyRes.accepted) {
                    val entry = patchRepository.findEntry(relativePath.trim().replace('\\', '/').trimStart('/'))
                    if (entry != null) {
                        val entries = withContext(Dispatchers.IO) { patchRepository.listCatalogFiles(entry.module) }
                        _uiState.update { it.copy(selectedModule = entry.module, catalogEntries = entries) }
                        loadFileIntoEditor(entry.relativePath, statusNotice = applyRes.message, validationOverride = applyRes.validationReport)
                        return@onSuccess
                    }
                }
                if (!applyRes.accepted) {
                    AppDiagnosticsCenter.reportRuleBlock(
                        title = "Criação de arquivo/função recusada",
                        whereHappened = "CustomizationViewModel.createNewFileOrFunction -> PatchRepository.createNewCustomFile",
                        moment = "Criação de código personalizado em '$relativePath'",
                        blockingReason = applyRes.message,
                        triggeringCall = "CustomizationViewModel.createNewFileOrFunction(path=$relativePath)"
                    )
                }
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        validationReport = applyRes.validationReport,
                        statusMessage = applyRes.message
                    )
                }
            }.onFailure { err ->
                val msg = err.message ?: "Falha ao criar arquivo."
                AppDiagnosticsCenter.reportError(
                    title = "Erro ao criar arquivo/função personalizada",
                    whereHappened = "CustomizationViewModel.createNewFileOrFunction",
                    moment = "Criação em '$relativePath'",
                    whatCaused = msg,
                    triggeringCall = "CustomizationViewModel.createNewFileOrFunction(path=$relativePath)",
                    throwable = err
                )
                _uiState.update {
                    it.copy(isBusy = false, statusMessage = msg)
                }
            }
        }
    }

    fun deleteSelectedIfSafe() {
        val current = _uiState.value
        val path = current.selectedSnapshot?.entry?.relativePath ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val (deleted, msg) = withContext(Dispatchers.IO) {
                patchRepository.safeDeleteFile(path, current.authorInput)
            }
            if (deleted) {
                refreshCatalogAndSelectInitial(current.selectedModule, msg)
            } else {
                AppDiagnosticsCenter.reportRuleBlock(
                    title = "Exclusão bloqueada por segurança em '$path'",
                    whereHappened = "CustomizationViewModel.deleteSelectedIfSafe -> PatchRepository.safeDeleteFile",
                    moment = "Tentativa de excluir '$path'",
                    blockingReason = msg,
                    triggeringCall = "CustomizationViewModel.deleteSelectedIfSafe(path=$path)"
                )
                _uiState.update { it.copy(isBusy = false, statusMessage = msg) }
            }
        }
    }

    fun rollbackBackup(backupId: String) {
        val current = _uiState.value
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val res = withContext(Dispatchers.IO) {
                runCatching { patchRepository.rollbackToBackup(backupId, current.authorInput) }
            }
            res.onSuccess { applyRes ->
                val targetPath = applyRes.versionRecord?.relativePath ?: current.selectedSnapshot?.entry?.relativePath
                if (targetPath != null) {
                    loadFileIntoEditor(targetPath, statusNotice = "Rollback concluído: ${applyRes.message}")
                } else {
                    _uiState.update { it.copy(isBusy = false, statusMessage = applyRes.message) }
                }
            }.onFailure { err ->
                val msg = err.message ?: "Falha no rollback."
                AppDiagnosticsCenter.reportError(
                    title = "Falha ao restaurar backup de código",
                    whereHappened = "CustomizationViewModel.rollbackBackup -> PatchRepository.rollbackToBackup",
                    moment = "Rollback para snapshot '$backupId'",
                    whatCaused = msg,
                    triggeringCall = "CustomizationViewModel.rollbackBackup(backupId=$backupId)",
                    throwable = err
                )
                _uiState.update { it.copy(isBusy = false, statusMessage = msg) }
            }
        }
    }

    fun rollbackSelectedToBaseline() {
        val current = _uiState.value
        val path = current.selectedSnapshot?.entry?.relativePath ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val res = withContext(Dispatchers.IO) {
                runCatching { patchRepository.rollbackToBaseline(path, current.authorInput) }
            }
            res.onSuccess { applyRes ->
                loadFileIntoEditor(path, statusNotice = "Baseline restaurado: ${applyRes.message}")
            }.onFailure { err ->
                val msg = err.message ?: "Falha ao restaurar baseline."
                AppDiagnosticsCenter.reportError(
                    title = "Falha ao restaurar baseline original",
                    whereHappened = "CustomizationViewModel.rollbackSelectedToBaseline -> PatchRepository.rollbackToBaseline",
                    moment = "Restauração do arquivo '$path'",
                    whatCaused = msg,
                    triggeringCall = "CustomizationViewModel.rollbackSelectedToBaseline(path=$path)",
                    throwable = err
                )
                _uiState.update { it.copy(isBusy = false, statusMessage = msg) }
            }
        }
    }

    fun exportPatchForSelected(note: String) {
        val current = _uiState.value
        val path = current.selectedSnapshot?.entry?.relativePath ?: return
        viewModelScope.launch {
            val excludePhotos = runCatching {
                projectRepository.preferencesFlow.first().excludePersonalPhotosFromCodeExports
            }.getOrDefault(current.excludePersonalPhotosFromExports)

            val res = withContext(Dispatchers.IO) {
                patchRepository.saveDraft(path, current.editorContent)
                patchRepository.exportPatchBundle(
                    relativePath = path,
                    patchNote = note,
                    author = current.authorInput,
                    excludePersonalPhotos = excludePhotos
                )
            }
            if (!res.success) {
                AppDiagnosticsCenter.reportRuleBlock(
                    title = "Exportação de patch bloqueada",
                    whereHappened = "CustomizationViewModel.exportPatchForSelected -> PatchRepository.exportPatchBundle",
                    moment = "Exportação JSON para '$path'",
                    blockingReason = res.message,
                    triggeringCall = "CustomizationViewModel.exportPatchForSelected(path=$path)"
                )
            }
            _uiState.update {
                it.copy(
                    excludePersonalPhotosFromExports = excludePhotos,
                    exportedPatchJson = if (res.success) res.patchJson else null,
                    statusMessage = res.message
                )
            }
        }
    }

    fun importPatchJson(patchJson: String) {
        val current = _uiState.value
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val excludePhotos = runCatching {
                projectRepository.preferencesFlow.first().excludePersonalPhotosFromCodeExports
            }.getOrDefault(current.excludePersonalPhotosFromExports)

            val res = withContext(Dispatchers.IO) {
                patchRepository.importPatchBundle(
                    patchJson = patchJson,
                    author = current.authorInput,
                    excludePersonalPhotos = excludePhotos
                )
            }
            if (res.success && res.targetPath != null) {
                val entry = withContext(Dispatchers.IO) { patchRepository.findEntry(res.targetPath) }
                if (entry != null) {
                    val entries = withContext(Dispatchers.IO) { patchRepository.listCatalogFiles(entry.module) }
                    _uiState.update { it.copy(selectedModule = entry.module, catalogEntries = entries) }
                    loadFileIntoEditor(entry.relativePath, statusNotice = res.message)
                    return@launch
                }
            }
            if (!res.success) {
                AppDiagnosticsCenter.reportRuleBlock(
                    title = "Importação de patch JSON recusada",
                    whereHappened = "CustomizationViewModel.importPatchJson -> PatchRepository.importPatchBundle",
                    moment = "Importação e validação de patch JSON",
                    blockingReason = res.message,
                    triggeringCall = "CustomizationViewModel.importPatchJson()"
                )
            }
            _uiState.update { it.copy(isBusy = false, statusMessage = res.message) }
        }
    }

    private suspend fun refreshCatalogAndSelectInitial(
        module: SourceModule,
        statusNotice: String? = null
    ) {
        val entries = withContext(Dispatchers.IO) {
            patchRepository.listCatalogFiles(module)
        }
        val firstPath = entries.firstOrNull()?.relativePath
        _uiState.update { it.copy(selectedModule = module, catalogEntries = entries) }
        if (firstPath != null) {
            loadFileIntoEditor(firstPath, statusNotice = statusNotice)
        } else {
            _uiState.update {
                it.copy(
                    isBusy = false,
                    selectedSnapshot = null,
                    editorContent = "",
                    statusMessage = statusNotice ?: "Nenhum arquivo neste módulo."
                )
            }
        }
    }

    private suspend fun loadFileIntoEditor(
        relativePath: String,
        statusNotice: String?,
        validationOverride: ValidationReport? = null
    ) {
        val bundle = withContext(Dispatchers.IO) {
            val snap = patchRepository.loadSnapshot(relativePath)
            val history = patchRepository.getVersionHistory(relativePath)
            val backups = patchRepository.getBackups(relativePath)
            Triple(snap, history, backups)
        }
        val snap = bundle.first
        editorUndoStack.clear()
        val diff = if (_uiState.value.showDiff) {
            CodeChangeValidator.buildUnifiedDiff(snap.activeContent, snap.draftContent)
        } else {
            null
        }
        _uiState.update {
            it.copy(
                isBusy = false,
                selectedSnapshot = snap,
                editorContent = snap.draftContent,
                canUndoEditor = false,
                diffStats = diff,
                validationReport = validationOverride,
                versionHistory = bundle.second,
                backups = bundle.third,
                statusMessage = statusNotice
            )
        }
    }

    fun switchRestrictionProfile(profileId: RestrictionProfileId) {
        val author = _uiState.value.authorInput
        viewModelScope.launch {
            val (res, snapshot) = withContext(Dispatchers.IO) {
                val r = motorCentral.switchActiveProfile(profileId, author)
                r to motorCentral.getSnapshot()
            }
            _uiState.update {
                it.copy(
                    restrictionsSnapshot = snapshot,
                    statusMessage = res.message
                )
            }
        }
    }

    fun updateRestrictionRule(
        profileId: RestrictionProfileId,
        ruleId: String,
        enabled: Boolean,
        termsCsv: String,
        maxNumericText: String
    ) {
        val author = _uiState.value.authorInput
        val parsedTerms = termsCsv.split(',').map { it.trim() }.filter { it.isNotBlank() }
        val parsedNumeric = maxNumericText.trim().takeIf { it.isNotEmpty() }?.replace(',', '.')?.toFloatOrNull()
        viewModelScope.launch {
            val (res, snapshot) = withContext(Dispatchers.IO) {
                val r = motorCentral.updateEditableRule(
                    profileId = profileId,
                    ruleId = ruleId,
                    enabled = enabled,
                    blockedTerms = parsedTerms,
                    maxNumericLimit = parsedNumeric,
                    author = author
                )
                r to motorCentral.getSnapshot()
            }
            if (!res.accepted) {
                AppDiagnosticsCenter.reportRuleBlock(
                    title = "Alteração de regra recusada pelo Motor Central",
                    whereHappened = "CustomizationViewModel.updateRestrictionRule -> MotorCentralGeracaoEdicao.updateEditableRule",
                    moment = "Edição da regra '$ruleId' no perfil ${profileId.displayName}",
                    blockingReason = res.message,
                    triggeringCall = "CustomizationViewModel.updateRestrictionRule(profile=$profileId, ruleId=$ruleId)",
                    ruleId = ruleId
                )
            }
            _uiState.update {
                it.copy(
                    restrictionsSnapshot = snapshot,
                    statusMessage = res.message
                )
            }
        }
    }

    fun addCustomRestrictionRule(
        profileId: RestrictionProfileId,
        title: String,
        description: String,
        scope: RuleScope,
        termsCsv: String
    ) {
        val author = _uiState.value.authorInput
        val parsedTerms = termsCsv.split(',').map { it.trim() }.filter { it.isNotBlank() }
        viewModelScope.launch {
            val (res, snapshot) = withContext(Dispatchers.IO) {
                val r = motorCentral.addCustomRule(
                    profileId = profileId,
                    title = title,
                    description = description,
                    scope = scope,
                    blockedTerms = parsedTerms,
                    author = author
                )
                r to motorCentral.getSnapshot()
            }
            if (!res.accepted) {
                AppDiagnosticsCenter.reportRuleBlock(
                    title = "Criação de regra personalizada recusada",
                    whereHappened = "CustomizationViewModel.addCustomRestrictionRule -> MotorCentralGeracaoEdicao.addCustomRule",
                    moment = "Adição de regra '$title' no perfil ${profileId.displayName}",
                    blockingReason = res.message,
                    triggeringCall = "CustomizationViewModel.addCustomRestrictionRule(profile=$profileId, title=$title)"
                )
            }
            _uiState.update {
                it.copy(
                    restrictionsSnapshot = snapshot,
                    statusMessage = res.message
                )
            }
        }
    }

    fun deleteCustomRestrictionRule(
        profileId: RestrictionProfileId,
        ruleId: String
    ) {
        val author = _uiState.value.authorInput
        viewModelScope.launch {
            val (res, snapshot) = withContext(Dispatchers.IO) {
                val r = motorCentral.deleteCustomRule(
                    profileId = profileId,
                    ruleId = ruleId,
                    author = author
                )
                r to motorCentral.getSnapshot()
            }
            if (!res.accepted) {
                AppDiagnosticsCenter.reportRuleBlock(
                    title = "Exclusão de regra recusada pelo Motor Central",
                    whereHappened = "CustomizationViewModel.deleteCustomRestrictionRule -> MotorCentralGeracaoEdicao.deleteCustomRule",
                    moment = "Tentativa de exclusão da regra '$ruleId'",
                    blockingReason = res.message,
                    triggeringCall = "CustomizationViewModel.deleteCustomRestrictionRule(profile=$profileId, ruleId=$ruleId)",
                    ruleId = ruleId
                )
            }
            _uiState.update {
                it.copy(
                    restrictionsSnapshot = snapshot,
                    statusMessage = res.message
                )
            }
        }
    }

    fun resetRestrictionProfile(profileId: RestrictionProfileId) {
        val author = _uiState.value.authorInput
        viewModelScope.launch {
            val (res, snapshot) = withContext(Dispatchers.IO) {
                val r = motorCentral.resetProfileToDefaults(profileId, author)
                r to motorCentral.getSnapshot()
            }
            _uiState.update {
                it.copy(
                    restrictionsSnapshot = snapshot,
                    statusMessage = res.message
                )
            }
        }
    }

    class Factory(
        private val patchRepository: PatchRepository,
        private val projectRepository: ProjectRepository,
        private val motorCentral: MotorCentralGeracaoEdicao
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return CustomizationViewModel(
                patchRepository = patchRepository,
                projectRepository = projectRepository,
                motorCentral = motorCentral
            ) as T
        }
    }
}
