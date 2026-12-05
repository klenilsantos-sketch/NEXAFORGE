package com.nexaforge.studio.feature.customization

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexaforge.studio.customization.RestrictionsAccessGuard
import com.nexaforge.studio.customization.RestrictionsAccessOutcome
import com.nexaforge.studio.customization.RestrictionsAuthStep
import com.nexaforge.studio.customization.SourceModule
import com.nexaforge.studio.engine.core.RestrictionProfileId
import com.nexaforge.studio.engine.core.RuleScope
import com.nexaforge.studio.engine.restrictions.AdminRestrictionReport
import com.nexaforge.studio.ui.components.NexaScreenScaffold
import com.nexaforge.studio.ui.components.SecondaryMenuAction
import com.nexaforge.studio.ui.components.TaskStatusStrip
import com.nexaforge.studio.ui.components.TaskVisualState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CustomizationScreen(
    uiState: CustomizationUiState,
    onSelectTab: (String) -> Unit = {},
    onSelectModule: (SourceModule) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSelectFile: (String) -> Unit,
    onSelectCentralRestrictionsFile: (String) -> Unit = {},
    onGenerationModuleContentChange: (String) -> Unit = {},
    onSaveGenerationModuleDraft: () -> Unit = {},
    onValidateGenerationModuleDraft: () -> Unit = {},
    onApplyGenerationModuleWithBackup: () -> Unit = {},
    onMaskModuleContentChange: (String) -> Unit = {},
    onSaveMaskModuleDraft: () -> Unit = {},
    onValidateMaskModuleDraft: () -> Unit = {},
    onApplyMaskModuleWithBackup: () -> Unit = {},
    onEditorContentChange: (String) -> Unit,
    onClearEditorContent: () -> Unit = {},
    onPasteEditorContent: (String) -> Unit = {},
    onUndoEditorEdit: () -> Unit = {},
    onRedoEditorEdit: () -> Unit = {},
    onSearchReplaceEditor: (String, String, Boolean, Boolean) -> Unit = { _, _, _, _ -> },
    onAuthorChange: (String) -> Unit,
    onReasonChange: (String) -> Unit,
    onSaveDraft: () -> Unit,
    onCreateManualBackup: () -> Unit = {},
    onValidateDraft: () -> Unit,
    onToggleDiff: () -> Unit,
    onApplyWithBackup: () -> Unit,
    onCreateNewFile: (relativePath: String, purpose: String, initialContent: String) -> Unit,
    onDeleteSelectedIfSafe: () -> Unit,
    onRollbackBackup: (String) -> Unit,
    onRollbackBaseline: () -> Unit,
    onExportPatch: (String) -> Unit,
    onImportPatch: (String) -> Unit,
    onSwitchRestrictionProfile: (RestrictionProfileId) -> Unit,
    onUpdateRestrictionRule: (RestrictionProfileId, String, Boolean, String, String) -> Unit,
    onAddCustomRestrictionRule: (RestrictionProfileId, String, String, RuleScope, String) -> Unit,
    onDeleteCustomRestrictionRule: (RestrictionProfileId, String) -> Unit = { _, _ -> },
    onResetRestrictionProfile: (RestrictionProfileId) -> Unit,
    onRequestRestrictionsEditAccess: (String) -> Unit = {},
    onCancelRestrictionsConfirmation: () -> Unit = {},
    onProceedRestrictionsToAuth: () -> Unit = {},
    onCancelRestrictionsAuth: () -> Unit = {},
    onAuthenticateRestrictions: (String, String) -> Boolean = { _, _ -> false },
    onLockRestrictionsSession: (String) -> Unit = {},
    onMarkAdminReportResolved: (String, String) -> Unit = { _, _ -> },
    onDeleteAdminReport: (String) -> Unit = {},
    onClearResolvedAdminReports: () -> Unit = {},
    onRefreshAdminReports: () -> Unit = {},
    onNavigateBack: () -> Unit
) {
    var fallbackActiveTab by rememberSaveable { mutableStateOf(uiState.activeTab) }
    val activeTab = if (uiState.activeTab == "Restrições" || uiState.activeTab == "Código") {
        uiState.activeTab
    } else {
        fallbackActiveTab
    }
    var showCreateDialog by rememberSaveable { mutableStateOf(false) }
    var showPatchDialog by rememberSaveable { mutableStateOf(false) }
    var showHistoryDialog by rememberSaveable { mutableStateOf(false) }
    var showNewRuleDialog by rememberSaveable { mutableStateOf(false) }
    var showSearchReplacePanel by rememberSaveable { mutableStateOf(false) }
    var findQueryInput by rememberSaveable { mutableStateOf("") }
    var replaceValueInput by rememberSaveable { mutableStateOf("") }
    var findIgnoreCase by rememberSaveable { mutableStateOf(false) }
    var authUsernameInput by rememberSaveable { mutableStateOf("") }
    var authPasswordInput by rememberSaveable { mutableStateOf("") }
    var showAuthPassword by rememberSaveable { mutableStateOf(false) }
    var newFilePath by rememberSaveable { mutableStateOf("plugins/filtro_custom.py") }
    var newFilePurpose by rememberSaveable { mutableStateOf("Função personalizada") }
    var newFileBody by rememberSaveable {
        mutableStateOf("def executar_plugin(valor: float) -> float:\n    return round(float(valor), 2)")
    }
    var patchNote by rememberSaveable { mutableStateOf("Ajuste técnico exportado") }
    var importPatchInput by rememberSaveable { mutableStateOf("") }
    var newRuleTitle by rememberSaveable { mutableStateOf("") }
    var newRuleDescription by rememberSaveable { mutableStateOf("") }
    var newRuleTerms by rememberSaveable { mutableStateOf("") }
    var newRuleScope by rememberSaveable { mutableStateOf(RuleScope.PROMPT) }
    val clipboard = LocalClipboardManager.current

    val accessState = uiState.restrictionsAccessState
    val isRestrictionsUnlocked = accessState.isEditUnlocked

    DisposableEffect(Unit) {
        onDispose {
            onLockRestrictionsSession("Saída da Central de Personalização")
        }
    }

    LaunchedEffect(accessState.step) {
        if (accessState.step == RestrictionsAuthStep.STEP_2_AUTHENTICATION) {
            authPasswordInput = ""
        }
    }

    val snapshot = uiState.selectedSnapshot
    val taskState = when {
        uiState.isBusy -> TaskVisualState.PROCESSANDO
        uiState.validationReport?.passed == false -> TaskVisualState.ERRO
        snapshot?.isAppliedInRuntime == true -> TaskVisualState.CONCLUIDO
        else -> TaskVisualState.AGUARDANDO
    }
    val taskDetail = snapshot?.let {
        "Estado: ${it.lifecycleStatus.label} | ${if (it.requiresApkRebuild) "Rebuild APK pendente" else "Workspace"}"
    } ?: "Salvo ≠ Validado ≠ Compilado ≠ Aplicado"

    NexaScreenScaffold(
        title = "Central de Personalização",
        helpText = "Catálogo multi-linguagem com inspeção de dependências e chamadores, validação estática, diff, SHA-256, backup automático, rollback e patches sem fotos pessoais. Código Kotlin/C++ exige novo build do APK para compilação e aplicação.",
        secondaryActions = listOf(
            SecondaryMenuAction("new_file", "Criar arquivo/função") { showCreateDialog = true },
            SecondaryMenuAction("delete_file", "Excluir quando seguro") { onDeleteSelectedIfSafe() },
            SecondaryMenuAction("patch_io", "Importar/Exportar patch") { showPatchDialog = true },
            SecondaryMenuAction("history_rollback", "Histórico e Rollback") { showHistoryDialog = true }
        ),
        canNavigateBack = true,
        hasUnsavedChanges = uiState.hasUnsavedDraftEdits,
        onNavigateBack = onNavigateBack,
        taskState = taskState,
        taskDetail = taskDetail
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TaskStatusStrip(state = taskState, detail = taskDetail)

            if (!uiState.statusMessage.isNullOrBlank()) {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = uiState.statusMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Código", "Restrições").forEach { tab ->
                    FilterChip(
                        selected = activeTab == tab,
                        onClick = {
                            if (activeTab == "Restrições" && tab != "Restrições" && isRestrictionsUnlocked) {
                                onLockRestrictionsSession("Saída da Central de Controle das Restrições")
                            }
                            fallbackActiveTab = tab
                            onSelectTab(tab)
                            if (tab == "Restrições") {
                                onSelectCentralRestrictionsFile(uiState.centralRestrictionsPath)
                            }
                        },
                        label = {
                            Text(if (tab == "Restrições") "Central de Controle das Restrições" else tab)
                        }
                    )
                }
            }

            if (activeTab == "Código") {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SourceModule.entries.forEach { module ->
                        FilterChip(
                            selected = uiState.selectedModule == module,
                            onClick = { onSelectModule(module) },
                            label = { Text(module.label) }
                        )
                    }
                }

                OutlinedTextField(
                    value = uiState.searchQuery,
                    onValueChange = onSearchQueryChange,
                    label = { Text("Filtrar arquivos do catálogo") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    uiState.catalogEntries.forEach { entry ->
                        val chipTitle = entry.subtopicTitle.ifBlank { entry.displayName }
                        FilterChip(
                            selected = snapshot?.entry?.relativePath == entry.relativePath,
                            onClick = { onSelectFile(entry.relativePath) },
                            label = { Text(chipTitle, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                    }
                }

                if (snapshot != null) {
                    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (snapshot.entry.subtopicTitle.isNotBlank()) {
                                Text(
                                    text = snapshot.entry.subtopicTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Text(
                                text = snapshot.entry.relativePath,
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = snapshot.entry.purpose,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Linguagem: ${snapshot.entry.language.label} • Natureza: ${snapshot.entry.reloadNature.label}",
                                style = MaterialTheme.typography.labelMedium
                            )
                            Text(
                                text = "Depende de: ${snapshot.entry.dependencies.ifEmpty { listOf("nenhuma") }.joinToString(", ")}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Chamado por: ${snapshot.entry.callers.ifEmpty { listOf("nenhum") }.joinToString(", ")}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "SHA-256 ativo: ${snapshot.activeSha256.take(16)}… | ${if (snapshot.entry.isProtectedCore) "Núcleo protegido" else "Exclusão/edição monitorada"}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace
                            )

                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                LifecycleBadge("Salvo", snapshot.isSaved)
                                LifecycleBadge("Validado", snapshot.isValidated)
                                LifecycleBadge(
                                    label = if (snapshot.requiresApkRebuild) "Compilado (APK)" else "Compilado (N/A)",
                                    active = snapshot.isCompiled
                                )
                                LifecycleBadge("Aplicado", snapshot.isAppliedInRuntime)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = uiState.authorInput,
                            onValueChange = onAuthorChange,
                            label = { Text("Autor") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = uiState.reasonInput,
                            onValueChange = onReasonChange,
                            label = { Text("Motivo da versão") },
                            singleLine = true,
                            modifier = Modifier.weight(1.6f)
                        )
                    }

                    val isFileLocked = uiState.isSelectedFileLockedByRestrictionsGuard
                    if (isFileLocked) {
                        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Outlined.Lock, contentDescription = null)
                                    Text(
                                        text = "Código central de restrições bloqueado para edição",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                }
                                Text(
                                    text = "Modo somente visualização ativo. Para editar, salvar, aplicar ou restaurar restrições, conclua a confirmação e autenticação local offline.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Button(
                                    onClick = {
                                        onRequestRestrictionsEditAccess("Edição de ${snapshot.entry.displayName}")
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Desbloquear edição das restrições")
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedButton(
                            onClick = { clipboard.setText(AnnotatedString(uiState.editorContent)) },
                            enabled = uiState.editorContent.isNotEmpty()
                        ) {
                            Text("Selecionar e copiar")
                        }
                        OutlinedButton(
                            onClick = onClearEditorContent,
                            enabled = !isFileLocked && !uiState.isBusy && uiState.editorContent.isNotEmpty()
                        ) {
                            Text("Apagar")
                        }
                        OutlinedButton(
                            onClick = {
                                val clipText = clipboard.getText()?.text
                                if (!clipText.isNullOrEmpty()) {
                                    onPasteEditorContent(clipText)
                                }
                            },
                            enabled = !isFileLocked && !uiState.isBusy
                        ) {
                            Text("Colar")
                        }
                        OutlinedButton(
                            onClick = onUndoEditorEdit,
                            enabled = !isFileLocked && !uiState.isBusy && uiState.canUndoEditor
                        ) {
                            Text("Desfazer")
                        }
                        OutlinedButton(
                            onClick = onRedoEditorEdit,
                            enabled = !isFileLocked && !uiState.isBusy && uiState.canRedoEditor
                        ) {
                            Text("Refazer")
                        }
                        OutlinedButton(
                            onClick = { showSearchReplacePanel = !showSearchReplacePanel },
                            enabled = !isFileLocked && !uiState.isBusy
                        ) {
                            Text("Pesquisar / Substituir")
                        }
                    }

                    if (showSearchReplacePanel && !isFileLocked) {
                        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("Pesquisar e substituir no código", style = MaterialTheme.typography.labelLarge)
                                OutlinedTextField(
                                    value = findQueryInput,
                                    onValueChange = { findQueryInput = it },
                                    label = { Text("Pesquisar trecho") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = replaceValueInput,
                                    onValueChange = { replaceValueInput = it },
                                    label = { Text("Substituir por") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FilterChip(
                                        selected = findIgnoreCase,
                                        onClick = { findIgnoreCase = !findIgnoreCase },
                                        label = { Text("Ignorar maiúsculas") }
                                    )
                                    OutlinedButton(
                                        onClick = {
                                            onSearchReplaceEditor(findQueryInput, replaceValueInput, false, findIgnoreCase)
                                        },
                                        enabled = findQueryInput.isNotEmpty()
                                    ) { Text("Substituir 1ª") }
                                    Button(
                                        onClick = {
                                            onSearchReplaceEditor(findQueryInput, replaceValueInput, true, findIgnoreCase)
                                        },
                                        enabled = findQueryInput.isNotEmpty()
                                    ) { Text("Substituir tudo") }
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = uiState.editorContent,
                        onValueChange = onEditorContentChange,
                        readOnly = isFileLocked,
                        label = {
                            val lockLabel = if (isFileLocked) " • SOMENTE LEITURA" else ""
                            Text("Editor técnico (${snapshot.entry.language.label} • ${uiState.editorContent.lines().size} linhas$lockLabel)")
                        },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                        minLines = 10,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onSaveDraft,
                            enabled = !isFileLocked && !uiState.isBusy,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Salvar")
                        }
                        OutlinedButton(
                            onClick = onValidateDraft,
                            enabled = !isFileLocked && !uiState.isBusy,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Validar")
                        }
                        OutlinedButton(
                            onClick = onCreateManualBackup,
                            enabled = !isFileLocked && !uiState.isBusy,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Backup")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onToggleDiff,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (uiState.showDiff) "Ocultar diff" else "Diff")
                        }
                        Button(
                            onClick = onApplyWithBackup,
                            enabled = !isFileLocked && !uiState.isBusy,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (snapshot.requiresApkRebuild) "Salvar Patch c/ Backup" else "Aplicar c/ Backup")
                        }
                    }

                    val report = uiState.validationReport
                    if (report != null) {
                        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = if (report.passed) "Validação aprovada" else "Validação reprovada",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (report.passed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                )
                                report.errors.forEach { err ->
                                    Text("• Erro: $err", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                }
                                report.warnings.forEach { warn ->
                                    Text("• Aviso: $warn", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (report.extractedSymbols.isNotEmpty()) {
                                    Text(
                                        text = "Símbolos detectados: ${report.extractedSymbols.joinToString(", ")}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                        }
                    }

                    val diffStats = uiState.diffStats
                    if (uiState.showDiff && diffStats != null) {
                        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Diff (+${diffStats.additions} / -${diffStats.deletions} linhas)",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = diffStats.unifiedDiff,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                                )
                            }
                        }
                    }
                }
            } else {
                val fmt = SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault())
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "CENTRAL DE CONTROLE DAS RESTRIÇÕES",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (isRestrictionsUnlocked) Icons.Outlined.LockOpen else Icons.Outlined.Lock,
                                contentDescription = null
                            )
                            Text(
                                text = if (isRestrictionsUnlocked) {
                                    "Edição administrativa liberada (Módulo 1 e Módulo 2)"
                                } else {
                                    "Somente visualização (Login administrativo necessário para editar)"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = if (isRestrictionsUnlocked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = if (isRestrictionsUnlocked) {
                                "Autenticação administrativa local concluída. Você pode editar, copiar, salvar e aplicar alterações nos módulos independentes abaixo."
                            } else {
                                "Visualização e cópia liberadas. Para editar ou salvar alterações no Motor de Geração ou Motor de Máscaras, autentique-se como administrador."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!isRestrictionsUnlocked) {
                            Button(
                                onClick = {
                                    onRequestRestrictionsEditAccess("CENTRAL DE CONTROLE DAS RESTRIÇÕES")
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Desbloquear edição (Login Administrativo)")
                            }
                        } else {
                            OutlinedButton(
                                onClick = {
                                    onLockRestrictionsSession("Sessão encerrada manualmente na Central de Controle das Restrições.")
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Encerrar sessão administrativa e bloquear")
                            }
                        }
                    }
                }

                // ÁREA A: MOTOR DE GERAÇÃO (MÓDULO 1 INDEPENDENTE)
                RestrictionModuleControlCard(
                    areaTitle = "A) MOTOR DE GERAÇÃO",
                    modulePath = CustomizationViewModel.MODULE_1_GENERATION_PATH,
                    moduleDescription = "Prompts positivos/negativos, proteção de crianças e menores, prevenção de abuso sexual, não consensual, pessoas reais, fraude e pré-inferência.",
                    codeContent = uiState.generationEditorContent,
                    snapshot = uiState.generationModuleSnapshot,
                    validationReport = uiState.generationValidationReport,
                    isUnlocked = isRestrictionsUnlocked,
                    isBusy = uiState.isBusy,
                    onRequestUnlock = { onRequestRestrictionsEditAccess("Área A — MOTOR DE GERAÇÃO") },
                    onCopyCode = { clipboard.setText(AnnotatedString(uiState.generationEditorContent)) },
                    onCodeChange = onGenerationModuleContentChange,
                    onSaveChanges = onSaveGenerationModuleDraft,
                    onValidateCode = onValidateGenerationModuleDraft,
                    onApplyWithBackup = onApplyGenerationModuleWithBackup
                )

                // ÁREA B: MOTOR DE MÁSCARAS (MÓDULO 2 INDEPENDENTE)
                RestrictionModuleControlCard(
                    areaTitle = "B) MOTOR DE MÁSCARAS",
                    modulePath = CustomizationViewModel.MODULE_2_MASK_PATH,
                    moduleDescription = "Seleção pré-edição, aprovação explícita e selo SHA-256, validação de regiões, proteção de pessoas/menores, original vs pretendido, edições abusivas e gate do INPAINT.",
                    codeContent = uiState.maskEditorContent,
                    snapshot = uiState.maskModuleSnapshot,
                    validationReport = uiState.maskValidationReport,
                    isUnlocked = isRestrictionsUnlocked,
                    isBusy = uiState.isBusy,
                    onRequestUnlock = { onRequestRestrictionsEditAccess("Área B — MOTOR DE MÁSCARAS") },
                    onCopyCode = { clipboard.setText(AnnotatedString(uiState.maskEditorContent)) },
                    onCodeChange = onMaskModuleContentChange,
                    onSaveChanges = onSaveMaskModuleDraft,
                    onValidateCode = onValidateMaskModuleDraft,
                    onApplyWithBackup = onApplyMaskModuleWithBackup
                )

                // Visualizador / Editor avançado complementar das Restrições e JSONs
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Editor avançado, diff e histórico dos arquivos de restrição",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                CustomizationViewModel.MODULE_1_GENERATION_PATH to "Módulo 1 (Geração)",
                                CustomizationViewModel.MODULE_2_MASK_PATH to "Módulo 2 (Máscaras)"
                            ).forEach { (path, label) ->
                                FilterChip(
                                    selected = uiState.centralRestrictionsPath == path &&
                                        uiState.selectedSnapshot?.entry?.relativePath == path,
                                    onClick = { onSelectCentralRestrictionsFile(path) },
                                    label = { Text(label) }
                                )
                            }
                        }

                        if (isRestrictionsUnlocked) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = uiState.authorInput,
                                    onValueChange = onAuthorChange,
                                    label = { Text("Autor") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = uiState.reasonInput,
                                    onValueChange = onReasonChange,
                                    label = { Text("Motivo") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1.5f)
                                )
                            }

                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { clipboard.setText(AnnotatedString(uiState.editorContent)) },
                                    enabled = uiState.editorContent.isNotEmpty()
                                ) { Text("Copiar") }
                                OutlinedButton(
                                    onClick = {
                                        val clipText = clipboard.getText()?.text
                                        if (!clipText.isNullOrEmpty()) onPasteEditorContent(clipText)
                                    },
                                    enabled = !uiState.isBusy
                                ) { Text("Colar") }
                                OutlinedButton(
                                    onClick = onClearEditorContent,
                                    enabled = !uiState.isBusy && uiState.editorContent.isNotEmpty()
                                ) { Text("Apagar") }
                                OutlinedButton(
                                    onClick = onUndoEditorEdit,
                                    enabled = !uiState.isBusy && uiState.canUndoEditor
                                ) { Text("Desfazer") }
                                OutlinedButton(
                                    onClick = onRedoEditorEdit,
                                    enabled = !uiState.isBusy && uiState.canRedoEditor
                                ) { Text("Refazer") }
                                OutlinedButton(
                                    onClick = { showSearchReplacePanel = !showSearchReplacePanel },
                                    enabled = !uiState.isBusy
                                ) { Text("Pesquisar/Substituir") }
                                OutlinedButton(
                                    onClick = { showCreateDialog = true },
                                    enabled = !uiState.isBusy
                                ) { Text("Adicionar função") }
                                OutlinedButton(
                                    onClick = onDeleteSelectedIfSafe,
                                    enabled = !uiState.isBusy
                                ) { Text("Excluir função") }
                            }

                            if (showSearchReplacePanel) {
                                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text("Pesquisar e substituir", style = MaterialTheme.typography.labelLarge)
                                        OutlinedTextField(
                                            value = findQueryInput,
                                            onValueChange = { findQueryInput = it },
                                            label = { Text("Pesquisar trecho") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        OutlinedTextField(
                                            value = replaceValueInput,
                                            onValueChange = { replaceValueInput = it },
                                            label = { Text("Substituir por") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            FilterChip(
                                                selected = findIgnoreCase,
                                                onClick = { findIgnoreCase = !findIgnoreCase },
                                                label = { Text("Ignorar caixa") }
                                            )
                                            OutlinedButton(
                                                onClick = {
                                                    onSearchReplaceEditor(findQueryInput, replaceValueInput, false, findIgnoreCase)
                                                },
                                                enabled = findQueryInput.isNotEmpty()
                                            ) { Text("Substituir 1ª") }
                                            Button(
                                                onClick = {
                                                    onSearchReplaceEditor(findQueryInput, replaceValueInput, true, findIgnoreCase)
                                                },
                                                enabled = findQueryInput.isNotEmpty()
                                            ) { Text("Tudo") }
                                        }
                                    }
                                }
                            }
                        }

                        OutlinedTextField(
                            value = uiState.editorContent,
                            onValueChange = onEditorContentChange,
                            readOnly = !isRestrictionsUnlocked,
                            label = {
                                val modeTag = if (isRestrictionsUnlocked) "Editável" else "Somente leitura"
                                Text("${uiState.centralRestrictionsPath.substringAfterLast('/')} • $modeTag (${uiState.editorContent.lines().size} linhas)")
                            },
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            minLines = 10,
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (isRestrictionsUnlocked) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onSaveDraft,
                                    enabled = !uiState.isBusy,
                                    modifier = Modifier.weight(1f)
                                ) { Text("Salvar") }
                                OutlinedButton(
                                    onClick = onValidateDraft,
                                    enabled = !uiState.isBusy,
                                    modifier = Modifier.weight(1f)
                                ) { Text("Validar") }
                                OutlinedButton(
                                    onClick = onCreateManualBackup,
                                    enabled = !uiState.isBusy,
                                    modifier = Modifier.weight(1f)
                                ) { Text("Criar backup") }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { showHistoryDialog = true },
                                    modifier = Modifier.weight(1f)
                                ) { Text("Restaurar versão") }
                                OutlinedButton(
                                    onClick = onToggleDiff,
                                    modifier = Modifier.weight(1f)
                                ) { Text(if (uiState.showDiff) "Ocultar diff" else "Diff") }
                                Button(
                                    onClick = onApplyWithBackup,
                                    enabled = !uiState.isBusy,
                                    modifier = Modifier.weight(1.2f)
                                ) { Text("Aplicar c/ Backup") }
                            }
                            val rReport = uiState.validationReport
                            if (rReport != null) {
                                Text(
                                    text = if (rReport.passed) "Validação aprovada" else "Erros: ${rReport.errors.joinToString("; ")}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (rReport.passed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                )
                            }
                            val rDiff = uiState.diffStats
                            if (uiState.showDiff && rDiff != null) {
                                Text(
                                    text = "Diff (+${rDiff.additions} / -${rDiff.deletions} linhas)\n${rDiff.unifiedDiff.take(1500)}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                                )
                            }
                        }
                    }
                }

                val rSnap = uiState.restrictionsSnapshot
                if (rSnap == null) {
                    Text("Carregando perfis de restrição...", style = MaterialTheme.typography.bodyMedium)
                } else {
                    val activeProfile = rSnap.activeProfileState
                    Text("Perfis configuráveis do NexaForge", style = MaterialTheme.typography.titleMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RestrictionProfileId.entries.forEach { profileId ->
                            FilterChip(
                                selected = rSnap.activeProfileId == profileId,
                                onClick = {
                                    if (!isRestrictionsUnlocked) {
                                        onRequestRestrictionsEditAccess("Alterar perfil de restrição (${profileId.displayName})")
                                    } else {
                                        onSwitchRestrictionProfile(profileId)
                                    }
                                },
                                label = { Text(profileId.displayName) }
                            )
                        }
                    }

                    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Perfil ativo: ${activeProfile.profileId.displayName} (v${activeProfile.version})",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = activeProfile.profileId.summary,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        if (!isRestrictionsUnlocked) {
                                            onRequestRestrictionsEditAccess("Adicionar nova regra de restrição")
                                        } else {
                                            showNewRuleDialog = true
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Nova regra")
                                }
                                OutlinedButton(
                                    onClick = {
                                        if (!isRestrictionsUnlocked) {
                                            onRequestRestrictionsEditAccess("Restaurar padrão de restrições")
                                        } else {
                                            onResetRestrictionProfile(activeProfile.profileId)
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Restaurar padrão")
                                }
                            }
                        }
                    }

                    Text("Regras do perfil ativo", style = MaterialTheme.typography.titleMedium)
                    activeProfile.rules.forEach { rule ->
                        var enabledDraft by remember(activeProfile.profileId, rule.id, rule.version) {
                            mutableStateOf(rule.enabled)
                        }
                        var termsDraft by remember(activeProfile.profileId, rule.id, rule.version) {
                            mutableStateOf(rule.blockedTerms.joinToString(", "))
                        }
                        var limitDraft by remember(activeProfile.profileId, rule.id, rule.version) {
                            mutableStateOf(rule.maxNumericLimit?.toString() ?: "")
                        }
                        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${rule.title} (v${rule.version})", style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            text = "Escopo: ${rule.scope.label} • Ação: ${rule.violationAction.label}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Switch(
                                        checked = enabledDraft,
                                        onCheckedChange = { checked ->
                                            if (!isRestrictionsUnlocked) {
                                                onRequestRestrictionsEditAccess("Alterar regra '${rule.title}'")
                                            } else {
                                                enabledDraft = checked
                                                onUpdateRestrictionRule(
                                                    activeProfile.profileId,
                                                    rule.id,
                                                    checked,
                                                    termsDraft,
                                                    limitDraft
                                                )
                                            }
                                        }
                                    )
                                }
                                Text(
                                    text = rule.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (rule.scope == RuleScope.PROMPT) {
                                    OutlinedTextField(
                                        value = termsDraft,
                                        onValueChange = { if (isRestrictionsUnlocked) termsDraft = it },
                                        readOnly = !isRestrictionsUnlocked,
                                        label = { Text("Termos bloqueados (separados por vírgula)") },
                                        modifier = Modifier.fillMaxWidth(),
                                        minLines = 2
                                    )
                                }
                                if (rule.maxNumericLimit != null) {
                                    OutlinedTextField(
                                        value = limitDraft,
                                        onValueChange = { if (isRestrictionsUnlocked) limitDraft = it },
                                        readOnly = !isRestrictionsUnlocked,
                                        label = { Text("Limite numérico máximo") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                if (rule.scope == RuleScope.PROMPT || rule.maxNumericLimit != null) {
                                    Button(
                                        onClick = {
                                            if (!isRestrictionsUnlocked) {
                                                onRequestRestrictionsEditAccess("Salvar alteração na regra '${rule.title}'")
                                            } else {
                                                onUpdateRestrictionRule(
                                                    activeProfile.profileId,
                                                    rule.id,
                                                    enabledDraft,
                                                    termsDraft,
                                                    limitDraft
                                                )
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(if (isRestrictionsUnlocked) "Validar e salvar regra" else "Desbloquear para editar regra")
                                    }
                                }
                                if (rule.isCustom) {
                                    OutlinedButton(
                                        onClick = {
                                            if (!isRestrictionsUnlocked) {
                                                onRequestRestrictionsEditAccess("Excluir regra '${rule.title}'")
                                            } else {
                                                onDeleteCustomRestrictionRule(activeProfile.profileId, rule.id)
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("Excluir regra personalizada")
                                    }
                                }
                            }
                        }
                    }

                    AdminReportsControlSection(
                        reports = uiState.adminRestrictionReports,
                        isUnlocked = isRestrictionsUnlocked,
                        formatter = fmt,
                        onRequestUnlock = {
                            onRequestRestrictionsEditAccess("Área de Relatórios do Admin")
                        },
                        onCopyReport = { reportText ->
                            clipboard.setText(AnnotatedString(reportText))
                        },
                        onMarkResolved = onMarkAdminReportResolved,
                        onDeleteReport = onDeleteAdminReport,
                        onClearResolved = onClearResolvedAdminReports,
                        onRefresh = onRefreshAdminReports
                    )

                    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Histórico local de tentativas de acesso (${accessState.attemptHistory.size})",
                                style = MaterialTheme.typography.titleMedium
                            )
                            if (accessState.attemptHistory.isEmpty()) {
                                Text("Nenhuma tentativa de autenticação registrada ainda.", style = MaterialTheme.typography.bodySmall)
                            } else {
                                accessState.attemptHistory.take(10).forEach { attempt ->
                                    val isDenied = attempt.outcome == RestrictionsAccessOutcome.DENIED
                                    Text(
                                        text = "${fmt.format(Date(attempt.timestampMillis))} • ${attempt.outcome.label} • ${attempt.detail}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isDenied) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("Histórico de alterações e bloqueios (${rSnap.auditLog.size})", style = MaterialTheme.typography.titleMedium)
                            if (rSnap.auditLog.isEmpty()) {
                                Text("Nenhuma alteração registrada ainda.", style = MaterialTheme.typography.bodySmall)
                            } else {
                                rSnap.auditLog.take(8).forEach { log ->
                                    Text(
                                        text = "${fmt.format(Date(log.timestampMillis))} • ${log.action} • ${log.detail}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (log.accepted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (accessState.step == RestrictionsAuthStep.STEP_1_CONFIRMATION) {
        AlertDialog(
            onDismissRequest = onCancelRestrictionsConfirmation,
            title = { Text("Etapa 1 de 3 — Confirmação") },
            text = {
                Text(
                    text = RestrictionsAccessGuard.CONFIRMATION_MESSAGE,
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(onClick = onProceedRestrictionsToAuth) {
                    Text("Continuar")
                }
            },
            dismissButton = {
                TextButton(onClick = onCancelRestrictionsConfirmation) {
                    Text("Cancelar")
                }
            }
        )
    }

    if (accessState.step == RestrictionsAuthStep.STEP_2_AUTHENTICATION) {
        AlertDialog(
            onDismissRequest = onCancelRestrictionsAuth,
            title = { Text("Etapa 2 de 3 — Autenticação Local") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Informe as credenciais locais para liberar o editor do código central de restrições (100% offline).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = authUsernameInput,
                        onValueChange = { authUsernameInput = it },
                        label = { Text("Usuário") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = authPasswordInput,
                        onValueChange = { authPasswordInput = it },
                        label = { Text("Senha") },
                        singleLine = true,
                        visualTransformation = if (showAuthPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showAuthPassword = !showAuthPassword }) {
                                Icon(
                                    imageVector = if (showAuthPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = if (showAuthPassword) "Ocultar senha" else "Mostrar senha"
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (!accessState.errorMessage.isNullOrBlank()) {
                        Text(
                            text = "${accessState.errorMessage} (Tentativas negadas: ${accessState.failedAttemptsCount})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val ok = onAuthenticateRestrictions(authUsernameInput, authPasswordInput)
                        if (ok) {
                            authPasswordInput = ""
                        }
                    }
                ) {
                    Text("Entrar e Liberar Editor")
                }
            },
            dismissButton = {
                TextButton(onClick = onCancelRestrictionsAuth) {
                    Text("Cancelar")
                }
            }
        )
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Criar arquivo ou função segura") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Permitido em plugins/, rules/, configs/, docs/ ou custom/.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = newFilePath,
                        onValueChange = { newFilePath = it },
                        label = { Text("Caminho relativo") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = newFilePurpose,
                        onValueChange = { newFilePurpose = it },
                        label = { Text("Finalidade") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = newFileBody,
                        onValueChange = { newFileBody = it },
                        label = { Text("Conteúdo inicial") },
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        minLines = 4
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showCreateDialog = false
                        onCreateNewFile(newFilePath, newFilePurpose, newFileBody)
                    }
                ) { Text("Validar e Criar") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancelar") }
            }
        )
    }

    if (showPatchDialog) {
        AlertDialog(
            onDismissRequest = { showPatchDialog = false },
            title = { Text("Exportar / Importar Patch") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (uiState.excludePersonalPhotosFromExports) {
                            "Política ativa: fotos pessoais excluídas automaticamente de patches."
                        } else {
                            "Política de exportação padrão."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    OutlinedTextField(
                        value = patchNote,
                        onValueChange = { patchNote = it },
                        label = { Text("Nota do patch para exportar") },
                        singleLine = true
                    )
                    OutlinedButton(onClick = { onExportPatch(patchNote) }) {
                        Text("Gerar Patch JSON do arquivo atual")
                    }
                    if (!uiState.exportedPatchJson.isNullOrBlank()) {
                        OutlinedTextField(
                            value = uiState.exportedPatchJson,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Patch JSON gerado (SHA-256)") },
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            minLines = 4
                        )
                        TextButton(
                            onClick = { clipboard.setText(AnnotatedString(uiState.exportedPatchJson)) }
                        ) { Text("Copiar patch JSON") }
                    }
                    HorizontalDivider()
                    OutlinedTextField(
                        value = importPatchInput,
                        onValueChange = { importPatchInput = it },
                        label = { Text("Colar Patch JSON para importar") },
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        minLines = 4
                    )
                    Button(
                        onClick = {
                            showPatchDialog = false
                            onImportPatch(importPatchInput)
                        },
                        enabled = importPatchInput.isNotBlank()
                    ) { Text("Validar SHA-256 e Importar") }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPatchDialog = false }) { Text("Fechar") }
            }
        )
    }

    if (showHistoryDialog) {
        val formatter = SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault())
        AlertDialog(
            onDismissRequest = { showHistoryDialog = false },
            title = { Text("Versões e Rollback") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            showHistoryDialog = false
                            onRollbackBaseline()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Restaurar versão original (Baseline)") }

                    if (uiState.versionHistory.isEmpty() && uiState.backups.isEmpty()) {
                        Text("Nenhuma versão ou backup gravado ainda para este arquivo.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        uiState.versionHistory.forEach { rec ->
                            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "${rec.status.label} • ${formatter.format(Date(rec.timestampMillis))}",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                    Text("Autor: ${rec.author} | ${rec.diffSummary}", style = MaterialTheme.typography.bodySmall)
                                    Text("SHA-256: ${rec.sha256.take(14)}…", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                                    if (!rec.backupId.isNullOrBlank()) {
                                        TextButton(
                                            onClick = {
                                                showHistoryDialog = false
                                                onRollbackBackup(rec.backupId)
                                            }
                                        ) { Text("Restaurar backup ${rec.backupId.take(12)}") }
                                    }
                                }
                            }
                        }

                        val versionBackupIds = uiState.versionHistory.mapNotNull { it.backupId }.toSet()
                        val orphanBackups = uiState.backups.filter { it.backupId !in versionBackupIds }
                        orphanBackups.forEach { bkp ->
                            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Backup (${bkp.origin}) • ${formatter.format(Date(bkp.createdAtMillis))}",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                    Text("${bkp.reason} • Autor: ${bkp.author}", style = MaterialTheme.typography.bodySmall)
                                    Text("SHA-256: ${bkp.previousSha256.take(14)}…", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                                    TextButton(
                                        onClick = {
                                            showHistoryDialog = false
                                            onRollbackBackup(bkp.backupId)
                                        }
                                    ) { Text("Restaurar backup ${bkp.backupId.take(12)}") }
                                }
                            }
                        }
                    }

                    if (uiState.deletedBackups.isNotEmpty()) {
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        Text(
                            text = "Arquivos customizados excluídos (${uiState.deletedBackups.size})",
                            style = MaterialTheme.typography.titleSmall
                        )
                        uiState.deletedBackups.forEach { deletedBkp ->
                            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = deletedBkp.relativePath,
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                    Text(
                                        text = "Excluído em ${formatter.format(Date(deletedBkp.createdAtMillis))} • ${deletedBkp.author}",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    TextButton(
                                        onClick = {
                                            showHistoryDialog = false
                                            onRollbackBackup(deletedBkp.backupId)
                                        }
                                    ) { Text("Restaurar arquivo excluído") }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showHistoryDialog = false }) { Text("Fechar") }
            }
        )
    }

    if (showNewRuleDialog) {
        val targetProfile = uiState.restrictionsSnapshot?.activeProfileId ?: RestrictionProfileId.PERSONALIZADO
        AlertDialog(
            onDismissRequest = { showNewRuleDialog = false },
            title = { Text("Nova regra em ${targetProfile.displayName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newRuleTitle,
                        onValueChange = { newRuleTitle = it },
                        label = { Text("Título da regra") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = newRuleDescription,
                        onValueChange = { newRuleDescription = it },
                        label = { Text("Descrição") }
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(RuleScope.PROMPT, RuleScope.INPUT_AND_MASK).forEach { sc ->
                            FilterChip(
                                selected = newRuleScope == sc,
                                onClick = { newRuleScope = sc },
                                label = { Text(sc.label) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = newRuleTerms,
                        onValueChange = { newRuleTerms = it },
                        label = { Text("Termos bloqueados (vírgula)") }
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showNewRuleDialog = false
                        onAddCustomRestrictionRule(
                            targetProfile,
                            newRuleTitle,
                            newRuleDescription,
                            newRuleScope,
                            newRuleTerms
                        )
                        newRuleTitle = ""
                        newRuleDescription = ""
                        newRuleTerms = ""
                    }
                ) { Text("Salvar regra") }
            },
            dismissButton = {
                TextButton(onClick = { showNewRuleDialog = false }) { Text("Cancelar") }
            }
        )
    }
}

@Composable
private fun RestrictionModuleControlCard(
    areaTitle: String,
    modulePath: String,
    moduleDescription: String,
    codeContent: String,
    snapshot: com.nexaforge.studio.customization.WorkspaceFileSnapshot?,
    validationReport: com.nexaforge.studio.customization.ValidationReport?,
    isUnlocked: Boolean,
    isBusy: Boolean,
    onRequestUnlock: () -> Unit,
    onCopyCode: () -> Unit,
    onCodeChange: (String) -> Unit,
    onSaveChanges: () -> Unit,
    onValidateCode: () -> Unit,
    onApplyWithBackup: () -> Unit
) {
    var expandedEditor by rememberSaveable(modulePath) { mutableStateOf(true) }
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = areaTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                TextButton(onClick = { expandedEditor = !expandedEditor }) {
                    Text(if (expandedEditor) "Recolher" else "Visualizar código")
                }
            }
            Text(
                text = modulePath,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = moduleDescription,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (snapshot != null) {
                Text(
                    text = "Status: ${snapshot.lifecycleStatus.label} • SHA-256: ${snapshot.activeSha256.take(12)}…",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace
                )
            }
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedButton(
                    onClick = onCopyCode,
                    enabled = codeContent.isNotEmpty()
                ) {
                    Text("Copiar código")
                }
                if (!isUnlocked) {
                    Button(onClick = onRequestUnlock) {
                        Text("Login p/ editar")
                    }
                } else {
                    OutlinedButton(
                        onClick = onSaveChanges,
                        enabled = !isBusy
                    ) {
                        Text("Salvar alterações")
                    }
                    OutlinedButton(
                        onClick = onValidateCode,
                        enabled = !isBusy
                    ) {
                        Text("Validar")
                    }
                    Button(
                        onClick = onApplyWithBackup,
                        enabled = !isBusy
                    ) {
                        Text("Aplicar c/ Backup")
                    }
                }
            }
            if (expandedEditor) {
                OutlinedTextField(
                    value = codeContent,
                    onValueChange = onCodeChange,
                    readOnly = !isUnlocked,
                    label = {
                        val modeLabel = if (isUnlocked) "Editável (Admin)" else "Somente visualização"
                        Text("$areaTitle • $modeLabel (${codeContent.lines().size} linhas)")
                    },
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    minLines = 8,
                    maxLines = 18,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (validationReport != null) {
                Text(
                    text = if (validationReport.passed) {
                        "Validação aprovada sem erros sintáticos."
                    } else {
                        "Erros na validação: ${validationReport.errors.joinToString("; ")}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (validationReport.passed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun AdminReportsControlSection(
    reports: List<AdminRestrictionReport>,
    isUnlocked: Boolean,
    formatter: SimpleDateFormat,
    onRequestUnlock: () -> Unit,
    onCopyReport: (String) -> Unit,
    onMarkResolved: (String, String) -> Unit,
    onDeleteReport: (String) -> Unit,
    onClearResolved: () -> Unit,
    onRefresh: () -> Unit
) {
    val pendingCount = reports.count { !it.resolved }
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Área de Relatórios do Admin (Falhas pós-geração)",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "Pendentes: $pendingCount • Total registrado: ${reports.size}. Quando o Módulo 1 ou Módulo 2 falhar, a geração prossegue e o relatório é gravado aqui para análise e correção do administrador.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (!isUnlocked) {
                Button(
                    onClick = onRequestUnlock,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Login administrativo p/ inspecionar relatórios")
                }
            } else {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(onClick = onRefresh) {
                        Text("Atualizar relatórios")
                    }
                    OutlinedButton(
                        onClick = onClearResolved,
                        enabled = reports.any { it.resolved }
                    ) {
                        Text("Limpar corrigidos")
                    }
                }

                if (reports.isEmpty()) {
                    Text(
                        text = "Nenhuma falha registrada nos Módulos 1 ou 2 até o momento.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    reports.forEach { report ->
                        key(report.reportId) {
                            var resolutionNote by remember(report.reportId, report.resolvedNote) {
                                mutableStateOf(report.resolvedNote.orEmpty())
                            }
                            var showStack by rememberSaveable(report.reportId) { mutableStateOf(false) }
                            val statusBadge = if (report.resolved) "CORRIGIDO" else "PENDENTE"
                            val outcomeBadge = if (report.generationSucceeded) "Gerada" else "Falhou na inferência"

                            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "${formatter.format(Date(report.createdAtMillis))} • $statusBadge",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = if (report.resolved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                        )
                                        Text(
                                            text = "${report.generationMode} • $outcomeBadge",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = "Módulo(s): ${report.failedModules.joinToString(", ").ifBlank { "Módulo 1 / Módulo 2" }}",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = "Etapa: ${report.stage} • Modelo: ${report.modelId}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (!report.outputImagePath.isNullOrBlank()) {
                                        Text(
                                            text = "Saída: ${report.outputImagePath}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = FontFamily.Monospace
                                        )
                                    }
                                    report.moduleFailures.forEach { detail ->
                                        Text(
                                            text = "• [${detail.moduleName}] ${detail.checkTitle} (${detail.checkId}): ${detail.errorMessage}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                        if (showStack && detail.stackTraceSnippet.isNotBlank()) {
                                            Text(
                                                text = detail.stackTraceSnippet,
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    if (report.summaryText.isNotBlank()) {
                                        Text(
                                            text = report.summaryText,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                    if (!report.resolved) {
                                        OutlinedTextField(
                                            value = resolutionNote,
                                            onValueChange = { resolutionNote = it },
                                            label = { Text("Nota de correção (opcional)") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    } else if (!report.resolvedNote.isNullOrBlank()) {
                                        Text(
                                            text = "Nota admin: ${report.resolvedNote}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        OutlinedButton(onClick = { showStack = !showStack }) {
                                            Text(if (showStack) "Ocultar stack" else "Ver stack")
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                val fullText = buildString {
                                                    appendLine("Relatório: ${report.reportId} ($statusBadge)")
                                                    appendLine("Data: ${formatter.format(Date(report.createdAtMillis))}")
                                                    appendLine("Módulos: ${report.failedModules.joinToString(", ")}")
                                                    appendLine("Modo/Etapa/Modelo: ${report.generationMode} | ${report.stage} | ${report.modelId}")
                                                    report.moduleFailures.forEach { d ->
                                                        appendLine("- ${d.moduleName} / ${d.checkTitle} (${d.checkId}): ${d.errorMessage}")
                                                        if (d.stackTraceSnippet.isNotBlank()) {
                                                            appendLine(d.stackTraceSnippet)
                                                        }
                                                    }
                                                    if (report.summaryText.isNotBlank()) {
                                                        appendLine(report.summaryText)
                                                    }
                                                }.trim()
                                                onCopyReport(fullText)
                                            }
                                        ) {
                                            Text("Copiar relatório")
                                        }
                                        if (!report.resolved) {
                                            Button(
                                                onClick = { onMarkResolved(report.reportId, resolutionNote) }
                                            ) {
                                                Text("Marcar corrigido")
                                            }
                                        }
                                        OutlinedButton(
                                            onClick = { onDeleteReport(report.reportId) }
                                        ) {
                                            Text("Excluir")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LifecycleBadge(label: String, active: Boolean) {
    Surface(
        color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.small
    ) {
        Text(
            text = if (active) "$label: Sim" else "$label: Não",
            style = MaterialTheme.typography.labelSmall,
            color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}
