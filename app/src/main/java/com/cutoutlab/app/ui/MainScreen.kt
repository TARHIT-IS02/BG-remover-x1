package com.cutoutlab.app.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cutoutlab.app.io.ExportFormat
import com.cutoutlab.app.io.ExportResolution
import com.cutoutlab.app.io.Exporter
import com.cutoutlab.app.seg.EngineId
import com.cutoutlab.app.vm.MainViewModel
import kotlin.math.roundToInt

private fun EngineId.roleLabel(): String = when (this) {
    EngineId.ML_KIT -> "Auto subject"
    EngineId.MODNET -> "Portrait matte"
    EngineId.EDGESAM -> "Object SAM"
    EngineId.U2NETP -> "Fast saliency"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(viewModel: MainViewModel) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    var showingOriginal by remember { mutableStateOf(false) }

    var cropLeft by remember { mutableFloatStateOf(0f) }
    var cropTop by remember { mutableFloatStateOf(0f) }
    var cropRight by remember { mutableFloatStateOf(1f) }
    var cropBottom by remember { mutableFloatStateOf(1f) }
    var cropAspect by remember { mutableStateOf(CropAspect.FREE) }

    LaunchedEffect(state.isCropping, state.sourceBitmap) {
        if (state.isCropping) {
            cropLeft = 0f
            cropTop = 0f
            cropRight = 1f
            cropBottom = 1f
            cropAspect = CropAspect.FREE
        }
    }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.selectImage(uri)
        }
    }

    val openPicker = {
        picker.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "CutOut Lab",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        val count = state.availableEngines.size
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "$count / 4 ready",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (state.isBusy || state.isDownloadingModel) {
                val pct = state.downloadProgressPct
                if (pct != null && state.isDownloadingModel) {
                    LinearProgressIndicator(
                        progress = { (pct / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                }
            }

            state.statusText?.let { status ->
                StatusBanner(
                    text = status,
                    accent = MaterialTheme.colorScheme.primary,
                    bg = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                )
            }

            state.errorMessage?.let { err ->
                StatusBanner(
                    text = err,
                    accent = MaterialTheme.colorScheme.error,
                    bg = MaterialTheme.colorScheme.error.copy(alpha = 0.12f)
                )
            }

            state.infoMessage?.let { msg ->
                StatusBanner(
                    text = msg,
                    accent = ReadyGreen,
                    bg = ReadyGreen.copy(alpha = 0.12f)
                )
            }

            val src = state.sourceBitmap
            if (src == null) {
                EmptyStudioView(
                    availableEngines = state.availableEngines,
                    selectedEngine = state.selectedEngine,
                    onSelectEngine = { viewModel.selectEngine(it) },
                    onSelectImage = openPicker
                )
            } else if (state.fullscreenCompareItem != null) {
                CompareFullscreenView(
                    item = state.fullscreenCompareItem!!,
                    onSave = { bmp -> viewModel.saveExport(bmp) },
                    onShare = { bmp ->
                        viewModel.shareExport(bmp) { intent ->
                            context.startActivity(Intent.createChooser(intent, "Share ${state.exportFormat.label}"))
                        }
                    },
                    onClose = { viewModel.closeCompareFullscreen() }
                )
            } else if (state.showCompareGrid) {
                CompareGrid(
                    results = state.compareResults,
                    onItemClick = { viewModel.openCompareItem(it) },
                    onClose = { viewModel.closeCompareGrid() }
                )
            } else {
                // Full transparent canvas matching the exact current image aspect ratio (updates on crop!)
                val imageAspect = (src.width.toFloat() / src.height.toFloat()).coerceAtLeast(0.25f)
                val hasResult = state.resultBitmap != null
                val activeBitmap = if (hasResult && !showingOriginal) state.resultBitmap!! else src
                val canvasShape = RoundedCornerShape(14.dp)

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(imageAspect)
                        .clip(canvasShape)
                        .border(1.dp, MaterialTheme.colorScheme.outline, canvasShape)
                        .pointerInput(state.resultBitmap, state.isCropping) {
                            if (state.resultBitmap != null && !state.isCropping) {
                                detectTapGestures(
                                    onPress = {
                                        showingOriginal = true
                                        tryAwaitRelease()
                                        showingOriginal = false
                                    }
                                )
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    // Always render transparent checkerboard behind the image on the canvas
                    CheckerboardBackground(modifier = Modifier.fillMaxSize())
                    Image(
                        bitmap = activeBitmap.asImageBitmap(),
                        contentDescription = if (showingOriginal) "Original image" else "Canvas",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize()
                    )

                    if (state.isCropping) {
                        CropOverlay(
                            imageAspect = imageAspect,
                            left = cropLeft,
                            top = cropTop,
                            right = cropRight,
                            bottom = cropBottom,
                            activeAspect = cropAspect,
                            onLeftChange = { cropLeft = it },
                            onTopChange = { cropTop = it },
                            onRightChange = { cropRight = it },
                            onBottomChange = { cropBottom = it }
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(8.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color.Black.copy(alpha = 0.62f))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = when {
                                    hasResult && showingOriginal -> "Original"
                                    hasResult -> state.lastEngineId?.displayName ?: "Cutout"
                                    else -> "${src.width}×${src.height}"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White
                            )
                        }
                    }
                }

                // Canvas metrics bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val metaText = if (hasResult && state.lastMask != null) {
                        val m = state.lastMask!!
                        "load ${m.loadMs} ms · infer ${m.inferenceMs} ms · ${src.width}×${src.height} px"
                    } else {
                        "Canvas ${src.width}×${src.height} px"
                    }
                    Text(
                        text = metaText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (hasResult && !state.isCropping) {
                        Text(
                            text = "Hold to compare",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                if (state.isCropping) {
                    val cropW = ((cropRight - cropLeft) * src.width).toInt().coerceAtLeast(1)
                    val cropH = ((cropBottom - cropTop) * src.height).toInt().coerceAtLeast(1)
                    CropControlsPanel(
                        activeAspect = cropAspect,
                        onSelectAspect = { aspect ->
                            cropAspect = aspect
                            if (aspect.ratio != null) {
                                val r = fitCropRectToAspect(imageAspect, aspect.ratio)
                                cropLeft = r[0]
                                cropTop = r[1]
                                cropRight = r[2]
                                cropBottom = r[3]
                            } else {
                                cropLeft = 0f
                                cropTop = 0f
                                cropRight = 1f
                                cropBottom = 1f
                            }
                        },
                        cropW = cropW,
                        cropH = cropH,
                        onApply = { viewModel.applyCrop(cropLeft, cropTop, cropRight, cropBottom) },
                        onCancel = { viewModel.cancelCrop() }
                    )
                } else {
                    // Models Section
                    SectionCard(title = "Segmentation model") {
                        EngineCardsGrid(
                            selectedEngine = state.selectedEngine,
                            availableEngines = state.availableEngines,
                            enabled = !state.isBusy,
                            onSelect = { viewModel.selectEngine(it) }
                        )
                    }

                    // Tools & Actions Section
                    SectionCard(title = "Tools") {
                        Button(
                            onClick = { viewModel.removeBackground() },
                            enabled = !state.isBusy && state.selectedEngine in state.availableEngines,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Text(
                                text = "Remove background · ${state.selectedEngine.displayName}",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.startCrop() },
                                enabled = !state.isBusy,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                            ) {
                                Text("Crop")
                            }
                            OutlinedButton(
                                onClick = { viewModel.compareAll() },
                                enabled = !state.isBusy && state.availableEngines.isNotEmpty(),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                            ) {
                                Text("Compare")
                            }
                            OutlinedButton(
                                onClick = openPicker,
                                enabled = !state.isBusy,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                            ) {
                                Text("Photo")
                            }
                        }
                    }

                    // Edge Refinement + Export Section
                    if (hasResult) {
                        val (outW, outH) = Exporter.computeOutputDimensions(
                            srcWidth = src.width,
                            srcHeight = src.height,
                            resolution = state.exportResolution
                        )

                        SectionCard(title = "Edge refine") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Feather",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${state.featherPx} px",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Slider(
                                value = state.featherPx.toFloat(),
                                onValueChange = { viewModel.setFeatherPx(it.roundToInt()) },
                                valueRange = 0f..4f,
                                steps = 3,
                                colors = SliderDefaults.colors(
                                    thumbColor = MaterialTheme.colorScheme.primary,
                                    activeTrackColor = MaterialTheme.colorScheme.primary
                                )
                            )
                        }

                        SectionCard(title = "Export · ${outW}×${outH} px · ${state.exportFormat.label}") {
                            Text(
                                text = "Format",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ExportFormat.entries.forEach { fmt ->
                                    SelectableChip(
                                        label = fmt.label,
                                        selected = state.exportFormat == fmt,
                                        onClick = { viewModel.selectExportFormat(fmt) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }

                            Text(
                                text = "Resolution",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ExportResolution.entries.forEach { res ->
                                    SelectableChip(
                                        label = res.label,
                                        selected = state.exportResolution == res,
                                        onClick = { viewModel.selectExportResolution(res) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }

                            if (!state.exportFormat.supportsAlpha) {
                                Text(
                                    text = "JPG does not support transparency (white background applied).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { viewModel.saveExport() },
                                    enabled = !state.isBusy,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                ) {
                                    Text("Save ${state.exportFormat.label}")
                                }
                                OutlinedButton(
                                    onClick = {
                                        viewModel.shareExport { intent ->
                                            context.startActivity(
                                                Intent.createChooser(intent, "Share ${state.exportFormat.label}")
                                            )
                                        }
                                    },
                                    enabled = !state.isBusy,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                ) {
                                    Text("Share")
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SelectableChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
            )
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outline,
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
            else MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
}

@Composable
private fun EmptyStudioView(
    availableEngines: Set<EngineId>,
    selectedEngine: EngineId,
    onSelectEngine: (EngineId) -> Unit,
    onSelectImage: () -> Unit
) {
    val dropShape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(dropShape)
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outline, dropShape)
                .clickable(onClick = onSelectImage)
                .padding(horizontal = 24.dp, vertical = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                MinimalImageGlyph(
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Open a photo",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Transparent canvas · Crop · PNG / JPG / WebP up to 4K",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Button(
                onClick = onSelectImage,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.height(46.dp)
            ) {
                Text(
                    text = "Select image",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }

        SectionCard(title = "Available engines") {
            EngineCardsGrid(
                selectedEngine = selectedEngine,
                availableEngines = availableEngines,
                enabled = true,
                onSelect = onSelectEngine
            )
        }
    }
}

@Composable
fun SectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outline, shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        content()
    }
}

@Composable
private fun EngineCardsGrid(
    selectedEngine: EngineId,
    availableEngines: Set<EngineId>,
    enabled: Boolean,
    onSelect: (EngineId) -> Unit
) {
    val rows = EngineId.entries.chunked(2)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in rows) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for (id in row) {
                    val isAvailable = id in availableEngines
                    val isSelected = id == selectedEngine && isAvailable
                    val shape = RoundedCornerShape(12.dp)
                    val bg = when {
                        isSelected -> MaterialTheme.colorScheme.primaryContainer
                        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    }
                    val borderColor = when {
                        isSelected -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.outline
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(shape)
                            .background(bg)
                            .border(if (isSelected) 1.5.dp else 1.dp, borderColor, shape)
                            .clickable(enabled = enabled && isAvailable) { onSelect(id) }
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = id.displayName,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (isAvailable) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (isAvailable) ReadyGreen else MissingAmber)
                            )
                        }
                        Text(
                            text = if (isAvailable) id.roleLabel() else "Model missing",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusBanner(
    text: String,
    accent: Color,
    bg: Color
) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bg)
            .border(1.dp, accent.copy(alpha = 0.35f), shape)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(accent)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = accent
        )
    }
}

@Composable
private fun MinimalImageGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val stroke = 2.dp.toPx()
        drawRoundRect(
            color = color,
            topLeft = Offset(stroke, stroke),
            size = Size(size.width - stroke * 2, size.height - stroke * 2),
            cornerRadius = CornerRadius(4.dp.toPx()),
            style = Stroke(width = stroke)
        )
        drawCircle(
            color = color,
            radius = size.minDimension * 0.09f,
            center = Offset(size.width * 0.33f, size.height * 0.35f)
        )
        val mountain = Path().apply {
            moveTo(size.width * 0.16f, size.height * 0.78f)
            lineTo(size.width * 0.44f, size.height * 0.52f)
            lineTo(size.width * 0.62f, size.height * 0.68f)
            lineTo(size.width * 0.74f, size.height * 0.56f)
            lineTo(size.width * 0.86f, size.height * 0.78f)
        }
        drawPath(
            path = mountain,
            color = color,
            style = Stroke(width = stroke)
        )
    }
}
