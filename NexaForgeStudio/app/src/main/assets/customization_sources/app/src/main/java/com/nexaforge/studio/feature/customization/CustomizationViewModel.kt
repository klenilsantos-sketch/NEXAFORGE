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
import com.nexaforge.studio.customization.RestrictionsAccessGuard
import com.nexaforge.studio.customization.RestrictionsAccessState
import com.nexaforge.studio.customization.SourceModule
import com.nexaforge.studio.customization.ValidationReport
import com.nexaforge.studio.customization.WorkspaceFileSnapshot
import com.nexaforge.studio.data.repository.ProjectRepository
import com.nexaforge.studio.engine.core.MotorCentralGeracaoEdicao
import com.nexaforge.studio.engine.core.RestrictionProfileId
import com.nexaforge.studio.engine.core.RestrictionsSnapshot
import com.nexaforge.studio.engine.core.RuleScope
import com.nexaforge.studio.engine.restrictions.AdminRestrictionReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class CustomizationUiState(
    val activeTab: String = "Código",
    val selectedModule: SourceModule = SourceModule.MOTOR,
    val searchQuery: String = "",
    val catalogEntries: List<CatalogFileEntry> = emptyList(),
    val selectedSnapshot: WorkspaceFileSnapshot? = null,
    val editorContent: String = "",
    val canUndoEditor: Boolean = false,
    val canRedoEditor: Boolean = false,
    val authorInput: String = "usuario_local",
    val reasonInput: String = "",
    val diffStats: DiffStats? = null,
    val showDiff: Boolean = false,
    val validationReport: ValidationReport? = null,
    val versionHistory: List<PatchVersionRecord> = emptyList(),
    val backups: List<PatchBackupRecord> = emptyList(),
    val deletedBackups: List<PatchBackupRecord> = emptyList(),
    val exportedPatchJson: String? = null,
    val excludePersonalPhotosFromExports: Boolean = true,
    val restrictionsSnapshot: RestrictionsSnapshot? = null,
    val restrictionsAccessState: RestrictionsAccessState = RestrictionsAccessState(),
    val centralRestrictionsPath: String = CustomizationViewModel.MODULE_1_GENERATION_PATH,
    val generationModuleSnapshot: WorkspaceFileSnapshot? = null,
    val generationEditorContent: String = "",
    val generationValidationReport: ValidationReport? = null,
    val maskModuleSnapshot: WorkspaceFileSnapshot? = null,
    val maskEditorContent: String = "",
    val maskValidationReport: ValidationReport? = null,
    val adminRestrictionReports: List<AdminRestrictionReport> = emptyList(),
    val isBusy: Boolean = false,
    val statusMessage: String? = null
) {
    val hasUnsavedDraftEdits: Boolean
        get() = (selectedSnapshot != null && editorContent != selectedSnapshot.draftContent) ||
            (generationModuleSnapshot != null && generationEditorContent != generationModuleSnapshot.draftContent) ||
            (maskModuleSnapshot != null && maskEditorContent != maskModuleSnapshot.draftContent)

    val isSelectedFileLockedByRestrictionsGuard: Boolean
        get() = RestrictionsAccessGuard.isCentralRestrictionsFile(selectedSnapshot?.entry?.relativePath) &&
            !restrictionsAccessState.isEditUnlocked
}

class CustomizationViewModel(
    private val patchRepository: PatchRepository,
    private val projectRepository: ProjectRepository,
    private val motorCentral: MotorCentralGeracaoEdicao,
    private val restrictionsAccessGuard: RestrictionsAccessGuard = RestrictionsAccessGuard(
        historyFile = File(patchRepository.getWorkspaceRoot(), "restrictions_access_log.json")
    )
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        CustomizationUiState(restrictionsAccessState = restrictionsAccessGuard.getState())
    )
    val uiState: StateFlow<CustomizationUiState> = _uiState.asStateFlow()
    private val editorUndoStack = ArrayDeque<String>()
    private val editorRedoStack = ArrayDeque<String>()

    init {
        viewModelScope.launch {
            val prefs = runCatching { projectRepository.preferencesFlow.first() }.getOrNull()
            val restrictions = withContext(Dispatchers.IO) { motorCentral.getSnapshot() }
            val (genSnap, maskSnap) = withContext(Dispatchers.IO) {
                runCatching { patchRepository.loadSnapshot(MODULE_1_GENERATION_PATH) }.getOrNull() to
                    runCatching { patchRepository.loadSnapshot(MODULE_2_MASK_PATH) }.getOrNull()
            }
            _uiState.update {
                it.copy(
                    excludePersonalPhotosFromExports = prefs?.excludePersonalPhotosFromCodeExports ?: true,
                    restrictionsSnapshot = restrictions,
                    generationModuleSnapshot = genSnap,
                    generationEditorContent = genSnap?.draftContent.orEmpty(),
                    maskModuleSnapshot = maskSnap,
                    maskEditorContent = maskSnap?.draftContent.orEmpty()
                )
            }
            refreshCatalogAndSelectInitial(SourceModule.MOTOR)
        }
        viewModelScope.launch {
            motorCentral.adminReportsFlow.collect { reports ->
                _uiState.update { it.copy(adminRestrictionReports = reports) }
            }
        }
    }

    /**
     * Para que serve: alterna entre a aba geral "Código" e a "Restrições" (Central de Controle das Restrições),
     * garantindo bloqueio da sessão administrativa ao sair da área de restrições e recarga dos Módulos 1 e 2.
     */
    fun selectCustomizationTab(tab: String) {
        val currentTab = _uiState.value.activeTab
        if (currentTab == "Restrições" && tab != "Restrições" && restrictionsAccessGuard.isUnlocked()) {
            lockRestrictionsEditSession("Saída da Central de Controle das Restrições")
        }
        _uiState.update { it.copy(activeTab = tab) }
        if (tab == "Restrições") {
            viewModelScope.launch {
                refreshRestrictionsControlModulesInternal()
                loadFileIntoEditor(_uiState.value.centralRestrictionsPath, statusNotice = null)
            }
        }
    }

    /**
     * Para que serve: abre diretamente a CENTRAL DE CONTROLE DAS RESTRIÇÕES com os dois módulos independentes
     * (Motor de Geração e Motor de Máscaras) carregados para inspeção e edição autenticada.
     */
    fun openRestrictionsControlCenter() {
        _uiState.update { it.copy(activeTab = "Restrições") }
        viewModelScope.launch {
            refreshRestrictionsControlModulesInternal()
            loadFileIntoEditor(_uiState.value.centralRestrictionsPath, statusNotice = null)
        }
    }

    private suspend fun refreshRestrictionsControlModulesInternal() {
        val (genSnap, maskSnap, reports) = withContext(Dispatchers.IO) {
            Triple(
                runCatching { patchRepository.loadSnapshot(MODULE_1_GENERATION_PATH) }.getOrNull(),
                runCatching { patchRepository.loadSnapshot(MODULE_2_MASK_PATH) }.getOrNull(),
                motorCentral.refreshAdminReports()
            )
        }
        _uiState.update { state ->
            state.copy(
                generationModuleSnapshot = genSnap,
                generationEditorContent = genSnap?.draftContent ?: state.generationEditorContent,
                maskModuleSnapshot = maskSnap,
                maskEditorContent = maskSnap?.draftContent ?: state.maskEditorContent,
                adminRestrictionReports = reports
            )
        }
    }

    // -------------------------------------------------------------------------
    // A) MOTOR DE GERAÇÃO (MÓDULO 1) — edição independente protegida por login
    // -------------------------------------------------------------------------

    fun updateGenerationModuleContent(newContent: String) {
        if (!restrictionsAccessGuard.isUnlocked()) {
            requestRestrictionsEditAccess("Editar Módulo 1 — Motor de Geração")
            return
        }
        if (newContent == _uiState.value.generationEditorContent) return
        _uiState.update {
            it.copy(
                generationEditorContent = newContent,
                generationValidationReport = null
            )
        }
    }

    fun saveGenerationModuleDraft() {
        if (!restrictionsAccessGuard.isUnlocked()) {
            requestRestrictionsEditAccess("Salvar alterações no Módulo 1 — Motor de Geração")
            return
        }
        val content = _uiState.value.generationEditorContent
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val updated = withContext(Dispatchers.IO) {
                patchRepository.saveDraft(MODULE_1_GENERATION_PATH, content)
            }
            _uiState.update { state ->
                val syncGeneral = state.selectedSnapshot?.entry?.relativePath == MODULE_1_GENERATION_PATH
                state.copy(
                    isBusy = false,
                    generationModuleSnapshot = updated,
                    generationEditorContent = updated.draftContent,
                    selectedSnapshot = if (syncGeneral) updated else state.selectedSnapshot,
                    editorContent = if (syncGeneral) updated.draftContent else state.editorContent,
                    statusMessage = "Alterações do Módulo 1 (Motor de Geração) salvas no rascunho."
                )
            }
        }
    }

    fun validateGenerationModuleDraft() {
        if (!restrictionsAccessGuard.isUnlocked()) {
            requestRestrictionsEditAccess("Validar Módulo 1 — Motor de Geração")
            return
        }
        val content = _uiState.value.generationEditorContent
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val (reloaded, report) = withContext(Dispatchers.IO) {
                patchRepository.saveDraft(MODULE_1_GENERATION_PATH, content)
                val rep = patchRepository.validateDraft(MODULE_1_GENERATION_PATH, content)
                val snap = patchRepository.loadSnapshot(MODULE_1_GENERATION_PATH)
                snap to rep
            }
            val msg = if (report.passed) {
                "Módulo 1 (Motor de Geração) validado estaticamente com sucesso."
            } else {
                "Validação do Módulo 1 reprovada: ${report.errors.joinToString(" | ")}"
            }
            _uiState.update { state ->
                val syncGeneral = state.selectedSnapshot?.entry?.relativePath == MODULE_1_GENERATION_PATH
                state.copy(
                    isBusy = false,
                    generationModuleSnapshot = reloaded,
                    generationValidationReport = report,
                    selectedSnapshot = if (syncGeneral) reloaded else state.selectedSnapshot,
                    statusMessage = msg
                )
            }
        }
    }

    fun applyGenerationModuleWithBackup() {
        if (!restrictionsAccessGuard.isUnlocked()) {
            requestRestrictionsEditAccess("Aplicar alterações no Módulo 1 — Motor de Geração")
            return
        }
        val current = _uiState.value
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val result = withContext(Dispatchers.IO) {
                patchRepository.applyChange(
                    relativePath = MODULE_1_GENERATION_PATH,
                    newContent = current.generationEditorContent,
                    author = current.authorInput,
                    reason = current.reasonInput.ifBlank { "Edição administrativa do Motor de Geração (Módulo 1)" }
                )
            }
            val reloaded = withContext(Dispatchers.IO) {
                patchRepository.loadSnapshot(MODULE_1_GENERATION_PATH)
            }
            _uiState.update { state ->
                val syncGeneral = state.selectedSnapshot?.entry?.relativePath == MODULE_1_GENERATION_PATH
                state.copy(
                    isBusy = false,
                    generationModuleSnapshot = reloaded,
                    generationEditorContent = reloaded.draftContent,
                    generationValidationReport = result.validationReport,
                    selectedSnapshot = if (syncGeneral) reloaded else state.selectedSnapshot,
                    editorContent = if (syncGeneral) reloaded.draftContent else state.editorContent,
                    statusMessage = "Módulo 1 (Motor de Geração): ${result.message}"
                )
            }
        }
    }

    // -------------------------------------------------------------------------
    // B) MOTOR DE MÁSCARAS (MÓDULO 2) — edição independente protegida por login
    // -------------------------------------------------------------------------

    fun updateMaskModuleContent(newContent: String) {
        if (!restrictionsAccessGuard.isUnlocked()) {
            requestRestrictionsEditAccess("Editar Módulo 2 — Motor de Máscaras")
            return
        }
        if (newContent == _uiState.value.maskEditorContent) return
        _uiState.update {
            it.copy(
                maskEditorContent = newContent,
                maskValidationReport = null
            )
        }
    }

    fun saveMaskModuleDraft() {
        if (!restrictionsAccessGuard.isUnlocked()) {
            requestRestrictionsEditAccess("Salvar alterações no Módulo 2 — Motor de Máscaras")
            return
        }
        val content = _uiState.value.maskEditorContent
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val updated = withContext(Dispatchers.IO) {
                patchRepository.saveDraft(MODULE_2_MASK_PATH, content)
            }
            _uiState.update { state ->
                val syncGeneral = state.selectedSnapshot?.entry?.relativePath == MODULE_2_MASK_PATH
                state.copy(
                    isBusy = false,
                    maskModuleSnapshot = updated,
                    maskEditorContent = updated.draftContent,
                    selectedSnapshot = if (syncGeneral) updated else state.selectedSnapshot,
                    editorContent = if (syncGeneral) updated.draftContent else state.editorContent,
                    statusMessage = "Alterações do Módulo 2 (Motor de Máscaras) salvas no rascunho."
                )
            }
        }
    }

    fun validateMaskModuleDraft() {
        if (!restrictionsAccessGuard.isUnlocked()) {
            requestRestrictionsEditAccess("Validar Módulo 2 — Motor de Máscaras")
            return
        }
        val content = _uiState.value.maskEditorContent
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val (reloaded, report) = withContext(Dispatchers.IO) {
                patchRepository.saveDraft(MODULE_2_MASK_PATH, content)
                val rep = patchRepository.validateDraft(MODULE_2_MASK_PATH, content)
                val snap = patchRepository.loadSnapshot(MODULE_2_MASK_PATH)
                snap to rep
            }
            val msg = if (report.passed) {
                "Módulo 2 (Motor de Máscaras) validado estaticamente com sucesso."
            } else {
                "Validação do Módulo 2 reprovada: ${report.errors.joinToString(" | ")}"
            }
            _uiState.update { state ->
                val syncGeneral = state.selectedSnapshot?.entry?.relativePath == MODULE_2_MASK_PATH
                state.copy(
                    isBusy = false,
                    maskModuleSnapshot = reloaded,
                    maskValidationReport = report,
                    selectedSnapshot = if (syncGeneral) reloaded else state.selectedSnapshot,
                    statusMessage = msg
                )
            }
        }
    }

    fun applyMaskModuleWithBackup() {
        if (!restrictionsAccessGuard.isUnlocked()) {
            requestRestrictionsEditAccess("Aplicar alterações no Módulo 2 — Motor de Máscaras")
            return
        }
        val current = _uiState.value
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val result = withContext(Dispatchers.IO) {
                patchRepository.applyChange(
                    relativePath = MODULE_2_MASK_PATH,
                    newContent = current.maskEditorContent,
                    author = current.authorInput,
                    reason = current.reasonInput.ifBlank { "Edição administrativa do Motor de Máscaras (Módulo 2)" }
                )
            }
            val reloaded = withContext(Dispatchers.IO) {
                patchRepository.loadSnapshot(MODULE_2_MASK_PATH)
            }
            _uiState.update { state ->
                val syncGeneral = state.selectedSnapshot?.entry?.relativePath == MODULE_2_MASK_PATH
                state.copy(
                    isBusy = false,
                    maskModuleSnapshot = reloaded,
                    maskEditorContent = reloaded.draftContent,
                    maskValidationReport = result.validationReport,
                    selectedSnapshot = if (syncGeneral) reloaded else state.selectedSnapshot,
                    editorContent = if (syncGeneral) reloaded.draftContent else state.editorContent,
                    statusMessage = "Módulo 2 (Motor de Máscaras): ${result.message}"
                )
            }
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
        val selectedPath = _uiState.value.selectedSnapshot?.entry?.relativePath
        if (RestrictionsAccessGuard.isCentralRestrictionsFile(selectedPath) && !restrictionsAccessGuard.isUnlocked()) {
            requestRestrictionsEditAccess("Edição do código central de restrições ($selectedPath)")
            return
        }
        val current = _uiState.value.editorContent
        if (newContent == current) return
        if (editorUndoStack.lastOrNull() != current) {
            if (editorUndoStack.size >= 25) editorUndoStack.removeFirst()
            editorUndoStack.addLast(current)
        }
        editorRedoStack.clear()
        applyEditorContentInternal(newContent, statusNotice = null)
    }

    fun clearEditorContent() {
        val selectedPath = _uiState.value.selectedSnapshot?.entry?.relativePath
        if (RestrictionsAccessGuard.isCentralRestrictionsFile(selectedPath) && !restrictionsAccessGuard.isUnlocked()) {
            requestRestrictionsEditAccess("Limpar código central de restrições ($selectedPath)")
            return
        }
        val current = _uiState.value.editorContent
        if (current.isEmpty()) return
        if (editorUndoStack.size >= 25) editorUndoStack.removeFirst()
        editorUndoStack.addLast(current)
        editorRedoStack.clear()
        applyEditorContentInternal("", statusNotice = "Conteúdo do editor limpo (use 'Desfazer' para restaurar).")
    }

    fun pasteEditorContent(pasted: String) {
        val selectedPath = _uiState.value.selectedSnapshot?.entry?.relativePath
        if (RestrictionsAccessGuard.isCentralRestrictionsFile(selectedPath) && !restrictionsAccessGuard.isUnlocked()) {
            requestRestrictionsEditAccess("Colar trecho no código central de restrições ($selectedPath)")
            return
        }
        val current = _uiState.value.editorContent
        if (pasted == current) return
        if (editorUndoStack.size >= 25) editorUndoStack.removeFirst()
        editorUndoStack.addLast(current)
        editorRedoStack.clear()
        applyEditorContentInternal(pasted, statusNotice = "Conteúdo colado no editor.")
    }

    fun undoEditorEdit() {
        val selectedPath = _uiState.value.selectedSnapshot?.entry?.relativePath
        if (RestrictionsAccessGuard.isCentralRestrictionsFile(selectedPath) && !restrictionsAccessGuard.isUnlocked()) {
            requestRestrictionsEditAccess("Desfazer alteração nas restrições ($selectedPath)")
            return
        }
        if (editorUndoStack.isEmpty()) return
        val current = _uiState.value.editorContent
        if (editorRedoStack.size >= 25) editorRedoStack.removeFirst()
        editorRedoStack.addLast(current)
        val previous = editorUndoStack.removeLast()
        applyEditorContentInternal(previous, statusNotice = "Alteração no editor desfeita.")
    }

    fun redoEditorEdit() {
        val selectedPath = _uiState.value.selectedSnapshot?.entry?.relativePath
        if (RestrictionsAccessGuard.isCentralRestrictionsFile(selectedPath) && !restrictionsAccessGuard.isUnlocked()) {
            requestRestrictionsEditAccess("Refazer alteração nas restrições ($selectedPath)")
            return
        }
        if (editorRedoStack.isEmpty()) return
        val current = _uiState.value.editorContent
        if (editorUndoStack.size >= 25) editorUndoStack.removeFirst()
        editorUndoStack.addLast(current)
        val next = editorRedoStack.removeLast()
        applyEditorContentInternal(next, statusNotice = "Alteração no editor refeita.")
    }

    fun searchAndReplaceInEditor(
        searchQuery: String,
        replacement: String,
        replaceAll: Boolean = true,
        ignoreCase: Boolean = false
    ) {
        val selectedPath = _uiState.value.selectedSnapshot?.entry?.relativePath
        if (RestrictionsAccessGuard.isCentralRestrictionsFile(selectedPath) && !restrictionsAccessGuard.isUnlocked()) {
            requestRestrictionsEditAccess("Pesquisar e substituir no código de restrições")
            return
        }
        if (searchQuery.isEmpty()) {
            _uiState.update { it.copy(statusMessage = "Informe o trecho a pesquisar antes de substituir.") }
            return
        }
        val current = _uiState.value.editorContent
        val index = current.indexOf(searchQuery, ignoreCase = ignoreCase)
        if (index < 0) {
            _uiState.update { it.copy(statusMessage = "Trecho \"$searchQuery\" não encontrado no código atual.") }
            return
        }
        val updated = if (replaceAll) {
            current.replace(searchQuery, replacement, ignoreCase = ignoreCase)
        } else {
            current.replaceRange(index, index + searchQuery.length, replacement)
        }
        if (updated == current) return
        if (editorUndoStack.size >= 25) editorUndoStack.removeFirst()
        editorUndoStack.addLast(current)
        editorRedoStack.clear()
        applyEditorContentInternal(
            updated,
            statusNotice = if (replaceAll) {
                "Substituições aplicadas para \"$searchQuery\"."
            } else {
                "Primeira ocorrência de \"$searchQuery\" substituída."
            }
        )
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
                canRedoEditor = editorRedoStack.isNotEmpty(),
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
        if (RestrictionsAccessGuard.isCentralRestrictionsFile(path) && !restrictionsAccessGuard.isUnlocked()) {
            requestRestrictionsEditAccess("Salvar rascunho de restrições ($path)")
            return
        }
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

    fun createManualBackupForSelected() {
        val current = _uiState.value
        val path = current.selectedSnapshot?.entry?.relativePath ?: return
        if (RestrictionsAccessGuard.isCentralRestrictionsFile(path) && !restrictionsAccessGuard.isUnlocked()) {
            requestRestrictionsEditAccess("Criar backup do código de restrições ($path)")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val backup = withContext(Dispatchers.IO) {
                patchRepository.createManualBackup(
                    relativePath = path,
                    content = current.editorContent,
                    author = current.authorInput,
                    reason = current.reasonInput.ifBlank { "Backup manual no editor" }
                )
            }
            loadFileIntoEditor(
                relativePath = path,
                statusNotice = "Backup manual criado com SHA-256 (${backup.backupId})."
            )
        }
    }

    fun validateCurrentDraft() {
        val current = _uiState.value
        val path = current.selectedSnapshot?.entry?.relativePath ?: return
        if (RestrictionsAccessGuard.isCentralRestrictionsFile(path) && !restrictionsAccessGuard.isUnlocked()) {
            requestRestrictionsEditAccess("Validar código de restrições ($path)")
            return
        }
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
        if (RestrictionsAccessGuard.isCentralRestrictionsFile(path) && !restrictionsAccessGuard.isUnlocked()) {
            requestRestrictionsEditAccess("Aplicar alterações no código de restrições ($path)")
            return
        }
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
            var finalNotice = result.message
            if (result.accepted && path == "rules/nexaforge_rules.json") {
                val syncNotice = syncWorkspaceRulesToMotorCentral(current.editorContent, current.authorInput)
                if (syncNotice != null) finalNotice = "${result.message} $syncNotice"
            } else if (!result.accepted) {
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
                statusNotice = finalNotice,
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
        if (RestrictionsAccessGuard.isCentralRestrictionsFile(path) && !restrictionsAccessGuard.isUnlocked()) {
            requestRestrictionsEditAccess("Excluir item de restrições ($path)")
            return
        }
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
        val currentPath = current.selectedSnapshot?.entry?.relativePath
        if (RestrictionsAccessGuard.isCentralRestrictionsFile(currentPath) && !restrictionsAccessGuard.isUnlocked()) {
            requestRestrictionsEditAccess("Restaurar backup de restrições ($currentPath)")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val res = withContext(Dispatchers.IO) {
                runCatching { patchRepository.rollbackToBackup(backupId, current.authorInput) }
            }
            res.onSuccess { applyRes ->
                val targetPath = applyRes.versionRecord?.relativePath ?: current.selectedSnapshot?.entry?.relativePath
                if (targetPath != null) {
                    val restoredEntry = withContext(Dispatchers.IO) { patchRepository.findEntry(targetPath) }
                    if (restoredEntry != null) {
                        val entries = withContext(Dispatchers.IO) { patchRepository.listCatalogFiles(restoredEntry.module) }
                        _uiState.update { it.copy(selectedModule = restoredEntry.module, catalogEntries = entries) }
                    }
                    var notice = "Rollback concluído: ${applyRes.message}"
                    if (applyRes.accepted && targetPath == "rules/nexaforge_rules.json") {
                        val restoredText = withContext(Dispatchers.IO) {
                            patchRepository.loadSnapshot(targetPath).activeContent
                        }
                        val syncNotice = syncWorkspaceRulesToMotorCentral(restoredText, current.authorInput)
                        if (syncNotice != null) notice = "$notice $syncNotice"
                    }
                    loadFileIntoEditor(targetPath, statusNotice = notice)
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
        if (RestrictionsAccessGuard.isCentralRestrictionsFile(path) && !restrictionsAccessGuard.isUnlocked()) {
            requestRestrictionsEditAccess("Restaurar baseline de restrições ($path)")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val res = withContext(Dispatchers.IO) {
                runCatching { patchRepository.rollbackToBaseline(path, current.authorInput) }
            }
            res.onSuccess { applyRes ->
                var notice = "Baseline restaurado: ${applyRes.message}"
                if (applyRes.accepted && path == "rules/nexaforge_rules.json") {
                    val baselineText = withContext(Dispatchers.IO) {
                        patchRepository.loadSnapshot(path).activeContent
                    }
                    val syncNotice = syncWorkspaceRulesToMotorCentral(baselineText, current.authorInput)
                    if (syncNotice != null) notice = "$notice $syncNotice"
                }
                loadFileIntoEditor(path, statusNotice = notice)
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
                var notice = res.message
                if (res.targetPath == "rules/nexaforge_rules.json") {
                    val importedText = withContext(Dispatchers.IO) {
                        patchRepository.loadSnapshot(res.targetPath).activeContent
                    }
                    val syncNotice = syncWorkspaceRulesToMotorCentral(importedText, current.authorInput)
                    if (syncNotice != null) notice = "$notice $syncNotice"
                }
                val entry = withContext(Dispatchers.IO) { patchRepository.findEntry(res.targetPath) }
                if (entry != null) {
                    val entries = withContext(Dispatchers.IO) { patchRepository.listCatalogFiles(entry.module) }
                    _uiState.update { it.copy(selectedModule = entry.module, catalogEntries = entries) }
                    loadFileIntoEditor(entry.relativePath, statusNotice = notice)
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
        val (entries, deletedBackups) = withContext(Dispatchers.IO) {
            patchRepository.listCatalogFiles(module) to patchRepository.getDeletedCustomBackups()
        }
        val firstPath = entries.firstOrNull()?.relativePath
        _uiState.update { it.copy(selectedModule = module, catalogEntries = entries, deletedBackups = deletedBackups) }
        if (firstPath != null) {
            loadFileIntoEditor(firstPath, statusNotice = statusNotice)
        } else {
            _uiState.update {
                it.copy(
                    isBusy = false,
                    selectedSnapshot = null,
                    editorContent = "",
                    deletedBackups = deletedBackups,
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
            val deleted = patchRepository.getDeletedCustomBackups()
            listOf(snap, history, backups, deleted)
        }
        @Suppress("UNCHECKED_CAST")
        val snap = bundle[0] as WorkspaceFileSnapshot
        @Suppress("UNCHECKED_CAST")
        val history = bundle[1] as List<PatchVersionRecord>
        @Suppress("UNCHECKED_CAST")
        val backups = bundle[2] as List<PatchBackupRecord>
        @Suppress("UNCHECKED_CAST")
        val deleted = bundle[3] as List<PatchBackupRecord>
        editorUndoStack.clear()
        editorRedoStack.clear()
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
                canRedoEditor = false,
                diffStats = diff,
                validationReport = validationOverride,
                versionHistory = history,
                backups = backups,
                deletedBackups = deleted,
                centralRestrictionsPath = if (RestrictionsAccessGuard.isCentralRestrictionsFile(snap.entry.relativePath)) {
                    snap.entry.relativePath
                } else {
                    it.centralRestrictionsPath
                },
                statusMessage = statusNotice
            )
        }
    }

    private suspend fun syncWorkspaceRulesToMotorCentral(
        jsonContent: String,
        author: String
    ): String? {
        val (mutation, snapshot, policy) = withContext(Dispatchers.IO) {
            val mut = motorCentral.applyWorkspaceRulesJson(
                jsonContent = jsonContent,
                author = author,
                recordAudit = true,
                syncWorkspaceFile = false
            )
            Triple(mut, motorCentral.getSnapshot(), motorCentral.getWorkspaceRulesPolicy())
        }
        if (mutation.accepted) {
            runCatching {
                projectRepository.setExcludePersonalPhotosFromCodeExports(policy.excludePersonalPhotosFromCodeExports)
            }
            _uiState.update {
                it.copy(
                    restrictionsSnapshot = snapshot,
                    excludePersonalPhotosFromExports = policy.excludePersonalPhotosFromCodeExports
                )
            }
            return "Sincronizado no Motor Central (${snapshot.activeProfileId.displayName})."
        }
        return mutation.message
    }

    private suspend fun refreshRulesEditorIfSelected(statusNotice: String) {
        if (_uiState.value.selectedSnapshot?.entry?.relativePath == "rules/nexaforge_rules.json") {
            loadFileIntoEditor("rules/nexaforge_rules.json", statusNotice = statusNotice)
        }
    }

    fun selectCentralRestrictionsFile(relativePath: String) {
        if (!RestrictionsAccessGuard.isCentralRestrictionsFile(relativePath)) return
        _uiState.update { it.copy(centralRestrictionsPath = relativePath) }
        viewModelScope.launch {
            loadFileIntoEditor(relativePath, statusNotice = null)
        }
    }

    fun requestRestrictionsEditAccess(targetDescription: String = "Código central das restrições") {
        val next = restrictionsAccessGuard.beginEditAuthorization(targetDescription)
        _uiState.update { it.copy(restrictionsAccessState = next) }
    }

    fun cancelRestrictionsConfirmation() {
        val next = restrictionsAccessGuard.cancelConfirmation()
        _uiState.update {
            it.copy(
                restrictionsAccessState = next,
                statusMessage = "Edição das restrições cancelada."
            )
        }
    }

    fun proceedRestrictionsToAuthentication() {
        val next = restrictionsAccessGuard.proceedToAuthentication()
        _uiState.update { it.copy(restrictionsAccessState = next) }
    }

    fun cancelRestrictionsAuthentication() {
        val next = restrictionsAccessGuard.cancelAuthentication()
        _uiState.update {
            it.copy(
                restrictionsAccessState = next,
                statusMessage = "Autenticação local cancelada; painel mantido em somente leitura."
            )
        }
    }

    fun authenticateRestrictionsAccess(username: String, password: String): Boolean {
        val granted = restrictionsAccessGuard.authenticate(username, password)
        val next = restrictionsAccessGuard.getState()
        _uiState.update {
            it.copy(
                restrictionsAccessState = next,
                statusMessage = if (granted) {
                    "Acesso autorizado localmente. Editor completo do código central de restrições liberado."
                } else {
                    next.errorMessage
                }
            )
        }
        return granted
    }

    fun lockRestrictionsEditSession(reason: String = "Sessão de edição de restrições encerrada.") {
        val next = restrictionsAccessGuard.lockSession(reason)
        _uiState.update {
            it.copy(
                restrictionsAccessState = next,
                statusMessage = if (reason.isNotBlank() && next.attemptHistory.firstOrNull()?.detail == reason) {
                    reason
                } else {
                    it.statusMessage
                }
            )
        }
    }

    fun switchRestrictionProfile(profileId: RestrictionProfileId) {
        if (!restrictionsAccessGuard.isUnlocked()) {
            requestRestrictionsEditAccess("Alterar perfil de restrições (${profileId.displayName})")
            return
        }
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
            if (res.accepted) refreshRulesEditorIfSelected(res.message)
        }
    }

    fun updateRestrictionRule(
        profileId: RestrictionProfileId,
        ruleId: String,
        enabled: Boolean,
        termsCsv: String,
        maxNumericText: String
    ) {
        if (!restrictionsAccessGuard.isUnlocked()) {
            requestRestrictionsEditAccess("Modificar regra '$ruleId'")
            return
        }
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
            if (res.accepted) refreshRulesEditorIfSelected(res.message)
        }
    }

    fun addCustomRestrictionRule(
        profileId: RestrictionProfileId,
        title: String,
        description: String,
        scope: RuleScope,
        termsCsv: String
    ) {
        if (!restrictionsAccessGuard.isUnlocked()) {
            requestRestrictionsEditAccess("Adicionar regra personalizada '$title'")
            return
        }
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
            if (res.accepted) refreshRulesEditorIfSelected(res.message)
        }
    }

    fun deleteCustomRestrictionRule(
        profileId: RestrictionProfileId,
        ruleId: String
    ) {
        if (!restrictionsAccessGuard.isUnlocked()) {
            requestRestrictionsEditAccess("Excluir regra '$ruleId'")
            return
        }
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
            if (res.accepted) refreshRulesEditorIfSelected(res.message)
        }
    }

    fun resetRestrictionProfile(profileId: RestrictionProfileId) {
        if (!restrictionsAccessGuard.isUnlocked()) {
            requestRestrictionsEditAccess("Restaurar padrão do perfil ${profileId.displayName}")
            return
        }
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
            if (res.accepted) refreshRulesEditorIfSelected(res.message)
        }
    }

    fun refreshAdminReports() {
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                motorCentral.refreshAdminReports()
            }
            _uiState.update {
                it.copy(
                    adminRestrictionReports = loaded,
                    statusMessage = "Relatórios administrativos atualizados (${loaded.size})."
                )
            }
        }
    }

    fun markAdminReportResolved(reportId: String, note: String = "") {
        if (!restrictionsAccessGuard.isUnlocked()) {
            requestRestrictionsEditAccess("Marcar relatório administrativo '$reportId' como corrigido")
            return
        }
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                motorCentral.markAdminReportResolved(reportId, note)
            }
            _uiState.update {
                it.copy(
                    statusMessage = if (ok) {
                        "Relatório $reportId marcado como corrigido."
                    } else {
                        "Relatório $reportId não encontrado."
                    }
                )
            }
        }
    }

    fun deleteAdminReport(reportId: String) {
        if (!restrictionsAccessGuard.isUnlocked()) {
            requestRestrictionsEditAccess("Excluir relatório administrativo '$reportId'")
            return
        }
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                motorCentral.deleteAdminReport(reportId)
            }
            _uiState.update {
                it.copy(
                    statusMessage = if (ok) {
                        "Relatório $reportId removido da Área de Relatórios do Admin."
                    } else {
                        "Relatório $reportId não encontrado."
                    }
                )
            }
        }
    }

    fun clearResolvedAdminReports() {
        if (!restrictionsAccessGuard.isUnlocked()) {
            requestRestrictionsEditAccess("Limpar relatórios administrativos corrigidos")
            return
        }
        viewModelScope.launch {
            val removed = withContext(Dispatchers.IO) {
                motorCentral.clearResolvedAdminReports()
            }
            _uiState.update {
                it.copy(
                    statusMessage = "$removed relatório(s) já corrigido(s) removido(s)."
                )
            }
        }
    }

    class Factory(
        private val patchRepository: PatchRepository,
        private val projectRepository: ProjectRepository,
        private val motorCentral: MotorCentralGeracaoEdicao,
        private val restrictionsAccessGuard: RestrictionsAccessGuard? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return CustomizationViewModel(
                patchRepository = patchRepository,
                projectRepository = projectRepository,
                motorCentral = motorCentral,
                restrictionsAccessGuard = restrictionsAccessGuard ?: RestrictionsAccessGuard(
                    historyFile = File(patchRepository.getWorkspaceRoot(), "restrictions_access_log.json")
                )
            ) as T
        }
    }

    companion object {
        const val MODULE_1_GENERATION_PATH =
            "app/src/main/java/com/nexaforge/studio/engine/restrictions/GenerationRestrictionsEngine.kt"
        const val MODULE_2_MASK_PATH =
            "app/src/main/java/com/nexaforge/studio/engine/restrictions/MaskRestrictionsEngine.kt"
    }
}
