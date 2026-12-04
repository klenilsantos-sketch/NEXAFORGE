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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexaforge.studio.customization.SourceModule
import com.nexaforge.studio.engine.core.RestrictionProfileId
import com.nexaforge.studio.engine.core.RuleScope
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
    onSelectModule: (SourceModule) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSelectFile: (String) -> Unit,
    onEditorContentChange: (String) -> Unit,
    onClearEditorContent: () -> Unit = {},
    onPasteEditorContent: (String) -> Unit = {},
    onUndoEditorEdit: () -> Unit = {},
    onAuthorChange: (String) -> Unit,
    onReasonChange: (String) -> Unit,
    onSaveDraft: () -> Unit,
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
    onNavigateBack: () -> Unit
) {
    var activeTab by rememberSaveable { mutableStateOf("Código") }
    var showCreateDialog by rememberSaveable { mutableStateOf(false) }
    var showPatchDialog by rememberSaveable { mutableStateOf(false) }
    var showHistoryDialog by rememberSaveable { mutableStateOf(false) }
    var showNewRuleDialog by rememberSaveable { mutableStateOf(false) }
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
                        onClick = { activeTab = tab },
                        label = { Text(tab) }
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
                            enabled = !uiState.isBusy && uiState.editorContent.isNotEmpty()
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
                            enabled = !uiState.isBusy
                        ) {
                            Text("Colar")
                        }
                        OutlinedButton(
                            onClick = onUndoEditorEdit,
                            enabled = !uiState.isBusy && uiState.canUndoEditor
                        ) {
                            Text("Desfazer")
                        }
                    }

                    OutlinedTextField(
                        value = uiState.editorContent,
                        onValueChange = onEditorContentChange,
                        label = { Text("Editor técnico (${snapshot.entry.language.label} • ${uiState.editorContent.lines().size} linhas)") },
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
                            enabled = !uiState.isBusy,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Salvar")
                        }
                        OutlinedButton(
                            onClick = onValidateDraft,
                            enabled = !uiState.isBusy,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Validar")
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
                            enabled = !uiState.isBusy,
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
                                onClick = { onSwitchRestrictionProfile(profileId) },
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
                                    onClick = { showNewRuleDialog = true },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Nova regra")
                                }
                                OutlinedButton(
                                    onClick = { onResetRestrictionProfile(activeProfile.profileId) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Restaurar padrão")
                                }
                            }
                        }
                    }

                    Text("Regras editáveis do perfil ativo", style = MaterialTheme.typography.titleMedium)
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
                                            enabledDraft = checked
                                            onUpdateRestrictionRule(
                                                activeProfile.profileId,
                                                rule.id,
                                                checked,
                                                termsDraft,
                                                limitDraft
                                            )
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
                                        onValueChange = { termsDraft = it },
                                        label = { Text("Termos bloqueados (separados por vírgula)") },
                                        modifier = Modifier.fillMaxWidth(),
                                        minLines = 2
                                    )
                                }
                                if (rule.maxNumericLimit != null) {
                                    OutlinedTextField(
                                        value = limitDraft,
                                        onValueChange = { limitDraft = it },
                                        label = { Text("Limite numérico máximo") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                if (rule.scope == RuleScope.PROMPT || rule.maxNumericLimit != null) {
                                    Button(
                                        onClick = {
                                            onUpdateRestrictionRule(
                                                activeProfile.profileId,
                                                rule.id,
                                                enabledDraft,
                                                termsDraft,
                                                limitDraft
                                            )
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("Validar e salvar regra")
                                    }
                                }
                                if (rule.isCustom) {
                                    OutlinedButton(
                                        onClick = {
                                            onDeleteCustomRestrictionRule(activeProfile.profileId, rule.id)
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("Excluir regra personalizada")
                                    }
                                }
                            }
                        }
                    }

                    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Outlined.Lock, contentDescription = null)
                                Text("Salvaguardas legais e de integridade (não removíveis)", style = MaterialTheme.typography.titleMedium)
                            }
                            rSnap.immutableSafeguards.forEach { safeguard ->
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("• ${safeguard.title} (${safeguard.scope.label})", style = MaterialTheme.typography.labelLarge)
                                    Text(
                                        text = "${safeguard.description} ${safeguard.nonRemovableReason}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Filtros internos de modelos de terceiros (somente leitura)", style = MaterialTheme.typography.titleMedium)
                            rSnap.thirdPartyFilters.forEach { info ->
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("${info.componentName} — ${info.licenseName}", style = MaterialTheme.typography.labelLarge)
                                    Text(
                                        text = info.behaviorSummary,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    val fmt = SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault())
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
                        uiState.versionHistory.take(8).forEach { rec ->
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
