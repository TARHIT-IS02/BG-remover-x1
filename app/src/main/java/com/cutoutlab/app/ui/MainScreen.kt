package com.cutoutlab.app.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cutoutlab.app.seg.EngineId
import com.cutoutlab.app.vm.MainViewModel
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(viewModel: MainViewModel) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    var showingOriginal by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.selectImage(uri)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "CutOut Lab",
                        style = MaterialTheme.typography.titleMedium
                    )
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
                            .height(2.dp)
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                    )
                }
            } else {
                Spacer(modifier = Modifier.height(2.dp))
            }

            state.statusText?.let { status ->
                Text(
                    text = status,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            state.errorMessage?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            state.infoMessage?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            val src = state.sourceBitmap
            if (src == null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(420.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Button(
                        onClick = {
                            picker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Select image")
                    }
                }
            } else if (state.fullscreenCompareItem != null) {
                CompareFullscreenView(
                    item = state.fullscreenCompareItem!!,
                    onSave = { bmp -> viewModel.savePng(bmp) },
                    onShare = { bmp ->
                        viewModel.sharePng(bmp) { intent ->
                            context.startActivity(Intent.createChooser(intent, "Share PNG"))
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
                val shape = RoundedCornerShape(12.dp)
                val ratio = (src.width.toFloat() / src.height.toFloat()).coerceIn(0.6f, 1.8f)
                val activeBitmap = if (state.resultBitmap != null && !showingOriginal) {
                    state.resultBitmap!!
                } else {
                    src
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(ratio)
                        .clip(shape)
                        .border(1.dp, MaterialTheme.colorScheme.outline, shape)
                        .pointerInput(state.resultBitmap) {
                            if (state.resultBitmap != null) {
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
                    if (state.resultBitmap != null && !showingOriginal) {
                        CheckerboardBackground(modifier = Modifier.fillMaxSize())
                    }
                    Image(
                        bitmap = activeBitmap.asImageBitmap(),
                        contentDescription = if (showingOriginal) "Original image" else "Preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                if (state.resultBitmap != null && state.lastMask != null) {
                    val m = state.lastMask!!
                    Text(
                        text = "load ${m.loadMs} ms | infer ${m.inferenceMs} ms | ${m.width}x${m.height}  (hold image for original)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                EngineSelectorRow(
                    selectedEngine = state.selectedEngine,
                    availableEngines = state.availableEngines,
                    enabled = !state.isBusy,
                    onSelect = { viewModel.selectEngine(it) }
                )

                Button(
                    onClick = { viewModel.removeBackground() },
                    enabled = !state.isBusy && state.selectedEngine in state.availableEngines,
                    shape = shape,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Remove background")
                }

                if (state.resultBitmap != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Edge feather: ${state.featherPx} px",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Slider(
                            value = state.featherPx.toFloat(),
                            onValueChange = { viewModel.setFeatherPx(it.roundToInt()) },
                            valueRange = 0f..4f,
                            steps = 3
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { viewModel.savePng() },
                            enabled = !state.isBusy,
                            shape = shape,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Save PNG")
                        }
                        OutlinedButton(
                            onClick = {
                                viewModel.sharePng { intent ->
                                    context.startActivity(Intent.createChooser(intent, "Share PNG"))
                                }
                            },
                            enabled = !state.isBusy,
                            shape = shape,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Share")
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { viewModel.compareAll() },
                        enabled = !state.isBusy && state.availableEngines.isNotEmpty(),
                        shape = shape,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Compare all")
                    }
                    OutlinedButton(
                        onClick = {
                            picker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        enabled = !state.isBusy,
                        shape = shape,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Select image")
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun EngineSelectorRow(
    selectedEngine: EngineId,
    availableEngines: Set<EngineId>,
    enabled: Boolean,
    onSelect: (EngineId) -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .border(1.dp, MaterialTheme.colorScheme.outline, shape)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
    ) {
        EngineId.entries.forEachIndexed { index, id ->
            val isAvailable = id in availableEngines
            val isSelected = id == selectedEngine && isAvailable
            val bg = when {
                isSelected -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.surface
            }
            val fg = when {
                isSelected -> MaterialTheme.colorScheme.onPrimary
                !isAvailable -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                else -> MaterialTheme.colorScheme.onSurface
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(bg)
                    .clickable(enabled = enabled && isAvailable) { onSelect(id) }
                    .padding(vertical = 10.dp, horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = id.displayName,
                    style = MaterialTheme.typography.labelMedium,
                    color = fg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                if (!isAvailable) {
                    Text(
                        text = "model missing",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }

            if (index < EngineId.entries.lastIndex) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(1.dp)
                        .background(MaterialTheme.colorScheme.outline)
                )
            }
        }
    }
}
