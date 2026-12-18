package com.cutoutlab.app.ui

import android.content.Intent
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cutoutlab.app.io.ExportFormat
import com.cutoutlab.app.io.ExportResolution
import com.cutoutlab.app.io.Exporter
import com.cutoutlab.app.seg.EngineId
import com.cutoutlab.app.vm.MainUiState
import com.cutoutlab.app.vm.MainViewModel
import kotlinx.coroutines.delay
import java.util.Locale

private enum class EditorTab(val label: String) {
    MODELS("Models"),
    REFINE("Refine"),
    MASK("Mask"),
    CROP("Crop"),
    COMPARE("Compare"),
    EXPORT("Export")
}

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
    var activeTab by remember { mutableStateOf(EditorTab.MODELS) }
    var canvasScale by remember { mutableFloatStateOf(1f) }
    var canvasOffsetX by remember { mutableFloatStateOf(0f) }
    var canvasOffsetY by remember { mutableFloatStateOf(0f) }

    var cropLeft by remember { mutableFloatStateOf(0f) }
    var cropTop by remember { mutableFloatStateOf(0f) }
    var cropRight by remember { mutableFloatStateOf(1f) }
    var cropBottom by remember { mutableFloatStateOf(1f) }
    var cropAspect by remember { mutableStateOf(CropAspect.FREE) }

    LaunchedEffect(state.isCropping, state.isMasking, state.sourceBitmap) {
        if (state.isCropping) {
            cropLeft = 0f
            cropTop = 0f
            cropRight = 1f
            cropBottom = 1f
            cropAspect = CropAspect.FREE
            activeTab = EditorTab.CROP
        } else if (state.isMasking) {
            activeTab = EditorTab.MASK
        } else if (activeTab == EditorTab.CROP || activeTab == EditorTab.MASK) {
            activeTab = EditorTab.MODELS
        }
    }

    LaunchedEffect(state.sourceBitmap, state.isCropping) {
        canvasScale = 1f
        canvasOffsetX = 0f
        canvasOffsetY = 0f
        if (state.sourceBitmap == null) {
            activeTab = EditorTab.MODELS
        }
    }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.selectImage(uri)
        }
    }

    val openGallery: () -> Unit = {
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    val shareBitmap: (android.graphics.Bitmap?) -> Unit = { overrideBmp ->
        viewModel.shareExport(overrideBmp) { intent ->
            val chooser = Intent.createChooser(intent, "Share ${state.exportFormat.label}")
            context.startActivity(chooser)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
                navigationIcon = {
                    if (state.sourceBitmap != null) {
                        ToolbarIconButton(
                            onClick = { viewModel.goHome() },
                            enabled = !state.isBusy,
                            modifier = Modifier.padding(start = 8.dp)
                        ) { tint ->
                            HomeIcon(color = tint, modifier = Modifier.size(19.dp))
                        }
                    }
                },
                title = {
                    Text(
                        text = "CutOut Lab",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                actions = {
                    if (state.sourceBitmap != null) {
                        ToolbarIconButton(
                            onClick = { viewModel.undo() },
                            enabled = state.canUndo && !state.isBusy
                        ) { tint ->
                            UndoIcon(color = tint, modifier = Modifier.size(19.dp))
                        }
                        Spacer(modifier = Modifier.size(4.dp))
                        ToolbarIconButton(
                            onClick = { viewModel.redo() },
                            enabled = state.canRedo && !state.isBusy
                        ) { tint ->
                            RedoIcon(color = tint, modifier = Modifier.size(19.dp))
                        }
                        Spacer(modifier = Modifier.size(8.dp))
                    } else {
                        Box(
                            modifier = Modifier
                                .padding(end = 14.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(999.dp))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (state.availableEngines.isNotEmpty()) ReadyGreen
                                            else MissingAmber
                                        )
                                )
                                Text(
                                    text = "${state.availableEngines.size}/4 ready",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        val src = state.sourceBitmap

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (src == null) {
                HomeEmptyState(
                    state = state,
                    onPickPhoto = openGallery,
                    onSelectEngine = { viewModel.selectEngine(it) },
                    modifier = Modifier.fillMaxSize()
                )
            } else if (state.fullscreenCompareItem != null) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    val imgAspect = (src.width.toFloat() / src.height.toFloat()).coerceIn(0.45f, 2.2f)
                    CompareFullscreenView(
                        item = state.fullscreenCompareItem!!,
                        imageAspect = imgAspect,
                        onSave = { bmp -> viewModel.saveExport(bmp) },
                        onShare = { bmp -> shareBitmap(bmp) },
                        onClose = { viewModel.closeCompareFullscreen() }
                    )
                }
            } else if (state.showCompareGrid) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (state.isBusy) {
                        ProcessingBanner(state = state)
                    }
                    val imgAspect = (src.width.toFloat() / src.height.toFloat()).coerceIn(0.45f, 2.2f)
                    CompareGrid(
                        results = state.compareResults,
                        imageAspect = imgAspect,
                        onItemClick = { item -> viewModel.openCompareItem(item) },
                        onClose = { viewModel.closeCompareGrid() }
                    )
                }
            } else {
                // Full-bleed Studio Artboard Canvas
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val imgAspect = (src.width.toFloat() / src.height.toFloat()).coerceIn(0.25f, 4f)
                    val displayBmp = if (showingOriginal || state.resultBitmap == null || state.isCropping) {
                        src
                    } else {
                        state.resultBitmap!!
                    }
                    val shape = RoundedCornerShape(14.dp)

                    Box(
                        modifier = Modifier
                            .aspectRatio(imgAspect)
                            .clip(shape)
                            .border(1.dp, MaterialTheme.colorScheme.outline, shape)
                            .pointerInput(state.isCropping, state.isMasking) {
                                if (!state.isCropping && !state.isMasking) {
                                    detectTransformGestures { _, pan, zoom, _ ->
                                        val nextScale = (canvasScale * zoom).coerceIn(1f, 5f)
                                        if (nextScale <= 1.01f) {
                                            canvasScale = 1f
                                            canvasOffsetX = 0f
                                            canvasOffsetY = 0f
                                        } else {
                                            val maxX = size.width * (nextScale - 1f) * 0.5f
                                            val maxY = size.height * (nextScale - 1f) * 0.5f
                                            canvasScale = nextScale
                                            canvasOffsetX = (canvasOffsetX + pan.x).coerceIn(-maxX, maxX)
                                            canvasOffsetY = (canvasOffsetY + pan.y).coerceIn(-maxY, maxY)
                                        }
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer(
                                    scaleX = canvasScale,
                                    scaleY = canvasScale,
                                    translationX = canvasOffsetX,
                                    translationY = canvasOffsetY
                                )
                        ) {
                            CheckerboardBackground(modifier = Modifier.fillMaxSize())
                            Image(
                                bitmap = displayBmp.asImageBitmap(),
                                contentDescription = "Canvas preview",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        if (state.isCropping) {
                            CropOverlay(
                                imageAspect = imgAspect,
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
                        }

                        if (state.isMasking) {
                            MaskBrushOverlay(
                                overlayBitmap = state.maskOverlayBitmap,
                                showOverlay = state.showRedMaskOverlay,
                                brushRadiusPx = state.brushSizePx,
                                imageWidth = src.width,
                                imageHeight = src.height,
                                onStrokeStart = { viewModel.beginMaskStroke() },
                                onStrokePoint = { nx, ny -> viewModel.paintMaskStrokeAt(nx, ny) },
                                onStrokeEnd = { viewModel.endMaskStroke() }
                            )
                        }

                        // Subtle canvas info pill (top-left)
                        if (!state.isBusy && !state.isDownloadingModel && !state.isCropping) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(8.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.Black.copy(alpha = 0.58f))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                val engineText = state.lastEngineId?.displayName
                                val label = when {
                                    showingOriginal -> "Original"
                                    engineText != null -> "$engineText · ${src.width}×${src.height}"
                                    else -> "${src.width}×${src.height}"
                                }
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White
                                )
                            }
                        }

                        // Dedicated Hold-to-Compare button + Zoom reset chip (top-right)
                        if (!state.isBusy && !state.isCropping) {
                            Row(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(8.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (canvasScale > 1.03f) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(Color.Black.copy(alpha = 0.68f))
                                            .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(999.dp))
                                            .clickable {
                                                canvasScale = 1f
                                                canvasOffsetX = 0f
                                                canvasOffsetY = 0f
                                            }
                                            .padding(horizontal = 9.dp, vertical = 5.dp)
                                    ) {
                                        Text(
                                            text = String.format(Locale.US, "%.1fx · Reset", canvasScale),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White
                                        )
                                    }
                                }
                                if (state.resultBitmap != null) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(
                                                if (showingOriginal) MaterialTheme.colorScheme.primary
                                                else Color.Black.copy(alpha = 0.72f)
                                            )
                                            .border(
                                                width = 1.dp,
                                                color = if (showingOriginal) MaterialTheme.colorScheme.primary
                                                else Color.White.copy(alpha = 0.25f),
                                                shape = RoundedCornerShape(999.dp)
                                            )
                                            .pointerInput(Unit) {
                                                detectTapGestures(
                                                    onPress = {
                                                        showingOriginal = true
                                                        tryAwaitRelease()
                                                        showingOriginal = false
                                                    }
                                                )
                                            }
                                            .padding(horizontal = 11.dp, vertical = 5.dp)
                                    ) {
                                        Text(
                                            text = if (showingOriginal) "Original" else "Compare",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White
                                        )
                                    }
                                }
                            }
                        }

                        // Centered Artboard Processing Overlay with live elapsed / estimated timer
                        if (state.isBusy || state.isDownloadingModel) {
                            ArtboardLoadingOverlay(state = state)
                        }
                    }
                }

                // Inline banners (saved / error / info)
                if (state.lastSavedPath != null) {
                    SavedSuccessBanner(
                        path = state.lastSavedPath!!,
                        onHome = { viewModel.goHome() },
                        onNewPhoto = openGallery,
                        onDismiss = { viewModel.dismissSavedBanner() },
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                    )
                } else if (state.errorMessage != null) {
                    StatusStrip(
                        text = state.errorMessage!!,
                        isError = true,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                    )
                } else if (state.infoMessage != null) {
                    StatusStrip(
                        text = state.infoMessage!!,
                        isError = false,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                    )
                }

                // Active Tool Panel
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outline,
                            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
                        )
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    when (activeTab) {
                        EditorTab.MODELS -> {
                            ModelsPanel(
                                state = state,
                                onSelectEngine = { viewModel.selectEngine(it) },
                                onRemoveBg = { viewModel.removeBackground() }
                            )
                        }

                        EditorTab.REFINE -> {
                            RefinePanel(
                                state = state,
                                onFeatherChange = { viewModel.setFeatherPx(it) },
                                onExpandChange = { viewModel.setExpandPx(it) },
                                onSmoothnessChange = { viewModel.setSmoothnessPct(it) },
                                onReset = { viewModel.resetRefinement() }
                            )
                        }

                        EditorTab.MASK -> {
                            MaskBrushPanel(
                                state = state,
                                onSelectErase = { viewModel.setBrushEraseMode(it) },
                                onBrushSizeChange = { viewModel.setBrushSizePx(it) },
                                onToggleOverlay = { viewModel.toggleRedMaskOverlay() },
                                onDone = { viewModel.stopMasking() }
                            )
                        }

                        EditorTab.CROP -> {
                            val cropW = ((cropRight - cropLeft) * src.width).toInt().coerceAtLeast(1)
                            val cropH = ((cropBottom - cropTop) * src.height).toInt().coerceAtLeast(1)
                            val imgAspect = (src.width.toFloat() / src.height.toFloat()).coerceAtLeast(0.01f)
                            CropControlsPanel(
                                activeAspect = cropAspect,
                                onSelectAspect = { aspect ->
                                    cropAspect = aspect
                                    if (aspect.ratio != null) {
                                        val rect = fitCropRectToAspect(imgAspect, aspect.ratio)
                                        cropLeft = rect[0]
                                        cropTop = rect[1]
                                        cropRight = rect[2]
                                        cropBottom = rect[3]
                                    }
                                },
                                cropW = cropW,
                                cropH = cropH,
                                onApply = {
                                    viewModel.applyCrop(cropLeft, cropTop, cropRight, cropBottom)
                                },
                                onCancel = {
                                    viewModel.cancelCrop()
                                }
                            )
                        }

                        EditorTab.COMPARE -> {
                            ComparePanel(
                                state = state,
                                onToggleEngine = { viewModel.toggleCompareEngine(it) },
                                onSelectVariations = { viewModel.setCompareVariations(it) },
                                onCompareAll = { viewModel.compareAll() }
                            )
                        }

                        EditorTab.EXPORT -> {
                            ExportPanel(
                                state = state,
                                srcWidth = src.width,
                                srcHeight = src.height,
                                onSelectFormat = { viewModel.selectExportFormat(it) },
                                onSelectResolution = { viewModel.selectExportResolution(it) },
                                onSave = { viewModel.saveExport() },
                                onShare = { shareBitmap(null) }
                            )
                        }
                    }

                    // Bottom Sectioned Toolbar
                    EditorTabBar(
                        activeTab = activeTab,
                        enabled = !state.isBusy,
                        onSelectTab = { tab ->
                            when (tab) {
                                EditorTab.CROP -> {
                                    if (state.isMasking) viewModel.stopMasking()
                                    viewModel.startCrop()
                                }
                                EditorTab.MASK -> {
                                    if (state.isCropping) viewModel.cancelCrop()
                                    viewModel.startMasking()
                                }
                                else -> {
                                    if (state.isCropping) viewModel.cancelCrop()
                                    if (state.isMasking) viewModel.stopMasking()
                                    activeTab = tab
                                }
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
internal fun SectionCard(
    title: String,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.background)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (trailing != null) {
                trailing()
            }
        }
        content()
    }
}

@Composable
private fun ToolbarIconButton(
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    icon: @Composable (Color) -> Unit
) {
    val fg = if (enabled) MaterialTheme.colorScheme.onSurface
    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
    Box(
        modifier = modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        icon(fg)
    }
}

@Composable
private fun HomeEmptyState(
    state: MainUiState,
    onPickPhoto: () -> Unit,
    onSelectEngine: (EngineId) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Hero picker card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
                .clip(RoundedCornerShape(18.dp))
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
                .clickable(enabled = !state.isBusy, onClick = onPickPhoto),
            contentAlignment = Alignment.Center
        ) {
            CheckerboardBackground(modifier = Modifier.fillMaxSize())
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.55f))
            )
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(24.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f), RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    ImageGlyphIcon(
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp)
                    )
                }
                Text(
                    text = "Open a photo",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "On-device cutout · PNG, JPG, WebP up to 4K",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = onPickPhoto,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    Text("Choose photo")
                }
            }
        }

        if (state.errorMessage != null) {
            StatusStrip(text = state.errorMessage, isError = true)
        }

        SectionCard(title = "Engines") {
            EngineGrid(
                selectedEngine = state.selectedEngine,
                availableEngines = state.availableEngines,
                enabled = !state.isBusy,
                onSelectEngine = onSelectEngine
            )
        }
    }
}

@Composable
private fun EngineGrid(
    selectedEngine: EngineId,
    availableEngines: Set<EngineId>,
    enabled: Boolean,
    onSelectEngine: (EngineId) -> Unit
) {
    val rows = EngineId.entries.chunked(2)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in rows) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for (id in row) {
                    val ready = id in availableEngines
                    val selected = id == selectedEngine && ready
                    val shape = RoundedCornerShape(12.dp)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(shape)
                            .background(
                                if (selected) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                            )
                            .border(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outline,
                                shape = shape
                            )
                            .clickable(enabled = ready && enabled) { onSelectEngine(id) }
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (ready) ReadyGreen else MissingAmber)
                            )
                            Text(
                                text = id.displayName,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (ready) MaterialTheme.colorScheme.onSurface
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = if (ready) id.roleLabel() else "model missing",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ModelsPanel(
    state: MainUiState,
    onSelectEngine: (EngineId) -> Unit,
    onRemoveBg: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        EngineGrid(
            selectedEngine = state.selectedEngine,
            availableEngines = state.availableEngines,
            enabled = !state.isBusy,
            onSelectEngine = onSelectEngine
        )
        Button(
            onClick = onRemoveBg,
            enabled = !state.isBusy && state.selectedEngine in state.availableEngines,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
        ) {
            Text(
                text = "Remove background · ${state.selectedEngine.displayName}",
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}

@Composable
private fun RefinePanel(
    state: MainUiState,
    onFeatherChange: (Int) -> Unit,
    onExpandChange: (Int) -> Unit,
    onSmoothnessChange: (Int) -> Unit,
    onReset: () -> Unit
) {
    val hasMask = state.lastMask != null
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (hasMask) "Edge refinement" else "Run a model first to refine edges",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (hasMask && (state.featherPx != 0 || state.expandPx != 0 || state.smoothnessPct != 0)) {
                TextButton(onClick = onReset) {
                    Text("Reset", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        ProSlider(
            label = "Feather",
            value = state.featherPx,
            valueRange = 0..10,
            unitSuffix = " px",
            enabled = hasMask && !state.isBusy,
            onValueChange = onFeatherChange
        )
        ProSlider(
            label = "Expand / Contract",
            value = state.expandPx,
            valueRange = -10..10,
            unitSuffix = " px",
            enabled = hasMask && !state.isBusy,
            onValueChange = onExpandChange
        )
        ProSlider(
            label = "Smoothness",
            value = state.smoothnessPct,
            valueRange = 0..100,
            unitSuffix = "%",
            enabled = hasMask && !state.isBusy,
            onValueChange = onSmoothnessChange
        )
    }
}

@Composable
private fun MaskBrushPanel(
    state: MainUiState,
    onSelectErase: (Boolean) -> Unit,
    onBrushSizeChange: (Int) -> Unit,
    onToggleOverlay: () -> Unit,
    onDone: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SelectableChip(
                label = "Erase",
                selected = state.brushEraseMode,
                onClick = { onSelectErase(true) },
                modifier = Modifier.weight(1f)
            )
            SelectableChip(
                label = "Restore",
                selected = !state.brushEraseMode,
                onClick = { onSelectErase(false) },
                modifier = Modifier.weight(1f)
            )
            SelectableChip(
                label = if (state.showRedMaskOverlay) "Red ON" else "Red OFF",
                selected = state.showRedMaskOverlay,
                onClick = onToggleOverlay,
                modifier = Modifier.weight(1f)
            )
        }
        ProSlider(
            label = "Brush size",
            value = state.brushSizePx,
            valueRange = 8..120,
            unitSuffix = " px",
            enabled = !state.isBusy,
            onValueChange = onBrushSizeChange
        )
        Button(
            onClick = onDone,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
        ) {
            Text("Done masking")
        }
    }
}

@Composable
private fun ComparePanel(
    state: MainUiState,
    onToggleEngine: (EngineId) -> Unit,
    onSelectVariations: (Int) -> Unit,
    onCompareAll: () -> Unit
) {
    val selectedCount = state.compareSelection.count { it in state.availableEngines }
    val perModel = state.compareVariationsPerModel.coerceIn(1, 4)
    val totalCards = selectedCount * perModel
    val rows = EngineId.entries.chunked(2)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Select 1 to 4 models to compare",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "$selectedCount selected",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (row in rows) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (id in row) {
                        val ready = id in state.availableEngines
                        val selected = ready && id in state.compareSelection
                        val shape = RoundedCornerShape(12.dp)
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(shape)
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                )
                                .border(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outline,
                                    shape = shape
                                )
                                .clickable(enabled = ready && !state.isBusy) { onToggleEngine(id) }
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (ready) ReadyGreen else MissingAmber)
                            )
                            Text(
                                text = id.displayName,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (ready) MaterialTheme.colorScheme.onSurface
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (selected) {
                                CheckCircleIcon(
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Per model",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            listOf(1, 2, 3, 4).forEach { count ->
                SelectableChip(
                    label = "${count}×",
                    selected = perModel == count,
                    onClick = { onSelectVariations(count) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
        Button(
            onClick = onCompareAll,
            enabled = !state.isBusy && selectedCount > 0,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
        ) {
            Text(
                text = "Generate $totalCards cutout${if (totalCards > 1) "s" else ""} ($selectedCount × $perModel)"
            )
        }
    }
}

@Composable
private fun ExportPanel(
    state: MainUiState,
    srcWidth: Int,
    srcHeight: Int,
    onSelectFormat: (ExportFormat) -> Unit,
    onSelectResolution: (ExportResolution) -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit
) {
    val (outW, outH) = Exporter.computeOutputDimensions(srcWidth, srcHeight, state.exportResolution)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Format",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "${outW}×${outH} px · ${if (state.exportFormat.supportsAlpha) "Transparent" else "White bg"}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ExportFormat.entries.forEach { fmt ->
                SelectableChip(
                    label = fmt.label,
                    selected = state.exportFormat == fmt,
                    onClick = { onSelectFormat(fmt) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ExportResolution.entries.forEach { res ->
                SelectableChip(
                    label = res.label,
                    selected = state.exportResolution == res,
                    onClick = { onSelectResolution(res) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onShare,
                enabled = !state.isBusy,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
            ) {
                Text("Share")
            }
            Button(
                onClick = onSave,
                enabled = !state.isBusy,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1.4f)
                    .height(44.dp)
            ) {
                Text("Save ${state.exportFormat.label}")
            }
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
            .padding(vertical = 7.dp),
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
private fun EditorTabBar(
    activeTab: EditorTab,
    enabled: Boolean,
    onSelectTab: (EditorTab) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.background)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        EditorTab.entries.forEach { tab ->
            val selected = tab == activeTab
            val tint = if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                        else Color.Transparent
                    )
                    .clickable(enabled = enabled) { onSelectTab(tab) }
                    .padding(vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                val iconMod = Modifier.size(18.dp)
                when (tab) {
                    EditorTab.MODELS -> ModelsIcon(tint, iconMod)
                    EditorTab.REFINE -> RefineIcon(tint, iconMod)
                    EditorTab.MASK -> BrushIcon(tint, iconMod)
                    EditorTab.CROP -> CropIcon(tint, iconMod)
                    EditorTab.COMPARE -> CompareIcon(tint, iconMod)
                    EditorTab.EXPORT -> ExportIcon(tint, iconMod)
                }
                Text(
                    text = tab.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = tint,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun ArtboardLoadingOverlay(state: MainUiState) {
    var elapsedMs by remember(state.processingStartedMs) { mutableLongStateOf(0L) }
    LaunchedEffect(state.processingStartedMs, state.isBusy, state.isDownloadingModel) {
        while (state.isBusy || state.isDownloadingModel) {
            elapsedMs = (SystemClock.elapsedRealtime() - state.processingStartedMs).coerceAtLeast(0L)
            delay(100L)
        }
    }
    val remainingMs = (state.estimatedTotalMs - elapsedMs).coerceAtLeast(0L)
    val timerLabel = if (state.isDownloadingModel) {
        state.downloadProgressPct?.let { "$it%" } ?: "Downloading..."
    } else if (remainingMs > 0L) {
        String.format(Locale.US, "%.1fs · ~%.1fs left", elapsedMs / 1000f, remainingMs / 1000f)
    } else {
        String.format(Locale.US, "%.1fs · finishing", elapsedMs / 1000f)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.42f)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xE614171F))
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                .padding(horizontal = 22.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                strokeWidth = 3.dp,
                modifier = Modifier.size(30.dp)
            )
            Text(
                text = state.statusText ?: "Processing...",
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = timerLabel,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.78f)
            )
        }
    }
}

@Composable
private fun ProcessingBanner(state: MainUiState) {
    var elapsedMs by remember(state.processingStartedMs) { mutableLongStateOf(0L) }
    LaunchedEffect(state.processingStartedMs, state.isBusy) {
        while (state.isBusy) {
            elapsedMs = (SystemClock.elapsedRealtime() - state.processingStartedMs).coerceAtLeast(0L)
            delay(100L)
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        CircularProgressIndicator(
            color = MaterialTheme.colorScheme.primary,
            strokeWidth = 2.5.dp,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = state.statusText ?: "Processing...",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = String.format(Locale.US, "%.1fs", elapsedMs / 1000f),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SavedSuccessBanner(
    path: String,
    onHome: () -> Unit,
    onNewPhoto: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(ReadyGreen.copy(alpha = 0.12f))
            .border(1.dp, ReadyGreen.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CheckCircleIcon(color = ReadyGreen, modifier = Modifier.size(18.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Saved successfully",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = path,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(onClick = onDismiss) {
                Text("OK", style = MaterialTheme.typography.labelMedium)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onHome,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
            ) {
                Text("Home", style = MaterialTheme.typography.labelMedium)
            }
            Button(
                onClick = onNewPhoto,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
            ) {
                Text("New photo", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun StatusStrip(
    text: String,
    isError: Boolean,
    modifier: Modifier = Modifier
) {
    val bg = if (isError) MaterialTheme.colorScheme.error.copy(alpha = 0.14f)
    else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
    val borderColor = if (isError) MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
    else MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        )
    }
}
