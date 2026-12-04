package com.nexaforge.studio.feature.settings

import android.app.ActivityManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nexaforge.studio.core.diagnostics.AppDiagnosticsCenter
import com.nexaforge.studio.core.permissions.AndroidPermissionsHelper
import com.nexaforge.studio.domain.model.ProjectRecord
import com.nexaforge.studio.domain.model.UserPreferences
import com.nexaforge.studio.engine.generation.MnnModelStore
import com.nexaforge.studio.ui.components.EmptyStageTwoBody
import com.nexaforge.studio.ui.components.NexaScreenScaffold
import com.nexaforge.studio.ui.components.SecondaryMenuAction
import com.nexaforge.studio.ui.components.TaskVisualState
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@Composable
fun SettingsScreen(
    preferences: UserPreferences,
    onSaveHistoryChange: (Boolean) -> Unit,
    onExportMediaStoreChange: (Boolean) -> Unit,
    onExcludePhotosCodeExportChange: (Boolean) -> Unit,
    onLowMemoryProfileChange: (Boolean) -> Unit,
    onOpenBackups: () -> Unit,
    onOpenCustomization: () -> Unit,
    onReturnToStore: () -> Unit = {},
    bottomBar: @Composable () -> Unit
) {
    val context = LocalContext.current
    val diagState by AppDiagnosticsCenter.uiState.collectAsStateWithLifecycle()
    var secondaryNotice by rememberSaveable { mutableStateOf<String?>(null) }
    var permissionRefreshTick by rememberSaveable { mutableStateOf(0) }

    val permissionStatus = rememberPermissionStatus(context, permissionRefreshTick)
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionRefreshTick++
        secondaryNotice = if (granted) {
            "Permissão de leitura de mídia concedida."
        } else {
            "Permissão negada; o aplicativo ainda pode usar o Photo Picker quando necessário."
        }
    }

    NexaScreenScaffold(
        title = "Configurações",
        helpText = "Centraliza modelos, armazenamento privado/MediaStore, permissões Android, privacidade em DataStore, backups reais com SHA-256 (Segurança e versões > Backups) e Central de Personalização.",
        secondaryActions = listOf(
            SecondaryMenuAction("diag", "Diagnóstico de RAM e ABI") {
                secondaryNotice = inspectDeviceRamAndAbi(context)
            },
            SecondaryMenuAction("licenses", "Licenças") {
                secondaryNotice = "Local Dream: CC BY-NC 4.0 • MagicWX: PolyForm Noncommercial 1.0.0 • Execução local offline sem API paga."
            },
            SecondaryMenuAction("models", "Inspecionar modelos locais") {
                secondaryNotice = inspectLocalModelsSummary(context)
            }
        ),
        taskState = TaskVisualState.AGUARDANDO,
        taskDetail = "DataStore ativo",
        bottomBar = bottomBar
    ) { innerPadding ->
        EmptyStageTwoBody(
            innerPadding = innerPadding,
            stageNotice = "Preferências persistidas em DataStore e inspeção real de permissões e runtimes Android.",
            secondaryFeedback = secondaryNotice
        ) {
            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Armazenamento e Privacidade", style = MaterialTheme.typography.titleMedium)

                    PreferenceSwitchRow(
                        label = "Salvar histórico de gerações (Room)",
                        checked = preferences.saveHistoryEnabled,
                        onCheckedChange = onSaveHistoryChange
                    )

                    PreferenceSwitchRow(
                        label = "Exportar cópia para MediaStore ao finalizar",
                        checked = preferences.exportToMediaStoreByDefault,
                        onCheckedChange = onExportMediaStoreChange
                    )

                    PreferenceSwitchRow(
                        label = "Excluir fotos pessoais ao exportar código",
                        checked = preferences.excludePersonalPhotosFromCodeExports,
                        onCheckedChange = onExcludePhotosCodeExportChange
                    )

                    PreferenceSwitchRow(
                        label = "Perfil de baixa memória (4 GB RAM)",
                        checked = preferences.lowMemoryProfileEnabled,
                        onCheckedChange = onLowMemoryProfileChange
                    )
                }
            }

            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Permissões Android de Mídia", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "API ${permissionStatus.sdkInt} • Leitura (${permissionStatus.readMediaPermissionName.substringAfterLast('.')}): ${if (permissionStatus.readMediaGranted) "Concedida" else "Não concedida (Photo Picker disponível)"}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!permissionStatus.readMediaGranted) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = {
                                permissionLauncher.launch(permissionStatus.readMediaPermissionName)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Solicitar permissão de mídia")
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = { secondaryNotice = inspectLocalModelsSummary(context) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Inspecionar modelos MNN instalados")
            }

            FilledTonalButton(
                onClick = onOpenBackups,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Segurança e versões > Backups")
            }

            Button(
                onClick = onOpenCustomization,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Central de Personalização e Restrições")
            }

            OutlinedButton(
                onClick = AppDiagnosticsCenter::openHistory,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Diagnóstico e relatórios de erro (${diagState.history.size})")
            }

            OutlinedButton(
                onClick = onReturnToStore,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Voltar para Loja de Veículos")
            }
        }
    }
}

@Composable
private fun rememberPermissionStatus(
    context: Context,
    refreshTick: Int
) = remember(context, refreshTick) {
    AndroidPermissionsHelper.inspectStoragePermissions(context)
}

@Composable
private fun PreferenceSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f).padding(end = 8.dp)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

data class SystemBackupEntry(
    val snapshotId: String,
    val createdAtMillis: Long,
    val fileCount: Int,
    val includesPersonalPhotos: Boolean,
    val manifestSha256: String,
    val summary: String
)

@Composable
fun SettingsBackupsScreen(
    projects: List<ProjectRecord> = emptyList(),
    preferences: UserPreferences = UserPreferences(),
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    var snapshots by remember { mutableStateOf(listSystemBackups(context)) }
    var selectedSnapshotId by rememberSaveable { mutableStateOf(snapshots.firstOrNull()?.snapshotId) }
    var secondaryNotice by rememberSaveable { mutableStateOf<String?>(null) }
    var taskState by remember { mutableStateOf(TaskVisualState.AGUARDANDO) }

    val fmt = remember { SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault()) }

    NexaScreenScaffold(
        title = "Segurança e versões — Backups",
        helpText = "Snapshots reais com manifesto SHA-256 de projetos (metadados/máscaras), preferências, restrições do Motor Central e patches aplicados na Central de Personalização.",
        secondaryActions = listOf(
            SecondaryMenuAction("integrity", "Verificar integridade SHA-256") {
                val report = verifyAllSystemBackups(context)
                if (!report.allValid) {
                    AppDiagnosticsCenter.reportError(
                        title = "Falha de integridade SHA-256 nos backups",
                        whereHappened = "SettingsBackupsScreen -> verifyAllSystemBackups",
                        moment = "Auditoria de integridade dos snapshots locais",
                        whatCaused = report.message,
                        triggeringCall = "SettingsBackupsScreen.verifyAllSystemBackups()"
                    )
                }
                taskState = if (report.allValid) TaskVisualState.CONCLUIDO else TaskVisualState.ERRO
                secondaryNotice = report.message
            }
        ),
        canNavigateBack = true,
        onNavigateBack = onNavigateBack,
        taskState = taskState,
        taskDetail = "${snapshots.size} snapshots locais (SHA-256)"
    ) { innerPadding ->
        EmptyStageTwoBody(
            innerPadding = innerPadding,
            stageNotice = "Snapshots em armazenamento privado com verificação SHA-256 (fotos pessoais excluídas conforme política).",
            taskState = taskState,
            taskDetail = "${snapshots.size} snapshots locais",
            secondaryFeedback = secondaryNotice
        ) {
            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Snapshots disponíveis (${snapshots.size})", style = MaterialTheme.typography.titleMedium)
                    if (snapshots.isEmpty()) {
                        Text(
                            "Nenhum snapshot criado ainda. Toque abaixo para gerar um backup completo das configurações, regras e metadados de projeto.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        snapshots.forEach { snap ->
                            val isSelected = selectedSnapshotId == snap.snapshotId
                            FilterChip(
                                selected = isSelected,
                                onClick = { selectedSnapshotId = snap.snapshotId },
                                label = {
                                    Text("${fmt.format(Date(snap.createdAtMillis))} • ${snap.fileCount} arquivos")
                                }
                            )
                            Text(
                                text = "${snap.snapshotId} • SHA ${snap.manifestSha256.take(14)}… • ${snap.summary}",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Button(
                onClick = {
                    val created = createSystemBackupSnapshot(
                        context = context,
                        projects = projects,
                        preferences = preferences
                    )
                    snapshots = listSystemBackups(context)
                    selectedSnapshotId = created.snapshotId
                    taskState = TaskVisualState.CONCLUIDO
                    secondaryNotice = "Snapshot ${created.snapshotId} gravado (${created.fileCount} arquivos, SHA-256 ${created.manifestSha256.take(12)}…)."
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Criar backup do projeto e configurações")
            }

            OutlinedButton(
                enabled = !selectedSnapshotId.isNullOrBlank(),
                onClick = {
                    val targetId = selectedSnapshotId ?: return@OutlinedButton
                    val result = restoreSystemBackupSnapshot(context, targetId)
                    if (!result.first) {
                        AppDiagnosticsCenter.reportError(
                            title = "Restauração de backup abortada",
                            whereHappened = "SettingsBackupsScreen -> restoreSystemBackupSnapshot",
                            moment = "Verificação SHA-256 e restauração do snapshot '$targetId'",
                            whatCaused = result.second,
                            triggeringCall = "SettingsBackupsScreen.restoreSystemBackupSnapshot(snapshotId=$targetId)"
                        )
                    }
                    taskState = if (result.first) TaskVisualState.CONCLUIDO else TaskVisualState.ERRO
                    secondaryNotice = result.second
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Verificar SHA-256 e restaurar snapshot selecionado")
            }
        }
    }
}

private fun inspectDeviceRamAndAbi(context: Context): String {
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val ramText = if (am != null) {
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        "${info.availMem / (1024L * 1024L)} MB livres de ${info.totalMem / (1024L * 1024L)} MB"
    } else {
        "RAM indisponível"
    }
    val abis = android.os.Build.SUPPORTED_ABIS.joinToString(", ")
    return "API ${android.os.Build.VERSION.SDK_INT} • ABIs: [$abis] • RAM física: $ramText"
}

private fun inspectLocalModelsSummary(context: Context): String {
    val store = MnnModelStore(context)
    val insp = store.inspectRequirements()
    return "Modelos SD 1.5 instalados: ${insp.installedModelIds.ifEmpty { listOf("nenhum") }.joinToString()} • Binário nativo: ${if (insp.nativeExecutablePresent) "OK" else "Ausente (libstable_diffusion_core.so)"} • Tokenizer: ${if (insp.tokenizerAssetPresent) "OK" else "Ausente"}"
}

private fun systemBackupsRoot(context: Context): File =
    File(context.filesDir, "nexaforge_system_backups").apply { mkdirs() }

private fun sha256Bytes(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

private fun createSystemBackupSnapshot(
    context: Context,
    projects: List<ProjectRecord>,
    preferences: UserPreferences
): SystemBackupEntry {
    val snapshotId = "sys_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(5)}"
    val dir = File(systemBackupsRoot(context), snapshotId).apply { mkdirs() }
    val filesJson = JSONArray()
    var fileCount = 0

    fun writeEntry(relName: String, bytes: ByteArray) {
        val dst = File(dir, relName)
        dst.parentFile?.mkdirs()
        dst.writeBytes(bytes)
        filesJson.put(
            JSONObject().apply {
                put("path", relName)
                put("sha256", sha256Bytes(bytes))
                put("sizeBytes", bytes.size)
            }
        )
        fileCount++
    }

    val prefsObj = JSONObject().apply {
        put("saveHistoryEnabled", preferences.saveHistoryEnabled)
        put("exportToMediaStoreByDefault", preferences.exportToMediaStoreByDefault)
        put("excludePersonalPhotosFromCodeExports", preferences.excludePersonalPhotosFromCodeExports)
        put("lowMemoryProfileEnabled", preferences.lowMemoryProfileEnabled)
        put("savedPositivePrompt", preferences.savedPositivePrompt)
        put("savedNegativePrompt", preferences.savedNegativePrompt)
    }
    writeEntry("preferences.json", prefsObj.toString(2).toByteArray(Charsets.UTF_8))

    val projectsArr = JSONArray()
    projects.forEach { p ->
        projectsArr.put(
            JSONObject().apply {
                put("id", p.id)
                put("name", p.name)
                put("approvedSelectionVersion", p.approvedSelectionVersion)
                put("isSelectionApproved", p.isSelectionApproved)
                put("maskBundleJson", p.maskBundleJson ?: "")
                put("manualEditsJson", p.manualEditsJson ?: "")
            }
        )
    }
    writeEntry("projects_metadata.json", projectsArr.toString(2).toByteArray(Charsets.UTF_8))

    val restrictionsDir = File(context.filesDir, "nexaforge_restrictions")
    listOf("restrictions_state.json", "restrictions_audit_log.json").forEach { fname ->
        val src = File(restrictionsDir, fname)
        if (src.isFile) {
            writeEntry("restrictions/$fname", src.readBytes())
        }
    }

    val customActiveDir = File(context.filesDir, "nexaforge_customization/active")
    if (customActiveDir.isDirectory) {
        customActiveDir.walkTopDown().filter { it.isFile }.forEach { f ->
            val rel = f.relativeTo(customActiveDir).path.replace('\\', '/')
            writeEntry("customization_active/$rel", f.readBytes())
        }
    }

    val createdAt = System.currentTimeMillis()
    val manifestBody = JSONObject().apply {
        put("snapshotId", snapshotId)
        put("createdAtMillis", createdAt)
        put("includesPersonalPhotos", false)
        put("summary", "${projects.size} projetos, preferências e regras")
        put("files", filesJson)
    }.toString(2)
    val manifestSha = sha256Bytes(manifestBody.toByteArray(Charsets.UTF_8))
    File(dir, "manifest.json").writeText(manifestBody, Charsets.UTF_8)
    File(dir, "manifest.sha256").writeText(manifestSha, Charsets.UTF_8)

    return SystemBackupEntry(
        snapshotId = snapshotId,
        createdAtMillis = createdAt,
        fileCount = fileCount,
        includesPersonalPhotos = false,
        manifestSha256 = manifestSha,
        summary = "${projects.size} projetos, preferências e regras"
    )
}

private fun listSystemBackups(context: Context): List<SystemBackupEntry> {
    val root = systemBackupsRoot(context)
    val dirs = root.listFiles()?.filter { it.isDirectory } ?: return emptyList()
    return dirs.mapNotNull { dir ->
        val manifestFile = File(dir, "manifest.json")
        if (!manifestFile.isFile) return@mapNotNull null
        runCatching {
            val raw = manifestFile.readText(Charsets.UTF_8)
            val obj = JSONObject(raw)
            val filesArr = obj.optJSONArray("files") ?: JSONArray()
            SystemBackupEntry(
                snapshotId = obj.getString("snapshotId"),
                createdAtMillis = obj.getLong("createdAtMillis"),
                fileCount = filesArr.length(),
                includesPersonalPhotos = obj.optBoolean("includesPersonalPhotos", false),
                manifestSha256 = sha256Bytes(raw.toByteArray(Charsets.UTF_8)),
                summary = obj.optString("summary", "Snapshot local")
            )
        }.getOrNull()
    }.sortedByDescending { it.createdAtMillis }
}

private data class VerificationSummary(val allValid: Boolean, val message: String)

private fun verifyAllSystemBackups(context: Context): VerificationSummary {
    val root = systemBackupsRoot(context)
    val dirs = root.listFiles()?.filter { it.isDirectory }.orEmpty()
    if (dirs.isEmpty()) {
        return VerificationSummary(true, "Nenhum snapshot existente para verificar.")
    }
    var verifiedCount = 0
    val errors = mutableListOf<String>()
    dirs.forEach { dir ->
        val manifestFile = File(dir, "manifest.json")
        if (!manifestFile.isFile) {
            errors += "${dir.name}: manifest.json ausente"
            return@forEach
        }
        val raw = manifestFile.readText(Charsets.UTF_8)
        val expectedManifestShaFile = File(dir, "manifest.sha256")
        if (expectedManifestShaFile.isFile) {
            val expected = expectedManifestShaFile.readText(Charsets.UTF_8).trim()
            val actual = sha256Bytes(raw.toByteArray(Charsets.UTF_8))
            if (expected != actual) {
                errors += "${dir.name}: hash do manifesto divergente"
                return@forEach
            }
        }
        val obj = runCatching { JSONObject(raw) }.getOrNull()
        if (obj == null) {
            errors += "${dir.name}: manifesto JSON corrompido"
            return@forEach
        }
        val filesArr = obj.optJSONArray("files") ?: JSONArray()
        var snapshotOk = true
        for (i in 0 until filesArr.length()) {
            val item = filesArr.getJSONObject(i)
            val rel = item.getString("path")
            val expectedSha = item.getString("sha256")
            val file = File(dir, rel)
            if (!file.isFile || sha256Bytes(file.readBytes()) != expectedSha) {
                errors += "${dir.name}/$rel: integridade SHA-256 falhou"
                snapshotOk = false
            }
        }
        if (snapshotOk) verifiedCount++
    }
    return if (errors.isEmpty()) {
        VerificationSummary(true, "Integridade SHA-256 confirmada em $verifiedCount snapshot(s).")
    } else {
        VerificationSummary(false, "Falha de integridade: ${errors.joinToString("; ")}")
    }
}

private fun restoreSystemBackupSnapshot(context: Context, snapshotId: String): Pair<Boolean, String> {
    val dir = File(systemBackupsRoot(context), snapshotId)
    val manifestFile = File(dir, "manifest.json")
    if (!dir.isDirectory || !manifestFile.isFile) {
        return false to "Snapshot $snapshotId não encontrado."
    }
    val raw = manifestFile.readText(Charsets.UTF_8)
    val obj = runCatching { JSONObject(raw) }.getOrNull()
        ?: return false to "Manifesto de snapshot inválido."
    val filesArr = obj.optJSONArray("files") ?: JSONArray()
    for (i in 0 until filesArr.length()) {
        val item = filesArr.getJSONObject(i)
        val rel = item.getString("path")
        val expectedSha = item.getString("sha256")
        val srcFile = File(dir, rel)
        if (!srcFile.isFile || sha256Bytes(srcFile.readBytes()) != expectedSha) {
            return false to "Restauração abortada: SHA-256 inválido em $rel."
        }
    }

    var restoredFiles = 0
    val restrictionsDir = File(context.filesDir, "nexaforge_restrictions").apply { mkdirs() }
    val customActiveDir = File(context.filesDir, "nexaforge_customization/active").apply { mkdirs() }
    for (i in 0 until filesArr.length()) {
        val rel = filesArr.getJSONObject(i).getString("path")
        val srcFile = File(dir, rel)
        when {
            rel.startsWith("restrictions/") -> {
                val target = File(restrictionsDir, rel.removePrefix("restrictions/"))
                target.parentFile?.mkdirs()
                srcFile.copyTo(target, overwrite = true)
                restoredFiles++
            }
            rel.startsWith("customization_active/") -> {
                val target = File(customActiveDir, rel.removePrefix("customization_active/"))
                target.parentFile?.mkdirs()
                srcFile.copyTo(target, overwrite = true)
                restoredFiles++
            }
        }
    }
    return true to "Snapshot $snapshotId verificado com SHA-256 ($restoredFiles arquivo(s) de restrições e patches restaurados)."
}
