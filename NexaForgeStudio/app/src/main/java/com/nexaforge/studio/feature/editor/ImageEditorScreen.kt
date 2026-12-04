package com.nexaforge.studio.feature.editor

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nexaforge.studio.engine.image_processing.CropAspectPreset
import com.nexaforge.studio.ui.components.EmptyStageTwoBody
import com.nexaforge.studio.ui.components.NexaScreenScaffold
import com.nexaforge.studio.ui.components.SecondaryMenuAction
import com.nexaforge.studio.ui.components.TaskVisualState

@Composable
fun ImageEditorScreen(
    uiState: ImageEditorUiState,
    onImportUri: (android.content.Context, android.net.Uri) -> Unit,
    onCancelTask: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onRotate90: () -> Unit,
    onCropPreset: (CropAspectPreset) -> Unit,
    onSaveCopy: () -> Unit,
    onExportGallery: (android.content.Context) -> Unit,
    onDiscardUnsaved: () -> Unit,
    onOpenSelection: () -> Unit,
    onOpenGeneration: () -> Unit,
    onNavigateBack: () -> Unit,
    bottomBar: @Composable () -> Unit
) {
    val context = LocalContext.current
    var showCropPanel by rememberSaveable { mutableStateOf(false) }
    var showMetadataPanel by rememberSaveable { mutableStateOf(false) }
    var localNotice by rememberSaveable { mutableStateOf<String?>(null) }

    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            zoomScale = 1f
            panOffset = Offset.Zero
            localNotice = null
            onImportUri(context, uri)
        } else {
            localNotice = "Seleção de arquivo cancelada."
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            zoomScale = 1f
            panOffset = Offset.Zero
            localNotice = null
            onImportUri(context, uri)
        } else {
            localNotice = "Seleção de foto cancelada pelo usuário."
        }
    }

    val launchImageImport: () -> Unit = {
        val launchedPicker = runCatching {
            photoPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        }
        if (launchedPicker.isFailure) {
            openDocumentLauncher.launch(arrayOf("image/*"))
        }
    }

    val currentBitmap = uiState.currentBitmap
    val hasImage = currentBitmap != null
    val isBusy = uiState.taskState == TaskVisualState.PROCESSANDO

    NexaScreenScaffold(
        title = "Editor de imagem",
        helpText = "Tela independente de edição de imagem. Importa JPEG/PNG/WEBP/HEIF com correção EXIF e redução segura para 4 GB RAM, permite zoom por pinça, recorte, rotação, desfazer/refazer e salvamento privado.",
        secondaryActions = listOf(
            SecondaryMenuAction("import_files", "Importar via arquivos (SAF)") {
                openDocumentLauncher.launch(arrayOf("image/*"))
            },
            SecondaryMenuAction("crop", if (showCropPanel) "Ocultar recorte" else "Recortar") {
                showCropPanel = !showCropPanel
            },
            SecondaryMenuAction("rotate", "Girar 90°") {
                if (hasImage && !isBusy) onRotate90() else localNotice = "Importe uma imagem primeiro."
            },
            SecondaryMenuAction("export", "Exportar para galeria") {
                if (hasImage && !isBusy) onExportGallery(context) else localNotice = "Importe uma imagem primeiro."
            },
            SecondaryMenuAction("details", "Detalhes técnicos (EXIF)") {
                showMetadataPanel = !showMetadataPanel
            }
        ),
        canNavigateBack = true,
        hasUnsavedChanges = uiState.hasUnsavedChanges,
        onNavigateBack = {
            if (uiState.hasUnsavedChanges) {
                onDiscardUnsaved()
            }
            onNavigateBack()
        },
        taskState = uiState.taskState,
        taskDetail = uiState.statusDetail,
        bottomBar = bottomBar
    ) { innerPadding ->
        EmptyStageTwoBody(
            innerPadding = innerPadding,
            stageNotice = "Etapa 4 ativa — Importação segura com EXIF, zoom por pinça, recorte, rotação, desfazer/refazer e cópia privada.",
            taskState = uiState.taskState,
            taskDetail = uiState.statusDetail,
            secondaryFeedback = localNotice ?: uiState.feedbackMessage
        ) {
            if (isBusy) {
                OutlinedButton(
                    onClick = onCancelTask,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = null)
                    Spacer(modifier = Modifier.padding(4.dp))
                    Text("Cancelar processamento")
                }
            }

            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 280.dp, max = 380.dp)
                        .clipToBounds()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        .pointerInput(currentBitmap) {
                            if (currentBitmap != null) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    val newScale = (zoomScale * zoom).coerceIn(1f, 5f)
                                    zoomScale = newScale
                                    panOffset = if (newScale > 1f) {
                                        panOffset + pan
                                    } else {
                                        Offset.Zero
                                    }
                                }
                            }
                        }
                        .pointerInput(currentBitmap) {
                            detectTapGestures(
                                onDoubleTap = {
                                    zoomScale = 1f
                                    panOffset = Offset.Zero
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (currentBitmap != null) {
                        val imageBitmap = remember(currentBitmap) { currentBitmap.asImageBitmap() }
                        Image(
                            bitmap = imageBitmap,
                            contentDescription = "Imagem no editor",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer(
                                    scaleX = zoomScale,
                                    scaleY = zoomScale,
                                    translationX = panOffset.x,
                                    translationY = panOffset.y
                                )
                        )
                    } else {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "Canvas amplo da imagem",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Toque em Importar para abrir uma fotografia do aparelho",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (hasImage && zoomScale > 1.01f) {
                TextButton(
                    onClick = {
                        zoomScale = 1f
                        panOffset = Offset.Zero
                    },
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text("Redefinir zoom (${String.format(java.util.Locale.US, "%.1fx", zoomScale)})")
                }
            }

            if (showCropPanel) {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Recorte rápido", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CropAspectPreset.entries.forEach { preset ->
                                FilterChip(
                                    selected = false,
                                    enabled = hasImage && !isBusy,
                                    onClick = { onCropPreset(preset) },
                                    label = { Text(preset.label) }
                                )
                            }
                        }
                    }
                }
            }

            if (showMetadataPanel) {
                val meta = uiState.metadata
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Detalhes técnicos e EXIF", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (meta != null) {
                                "Formato: ${meta.mimeType}\n" +
                                    "Original: ${meta.originalWidth}×${meta.originalHeight} px (amostragem ${meta.inSampleSize}x)\n" +
                                    "Trabalho: ${currentBitmap?.width ?: meta.workingWidth}×${currentBitmap?.height ?: meta.workingHeight} px\n" +
                                    "EXIF: ${meta.exifOrientationLabel}" +
                                    (meta.cameraModel?.let { "\nDispositivo: $it" } ?: "") +
                                    (meta.capturedAt?.let { "\nData: $it" } ?: "")
                            } else if (currentBitmap != null) {
                                "Dimensões carregadas: ${currentBitmap.width}×${currentBitmap.height} px"
                            } else {
                                "Nenhuma imagem carregada."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    enabled = !isBusy,
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier.weight(1.4f)
                ) {
                    Icon(Icons.Outlined.FileOpen, contentDescription = null)
                    Spacer(modifier = Modifier.padding(2.dp))
                    Text("Importar")
                }
                OutlinedButton(
                    enabled = uiState.canUndo && !isBusy,
                    onClick = onUndo,
                    modifier = Modifier.weight(0.8f)
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = "Desfazer")
                }
                OutlinedButton(
                    enabled = uiState.canRedo && !isBusy,
                    onClick = onRedo,
                    modifier = Modifier.weight(0.8f)
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Redo, contentDescription = "Refazer")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    enabled = hasImage && !isBusy,
                    onClick = { showCropPanel = !showCropPanel },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.Check, contentDescription = null)
                    Spacer(modifier = Modifier.padding(2.dp))
                    Text("Recortar")
                }
                OutlinedButton(
                    enabled = hasImage && !isBusy,
                    onClick = onSaveCopy,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.Save, contentDescription = null)
                    Spacer(modifier = Modifier.padding(2.dp))
                    Text("Salvar cópia")
                }
            }

            Button(
                enabled = hasImage && !isBusy,
                onClick = onOpenSelection,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Outlined.AutoFixHigh, contentDescription = null)
                Spacer(modifier = Modifier.padding(4.dp))
                Text("Selecionar região (IA 1)")
            }

            OutlinedButton(
                enabled = hasImage && !isBusy,
                onClick = onOpenGeneration,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Avançar para Geração")
            }
        }
    }
}
