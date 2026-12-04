package com.nexaforge.studio.feature.selection

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.nexaforge.studio.domain.model.MaskEditOperation
import com.nexaforge.studio.engine.segmentation.BrushStrokePoint
import com.nexaforge.studio.ui.components.EmptyStageTwoBody
import com.nexaforge.studio.ui.components.NexaScreenScaffold
import com.nexaforge.studio.ui.components.SecondaryMenuAction
import com.nexaforge.studio.ui.components.TaskVisualState
import kotlin.math.min
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SelectionScreen(
    uiState: SelectionUiState,
    onRunSegmentation: () -> Unit,
    onCancelSegmentation: () -> Unit,
    onSelectRegion: (String) -> Unit,
    onToggleLandmarks: () -> Unit,
    onSelectTool: (ManualSelectionTool) -> Unit,
    onBrushRadiusChange: (Float) -> Unit,
    onApplyBrushBatch: (List<BrushStrokePoint>) -> Unit,
    onApplyMorphology: (MaskEditOperation) -> Unit,
    onToggleLockRegion: () -> Unit,
    onUndoManualEdit: () -> Unit,
    onApproveAndGenerate: () -> Unit,
    onNavigateBack: () -> Unit,
    onOpenRefinement: () -> Unit
) {
    var showConfidencePanel by rememberSaveable { mutableStateOf(false) }
    var showApprovalDialog by rememberSaveable { mutableStateOf(false) }
    val liveStrokePoints = remember { mutableStateListOf<BrushStrokePoint>() }

    val pkg = uiState.selectionPackage
    val sourceBitmap = uiState.sourceBitmap
    val maskBitmap = uiState.activeMaskBitmap
    val selectedMask = pkg?.masks?.firstOrNull { it.regionId == uiState.selectedRegionId }
    val editableMasks = pkg?.masks?.filter { !it.locked && it.editable }.orEmpty()
    val lockedMasks = pkg?.masks?.filter { it.locked || !it.editable }.orEmpty()
    val hasEditableTarget = editableMasks.isNotEmpty()
    val isLocked = selectedMask?.locked == true
    val isBusy = uiState.taskState == TaskVisualState.PROCESSANDO ||
        uiState.taskState == TaskVisualState.CARREGANDO_MODELO

    NexaScreenScaffold(
        title = "Seleção (IA 1 + Manual)",
        helpText = "IA 1 detecta pessoa, rosto e pose (ML Kit offline). Use Pincel, Borracha, Bloqueio e as ferramentas dos três pontos para ajustar antes da IA 2 ou Geração.",
        secondaryActions = listOf(
            SecondaryMenuAction("landmarks", if (uiState.showLandmarks) "Ocultar marcos" else "Mostrar marcos") {
                onToggleLandmarks()
            },
            SecondaryMenuAction("confidence", "Confiança por região") {
                showConfidencePanel = !showConfidencePanel
            },
            SecondaryMenuAction("invert", "Inverter seleção") {
                onApplyMorphology(MaskEditOperation.INVERT)
            },
            SecondaryMenuAction("smooth", "Suavizar bordas") {
                onApplyMorphology(MaskEditOperation.SMOOTH)
            },
            SecondaryMenuAction("expand", "Expandir seleção") {
                onApplyMorphology(MaskEditOperation.EXPAND)
            },
            SecondaryMenuAction("contract", "Contrair seleção") {
                onApplyMorphology(MaskEditOperation.CONTRACT)
            }
        ),
        canNavigateBack = true,
        onNavigateBack = onNavigateBack,
        taskState = uiState.taskState,
        taskDetail = uiState.statusDetail
    ) { innerPadding ->
        EmptyStageTwoBody(
            innerPadding = innerPadding,
            stageNotice = "Etapa 6 ativa — Pincel, borracha, bloqueio e bordas integrados antes da IA 2 ou Geração.",
            taskState = uiState.taskState,
            taskDetail = uiState.statusDetail,
            secondaryFeedback = uiState.feedbackMessage
        ) {
            if (isBusy) {
                OutlinedButton(
                    onClick = onCancelSegmentation,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = null)
                    Spacer(modifier = Modifier.padding(4.dp))
                    Text("Cancelar tarefa de seleção")
                }
            } else {
                Button(
                    enabled = sourceBitmap != null,
                    onClick = onRunSegmentation,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.AutoAwesome, contentDescription = null)
                    Spacer(modifier = Modifier.padding(4.dp))
                    Text(if (pkg == null) "Executar IA 1 (Detectar regiões)" else "Reanalisar com IA 1")
                }
            }

            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 240.dp, max = 360.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (sourceBitmap != null) {
                        val imgW = sourceBitmap.width.toFloat().coerceAtLeast(1f)
                        val imgH = sourceBitmap.height.toFloat().coerceAtLeast(1f)
                        val canvasW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                        val canvasH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
                        val scale = min(canvasW / imgW, canvasH / imgH)
                        val drawnW = imgW * scale
                        val drawnH = imgH * scale
                        val offsetX = (canvasW - drawnW) / 2f
                        val offsetY = (canvasH - drawnH) / 2f

                        fun mapToNorm(pos: Offset): BrushStrokePoint {
                            val nx = ((pos.x - offsetX) / drawnW).coerceIn(0f, 1f)
                            val ny = ((pos.y - offsetY) / drawnH).coerceIn(0f, 1f)
                            return BrushStrokePoint(nx, ny)
                        }

                        val canPaint = pkg != null && !isBusy && !isLocked &&
                            uiState.activeTool != ManualSelectionTool.VIEW

                        val interactionModifier = if (canPaint) {
                            Modifier
                                .fillMaxSize()
                                .pointerInput(uiState.activeTool, uiState.selectedRegionId, uiState.brushRadiusPx) {
                                    detectTapGestures { pos ->
                                        onApplyBrushBatch(listOf(mapToNorm(pos)))
                                    }
                                }
                                .pointerInput(uiState.activeTool, uiState.selectedRegionId, uiState.brushRadiusPx) {
                                    detectDragGestures(
                                        onDragStart = { start ->
                                            liveStrokePoints.clear()
                                            liveStrokePoints += mapToNorm(start)
                                        },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            liveStrokePoints += mapToNorm(change.position)
                                        },
                                        onDragEnd = {
                                            val batch = liveStrokePoints.toList()
                                            liveStrokePoints.clear()
                                            onApplyBrushBatch(batch)
                                        },
                                        onDragCancel = {
                                            liveStrokePoints.clear()
                                        }
                                    )
                                }
                        } else {
                            Modifier.fillMaxSize()
                        }

                        Box(modifier = interactionModifier) {
                            val baseImage = remember(sourceBitmap) { sourceBitmap.asImageBitmap() }
                            Image(
                                bitmap = baseImage,
                                contentDescription = "Imagem analisada",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                            if (maskBitmap != null) {
                                val maskImage = remember(maskBitmap) { maskBitmap.asImageBitmap() }
                                Image(
                                    bitmap = maskImage,
                                    contentDescription = "Máscara ativa",
                                    contentScale = ContentScale.Fit,
                                    alpha = 0.48f,
                                    colorFilter = ColorFilter.tint(
                                        color = if (isLocked) Color(0xFF059669) else Color(0xFF1D4ED8),
                                        blendMode = BlendMode.SrcIn
                                    ),
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                if (uiState.showLandmarks && pkg != null) {
                                    pkg.landmarks.forEach { lm ->
                                        drawCircle(
                                            color = if (lm.occluded) Color(0xFFF59E0B) else Color(0xFF10B981),
                                            radius = 4.dp.toPx(),
                                            center = Offset(
                                                x = offsetX + lm.xNormalized * drawnW,
                                                y = offsetY + lm.yNormalized * drawnH
                                            )
                                        )
                                    }
                                }
                                if (liveStrokePoints.isNotEmpty()) {
                                    val strokeColor = if (uiState.activeTool == ManualSelectionTool.BRUSH) {
                                        Color(0xFF3B82F6).copy(alpha = 0.65f)
                                    } else {
                                        Color(0xFFEF4444).copy(alpha = 0.65f)
                                    }
                                    liveStrokePoints.forEach { pt ->
                                        drawCircle(
                                            color = strokeColor,
                                            radius = (uiState.brushRadiusPx * scale).coerceAtLeast(6f),
                                            center = Offset(
                                                x = offsetX + pt.xNormalized * drawnW,
                                                y = offsetY + pt.yNormalized * drawnH
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        Text(
                            text = "Importe e salve uma imagem no Editor primeiro.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }

            if (pkg != null) {
                if (pkg.requestedPromptSummary.isNotBlank()) {
                    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("Vínculo IA 1 ↔ Prompt ativo", style = MaterialTheme.typography.titleSmall)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = pkg.requestedPromptSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
                Text("Máscaras (v${pkg.version})", style = MaterialTheme.typography.titleMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    pkg.masks.forEach { mask ->
                        val pct = (mask.confidence * 100f).roundToInt()
                        val lockTag = if (mask.locked) " [Bloq.]" else ""
                        val promptTag = if (mask.regionId in pkg.matchedRegionIds) " ★" else ""
                        FilterChip(
                            selected = uiState.selectedRegionId == mask.regionId,
                            onClick = { onSelectRegion(mask.regionId) },
                            label = { Text("${mask.label} ($pct%)$promptTag$lockTag") }
                        )
                    }
                }

                if (showConfidencePanel) {
                    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("Confiança e cobertura por região", style = MaterialTheme.typography.titleMedium)
                            Spacer(modifier = Modifier.height(4.dp))
                            pkg.masks.forEach { mask ->
                                Text(
                                    text = "• ${mask.label}: confiança ${(mask.confidence * 100).roundToInt()}% • área ${(mask.coverageFraction * 100).roundToInt()}% • ${if (mask.locked) "Bloqueada" else "Editável"}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                if (pkg.unrecognizedRegions.isNotEmpty()) {
                    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "Regiões não identificadas / ocultas / sem modelo",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            pkg.unrecognizedRegions.forEach { issue ->
                                Text(
                                    text = "• ${issue.label}: ${issue.reason}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = uiState.activeTool == ManualSelectionTool.BRUSH,
                    enabled = pkg != null && !isBusy && !isLocked,
                    onClick = {
                        onSelectTool(
                            if (uiState.activeTool == ManualSelectionTool.BRUSH) {
                                ManualSelectionTool.VIEW
                            } else {
                                ManualSelectionTool.BRUSH
                            }
                        )
                    },
                    leadingIcon = { Icon(Icons.Outlined.Brush, contentDescription = null) },
                    label = { Text("Pincel") },
                    modifier = Modifier.weight(1f)
                )
                FilterChip(
                    selected = uiState.activeTool == ManualSelectionTool.ERASER,
                    enabled = pkg != null && !isBusy && !isLocked,
                    onClick = {
                        onSelectTool(
                            if (uiState.activeTool == ManualSelectionTool.ERASER) {
                                ManualSelectionTool.VIEW
                            } else {
                                ManualSelectionTool.ERASER
                            }
                        )
                    },
                    leadingIcon = { Icon(Icons.Outlined.CleaningServices, contentDescription = null) },
                    label = { Text("Borracha") },
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    enabled = pkg != null && !isBusy && selectedMask != null,
                    onClick = onToggleLockRegion,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (isLocked) Icons.Outlined.LockOpen else Icons.Outlined.Lock,
                        contentDescription = null
                    )
                    Spacer(modifier = Modifier.padding(2.dp))
                    Text(if (isLocked) "Desbloq." else "Bloquear")
                }
            }

            if (pkg != null && uiState.activeTool != ManualSelectionTool.VIEW) {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text(
                            text = "Raio do ${uiState.activeTool.label}: ${uiState.brushRadiusPx.roundToInt()} px",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Slider(
                            value = uiState.brushRadiusPx,
                            onValueChange = onBrushRadiusChange,
                            valueRange = 10f..64f
                        )
                    }
                }
            }

            if (uiState.canUndoManualEdit) {
                OutlinedButton(
                    enabled = !isBusy,
                    onClick = onUndoManualEdit,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = null)
                    Spacer(modifier = Modifier.padding(4.dp))
                    Text("Desfazer último ajuste manual")
                }
            }

            FilledTonalButton(
                enabled = pkg != null && !isBusy,
                onClick = onOpenRefinement,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Refinar seleção com IA 2 (sem gerar imagem)")
            }

            Button(
                enabled = pkg != null && !isBusy && hasEditableTarget,
                onClick = { showApprovalDialog = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Aprovar seleção e ir para Geração")
            }

            if (pkg != null && !hasEditableTarget) {
                Text(
                    text = "Nenhuma região editável disponível: desbloqueie ao menos uma máscara antes de aprovar.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }

    if (showApprovalDialog && pkg != null) {
        AlertDialog(
            onDismissRequest = { showApprovalDialog = false },
            title = { Text("Aprovação Manual Segura (v${pkg.version})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Revise a configuração das máscaras antes de selar com SHA-256 para geração:",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "• Alvos editáveis (${editableMasks.size}): ${editableMasks.joinToString { it.label }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = if (lockedMasks.isNotEmpty()) {
                            "• Áreas travadas (${lockedMasks.size}): ${lockedMasks.joinToString { it.label }}"
                        } else {
                            "• Nenhuma região explicitamente travada."
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (pkg.unrecognizedRegions.isNotEmpty()) {
                        Text(
                            text = "• Observações da IA 1: ${pkg.unrecognizedRegions.size} item(ns) não reconhecido(s) ou sem modelo.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showApprovalDialog = false
                        onApproveAndGenerate()
                    }
                ) {
                    Text("Confirmar e aprovar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showApprovalDialog = false }) {
                    Text("Cancelar")
                }
            }
        )
    }
}
