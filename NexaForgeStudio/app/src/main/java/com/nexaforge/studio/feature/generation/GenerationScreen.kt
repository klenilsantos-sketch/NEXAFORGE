package com.nexaforge.studio.feature.generation

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nexaforge.studio.engine.generation.DownloadableModelSpec
import com.nexaforge.studio.engine.orchestration.Ia2Decision
import com.nexaforge.studio.domain.model.BackendRuntimeState
import com.nexaforge.studio.domain.model.GenerationMode
import com.nexaforge.studio.domain.model.QualityProfilePreset
import com.nexaforge.studio.domain.model.SelectableAiProfile
import com.nexaforge.studio.ui.components.EmptyStageTwoBody
import com.nexaforge.studio.ui.components.NexaScreenScaffold
import com.nexaforge.studio.ui.components.SecondaryMenuAction
import com.nexaforge.studio.ui.components.TaskVisualState
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GenerationScreen(
    uiState: GenerationUiState,
    onPromptPositiveChange: (String) -> Unit,
    onPromptNegativeChange: (String) -> Unit,
    onSelectMode: (GenerationMode) -> Unit,
    onSelectModel: (String) -> Unit,
    onSelectAiProfile: (SelectableAiProfile) -> Unit = {},
    onDownloadModel: (DownloadableModelSpec) -> Unit,
    onSelectQualityProfile: (QualityProfilePreset) -> Unit,
    onSelectResolution: (Int) -> Unit,
    onUpdateSteps: (Int) -> Unit,
    onUpdateCfg: (Float) -> Unit,
    onUpdateSeedInput: (String) -> Unit,
    onRandomizeSeed: () -> Unit,
    onUpdateDenoiseStrength: (Float) -> Unit,
    onSelectScheduler: (String) -> Unit,
    onToggleTargetRegion: (String) -> Unit,
    onSelectCompareMode: (GenerationCompareMode) -> Unit,
    onLoadBackend: () -> Unit,
    onUnloadBackend: () -> Unit,
    onGenerate: () -> Unit,
    onRunSecondAiPass: () -> Unit,
    onForceSecondAiPass: () -> Unit = {},
    onCancelGeneration: () -> Unit,
    onRefreshCapabilities: () -> Unit,
    onNavigateBack: () -> Unit,
    onOpenPromptStudio: () -> Unit
) {
    var showAdvancedParams by rememberSaveable { mutableStateOf(false) }
    var showLogsPanel by rememberSaveable { mutableStateOf(false) }
    var showDownloaderPanel by rememberSaveable { mutableStateOf(false) }

    val caps = uiState.capabilities
    val limits = uiState.parameterLimits
    val isBusy = uiState.taskState == TaskVisualState.PROCESSANDO ||
        uiState.taskState == TaskVisualState.CARREGANDO_MODELO

    val currentBenchmark = uiState.measuredBenchmarks[uiState.currentBenchmarkKey()]
    val activeProfile = uiState.availableProfiles.firstOrNull { it.id == uiState.selectedProfileId }

    val modeRequirementsMet = when (uiState.selectedMode) {
        GenerationMode.TXT2IMG -> caps?.canGenerateNow == true
        GenerationMode.IMG2IMG -> caps?.canRunImg2ImgOrInpaintNow == true &&
            !uiState.activeProject?.originalImagePath.isNullOrBlank()
        GenerationMode.INPAINT -> caps?.canRunImg2ImgOrInpaintNow == true &&
            uiState.activeSelection?.approved == true &&
            uiState.selectedRegionIds.isNotEmpty()
    }

    NexaScreenScaffold(
        title = "Geração (MNN SD 1.5)",
        helpText = "Etapa 10 ativa: perfis mensuráveis no aparelho e limites estritos do backend. Nenhuma velocidade ou qualidade é prometida sem medição real; RAM Plus não conta como RAM física.",
        secondaryActions = listOf(
            SecondaryMenuAction("params", "Sampler, seed, steps, CFG, resolução") {
                showAdvancedParams = !showAdvancedParams
            },
            SecondaryMenuAction("logs", "Logs do backend MNN") {
                showLogsPanel = !showLogsPanel
            },
            SecondaryMenuAction("refresh", "Reverificar modelos e limites") {
                onRefreshCapabilities()
            },
            SecondaryMenuAction("unload", "Descarregar modelo (liberar RAM)") {
                onUnloadBackend()
            }
        ),
        canNavigateBack = true,
        onNavigateBack = onNavigateBack,
        taskState = uiState.taskState,
        taskDetail = uiState.statusDetail
    ) { innerPadding ->
        EmptyStageTwoBody(
            innerPadding = innerPadding,
            stageNotice = "Etapa 10 ativa — Parâmetros validados por GenerateImageUseCase e perfis baseados em medição real.",
            taskState = uiState.taskState,
            taskDetail = uiState.statusDetail,
            secondaryFeedback = uiState.feedbackMessage
        ) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GenerationMode.entries.forEach { mode ->
                    FilterChip(
                        selected = uiState.selectedMode == mode,
                        onClick = { onSelectMode(mode) },
                        label = { Text(mode.name) }
                    )
                }
            }

            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = "Estado do serviço MNN: ${uiState.backendState.name} (${uiState.backendState.displayName})",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = uiState.backendMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (uiState.physicalTotalRamMb != null && uiState.physicalAvailRamMb != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "RAM física: ${uiState.physicalAvailRamMb} MB livres de ${uiState.physicalTotalRamMb} MB (RAM Plus excluída)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Perfil de restrições ativo: ${uiState.activeRestrictionProfileName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (caps != null && caps.missingRequirements.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        caps.missingRequirements.forEach { missing ->
                            Text(
                                text = "• Ausente: $missing",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    if (uiState.selectedMode != GenerationMode.TXT2IMG &&
                        caps != null &&
                        caps.missingImg2ImgRequirements.isNotEmpty()
                    ) {
                        Spacer(modifier = Modifier.height(4.dp))
                        caps.missingImg2ImgRequirements.forEach { missing ->
                            Text(
                                text = "• img2img/inpaint: $missing",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            enabled = !isBusy && caps?.nativeExecutablePresent == true,
                            onClick = onLoadBackend,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.PlayArrow, contentDescription = null)
                            Spacer(modifier = Modifier.padding(2.dp))
                            Text("Iniciar backend")
                        }
                        OutlinedButton(
                            enabled = uiState.backendState != BackendRuntimeState.STOPPED,
                            onClick = onUnloadBackend,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.PowerSettingsNew, contentDescription = null)
                            Spacer(modifier = Modifier.padding(2.dp))
                            Text("Descarregar")
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedButton(
                        enabled = !isBusy,
                        onClick = { showDownloaderPanel = !showDownloaderPanel },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            if (showDownloaderPanel) {
                                "Ocultar modelos MNN gratuitos (xororz/sd-mnn)"
                            } else {
                                "Modelos instalados / Baixar pesos MNN grátis (${caps?.installedModelIds?.size ?: 0})"
                            }
                        )
                    }
                    if (showDownloaderPanel || caps?.canGenerateNow != true) {
                        Spacer(modifier = Modifier.height(8.dp))
                        val installedIds = caps?.installedModelIds.orEmpty()
                        if (installedIds.isNotEmpty()) {
                            Text("Selecionar modelo instalado:", style = MaterialTheme.typography.labelMedium)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                installedIds.forEach { mId ->
                                    FilterChip(
                                        selected = uiState.selectedModelId == mId,
                                        onClick = { onSelectModel(mId) },
                                        label = { Text(mId) }
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                        }
                        Text(
                            text = "Catálogo gratuito Hugging Face (xororz/sd-mnn • sem API):",
                            style = MaterialTheme.typography.labelMedium
                        )
                        uiState.downloadCatalog.forEach { spec ->
                            val alreadyInstalled = spec.id in installedIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(spec.displayName, style = MaterialTheme.typography.bodySmall)
                                    Text(
                                        text = "${spec.approximateSizeMb} MB • ${spec.license}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                FilledTonalButton(
                                    enabled = !isBusy && !alreadyInstalled,
                                    onClick = { onDownloadModel(spec) }
                                ) {
                                    Text(if (alreadyInstalled) "Instalado" else "Baixar")
                                }
                            }
                        }
                    }
                }
            }

            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = "Perfis CPU (medição real necessária)",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        uiState.availableProfiles.forEach { preset ->
                            FilterChip(
                                selected = uiState.selectedProfileId == preset.id,
                                onClick = { onSelectQualityProfile(preset) },
                                label = { Text(preset.id.displayName) }
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (currentBenchmark != null) {
                            "Benchmark medido (${currentBenchmark.profileKey}): ${currentBenchmark.durationMillis} ms • RAM livre após: ${currentBenchmark.availableRamMbAfter ?: "-"} MB"
                        } else {
                            "Sem benchmark medido para ${uiState.currentBenchmarkKey()} neste aparelho (sem estimativa artificial)."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (currentBenchmark != null) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    if (activeProfile != null) {
                        Text(
                            text = activeProfile.honestyNotice,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (uiState.selectedMode != GenerationMode.TXT2IMG) {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = if (uiState.selectedMode == GenerationMode.IMG2IMG) {
                                "Entrada img2img"
                            } else {
                                "Máscaras aprovadas para inpaint"
                            },
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Intensidade (denoise): ${String.format(Locale.US, "%.2f", uiState.denoiseStrength)}",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Slider(
                            value = uiState.denoiseStrength,
                            onValueChange = onUpdateDenoiseStrength,
                            valueRange = (limits?.minDenoise ?: 0.10f)..(limits?.maxDenoise ?: 0.95f)
                        )

                        if (uiState.selectedMode == GenerationMode.INPAINT) {
                            val sel = uiState.activeSelection
                            if (sel == null) {
                                Text(
                                    text = "Nenhuma seleção carregada. Execute a segmentação (IA 1 / IA 2) primeiro.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            } else {
                                Text(
                                    text = if (sel.approved) {
                                        "Seleção v${sel.version} aprovada. Escolha as regiões a editar (regiões bloqueadas ficam preservadas):"
                                    } else {
                                        "Seleção v${sel.version} pendente de aprovação — aprove antes de gerar."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (sel.approved) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.error
                                    }
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    sel.masks.forEach { region ->
                                        val isTarget = region.regionId in uiState.selectedRegionIds && !region.locked
                                        FilterChip(
                                            selected = isTarget,
                                            onClick = { onToggleTargetRegion(region.regionId) },
                                            leadingIcon = if (region.locked) {
                                                { Icon(Icons.Outlined.Lock, contentDescription = null) }
                                            } else {
                                                null
                                            },
                                            label = {
                                                Text(
                                                    if (region.locked) {
                                                        "${region.label} (Preservada)"
                                                    } else {
                                                        region.label
                                                    }
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = uiState.promptPositive,
                onValueChange = onPromptPositiveChange,
                label = { Text("Prompt positivo") },
                placeholder = { Text("Descreva a cena ou alteração desejada...") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = uiState.promptNegative,
                onValueChange = onPromptNegativeChange,
                label = { Text("Prompt negativo (opcional)") },
                placeholder = { Text("blurry, low quality, artifacts...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            FilledTonalButton(
                onClick = onOpenPromptStudio,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Editar pesos por trecho no Prompt Studio")
            }

            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = "Escolha qual das 6 IAs vai gerar ou editar a imagem",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "2 Realistas • 2 Imagem 3D CGI • 2 Base CPU (sem censura interna nos modelos; restrições apenas nos Módulos 1 e 2)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    uiState.availableAiProfiles.forEach { profile ->
                        val selected = uiState.selectedAiProfileId == profile.id
                        OutlinedCard(
                            onClick = { onSelectAiProfile(profile) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = profile.name,
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    FilterChip(
                                        selected = selected,
                                        onClick = { onSelectAiProfile(profile) },
                                        label = { Text(profile.definition) }
                                    )
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = profile.shortDescription,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            if (showAdvancedParams) {
                val minEdge = limits?.minWidth ?: 128
                val maxEdge = limits?.maxWidth ?: 512
                val minSteps = limits?.minSteps ?: 4
                val maxSteps = limits?.maxSteps ?: 25
                val minCfg = limits?.minCfg ?: 1.0f
                val maxCfg = limits?.maxCfg ?: 15.0f
                val supportedSchedulers = limits?.supportedSchedulers ?: emptyList()

                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "Parâmetros avançados (limites do backend ativo)",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Faixa aceita: ${minEdge}–${maxEdge} px (múltiplo 8) • Steps $minSteps–$maxSteps • CFG ${String.format(Locale.US, "%.1f", minCfg)}–${String.format(Locale.US, "%.1f", maxCfg)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text("Resolução ativa: ${uiState.width}×${uiState.height}", style = MaterialTheme.typography.bodyMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(256, 384, 512).filter { it in minEdge..maxEdge }.forEach { edge ->
                                FilterChip(
                                    selected = uiState.width == edge,
                                    onClick = { onSelectResolution(edge) },
                                    label = { Text("${edge}×${edge}") }
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text("Steps: ${uiState.steps}", style = MaterialTheme.typography.bodyMedium)
                        Slider(
                            value = uiState.steps.toFloat(),
                            onValueChange = { onUpdateSteps(it.roundToInt()) },
                            valueRange = minSteps.toFloat()..maxSteps.toFloat()
                        )
                        Text(
                            text = "CFG (Orientação): ${String.format(Locale.US, "%.1f", uiState.cfg)}",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Slider(
                            value = uiState.cfg,
                            onValueChange = onUpdateCfg,
                            valueRange = minCfg..maxCfg
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = uiState.seedInputText,
                                onValueChange = onUpdateSeedInput,
                                label = { Text("Seed") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.width(140.dp)
                            )
                            OutlinedButton(onClick = onRandomizeSeed) {
                                Text("Aleatória")
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text("Scheduler aceito pelo backend:", style = MaterialTheme.typography.bodySmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            supportedSchedulers.forEach { sched ->
                                FilterChip(
                                    selected = uiState.scheduler == sched,
                                    onClick = { onSelectScheduler(sched) },
                                    label = { Text(sched) }
                                )
                            }
                        }
                    }
                }
            }

            if (isBusy) {
                OutlinedButton(
                    onClick = onCancelGeneration,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = null)
                    Spacer(modifier = Modifier.padding(4.dp))
                    Text("Cancelar geração")
                }
            } else {
                Button(
                    onClick = onGenerate,
                    enabled = uiState.promptPositive.isNotBlank() && modeRequirementsMet,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        when {
                            caps?.canGenerateNow != true -> "Aguardando pesos SD 1.5 MNN válidos"
                            uiState.selectedMode != GenerationMode.TXT2IMG && caps.supportsImg2Img.not() ->
                                "Modo ${uiState.selectedMode.wireValue} requer vae_encoder.mnn"
                            uiState.selectedMode == GenerationMode.INPAINT && uiState.activeSelection?.approved != true ->
                                "Aprove a seleção antes do inpaint"
                            else -> "Gerar ${uiState.selectedMode.wireValue} (${uiState.width}×${uiState.height}, ${uiState.steps} steps)"
                        }
                    )
                }
            }

            LinearProgressIndicator(
                progress = { uiState.progressFraction.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth()
            )

            if (showLogsPanel) {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Logs do backend", style = MaterialTheme.typography.titleMedium)
                        if (uiState.backendLogs.isEmpty()) {
                            Text("Sem logs registrados.", style = MaterialTheme.typography.bodySmall)
                        } else {
                            uiState.backendLogs.takeLast(10).forEach { logLine ->
                                Text(logLine, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GenerationCompareMode.entries.forEach { cmpMode ->
                    FilterChip(
                        selected = uiState.compareMode == cmpMode,
                        onClick = { onSelectCompareMode(cmpMode) },
                        label = { Text(cmpMode.label) }
                    )
                }
            }

            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                when (uiState.compareMode) {
                    GenerationCompareMode.SIDE_BY_SIDE -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 190.dp, max = 280.dp)
                                .padding(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ComparisonPreviewPane(
                                title = "Original",
                                bitmap = uiState.baseImageBitmap,
                                emptyMessage = "Sem imagem base",
                                modifier = Modifier.weight(1f)
                            )
                            ComparisonPreviewPane(
                                title = "Resultado",
                                bitmap = uiState.resultBitmap,
                                emptyMessage = "Aguardando saída",
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    GenerationCompareMode.ORIGINAL -> {
                        SingleComparisonBox(
                            bitmap = uiState.baseImageBitmap,
                            contentDescription = "Imagem original",
                            emptyText = "Importe uma foto para visualizar o original."
                        )
                    }
                    GenerationCompareMode.MASK -> {
                        SingleComparisonBox(
                            bitmap = uiState.combinedMaskBitmap,
                            contentDescription = "Máscara combinada de inpaint",
                            emptyText = "Gere ou selecione regiões em modo INPAINT para ver a máscara enviada (branco = editar, preto = preservar)."
                        )
                    }
                    GenerationCompareMode.FIRST_VS_SECOND -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 190.dp, max = 280.dp)
                                .padding(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ComparisonPreviewPane(
                                title = "1ª IA",
                                bitmap = uiState.firstPassBitmap,
                                emptyMessage = "Sem 1ª passagem",
                                modifier = Modifier.weight(1f)
                            )
                            ComparisonPreviewPane(
                                title = "2ª IA (Mesmos prompts)",
                                bitmap = uiState.secondPassBitmap,
                                emptyMessage = "Toque em 'Passar para 2ª IA' abaixo",
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    GenerationCompareMode.RESULT -> {
                        SingleComparisonBox(
                            bitmap = uiState.resultBitmap,
                            contentDescription = "Resultado gerado pelo backend MNN",
                            emptyText = if (caps?.canGenerateNow == true) {
                                "Pronto para gerar a prévia ${uiState.selectedMode.wireValue}"
                            } else {
                                "Instale os pesos SD 1.5 MNN em files/models/sd15/<id>/ para gerar localmente."
                            }
                        )
                    }
                }
            }

            if (uiState.firstPassOutputPath != null && !isBusy && caps?.supportsImg2Img == true) {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = when (uiState.secondPassDecision) {
                                Ia2Decision.APPROVED_AS_IS ->
                                    "2ª IA: Resultado da 1ª IA aprovado sem alterações (${uiState.secondPassModelId ?: "-"})"
                                Ia2Decision.REFINED_WITH_LOCAL_MODEL ->
                                    "2ª IA: Refinamento local concluído (${uiState.secondPassModelId ?: "-"} • ${uiState.secondPassDurationMillis ?: 0} ms)"
                                null ->
                                    "Avaliar resultado na 2ª IA (original + 1ª saída + prompts + máscaras)?"
                            },
                            style = MaterialTheme.typography.titleSmall
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Mede contraste, nitidez Laplaciana e áreas preservadas. Se estiver adequado, aprova sem alterações desnecessárias; se precisar melhorar, descarrega a 1ª IA da RAM e executa uma 2ª passagem neural real.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        uiState.secondPassObservations.forEach { obs ->
                            Spacer(modifier = Modifier.height(2.dp))
                            Text("• $obs", style = MaterialTheme.typography.bodySmall)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = onRunSecondAiPass,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                if (uiState.secondPassDecision == null) {
                                    "Avaliar e Refinar na 2ª IA (se necessário)"
                                } else {
                                    "Reavaliar na 2ª IA"
                                }
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedButton(
                            onClick = onForceSecondAiPass,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Forçar 2ª passagem neural local (${uiState.selectedModelId})")
                        }
                    }
                }
            }

            val cmp = uiState.preservedComparison
            if (cmp != null) {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "Comparação medida: áreas preservadas vs. editadas",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Preservação na área protegida: ${cmp.preservationScorePercent}% (Δ médio ${cmp.meanPreservedDelta})",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = "Pixels preservados: ${cmp.preservedPixelCount} • Pixels editados: ${cmp.editedPixelCount} (Δ médio ${cmp.meanEditedDelta})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SingleComparisonBox(
    bitmap: Bitmap?,
    contentDescription: String,
    emptyText: String
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 220.dp, max = 340.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            val img = remember(bitmap) { bitmap.asImageBitmap() }
            Image(
                bitmap = img,
                contentDescription = contentDescription,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = emptyText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp)
            )
        }
    }
}

@Composable
private fun ComparisonPreviewPane(
    title: String,
    bitmap: Bitmap?,
    emptyMessage: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(text = title, style = MaterialTheme.typography.labelMedium)
        Spacer(modifier = Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
            contentAlignment = Alignment.Center
        ) {
            if (bitmap != null) {
                val img = remember(bitmap) { bitmap.asImageBitmap() }
                Image(
                    bitmap = img,
                    contentDescription = title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(
                    text = emptyMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(8.dp)
                )
            }
        }
    }
}
