package com.cutoutlab.app.vm

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cutoutlab.app.io.ExportFormat
import com.cutoutlab.app.io.ExportResolution
import com.cutoutlab.app.io.Exporter
import com.cutoutlab.app.io.ImageLoader
import com.cutoutlab.app.seg.EdgeSamEngine
import com.cutoutlab.app.seg.EngineId
import com.cutoutlab.app.seg.MaskOps
import com.cutoutlab.app.seg.MaskResult
import com.cutoutlab.app.seg.MlKitEngine
import com.cutoutlab.app.seg.ModNetEngine
import com.cutoutlab.app.seg.SegEngine
import com.cutoutlab.app.seg.U2NetPEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class CompareResult(
    val engineId: EngineId,
    val label: String,
    val bitmap: Bitmap?,
    val maskResult: MaskResult?,
    val error: String?
)

data class MainUiState(
    val sourceBitmap: Bitmap? = null,
    val resultBitmap: Bitmap? = null,
    val lastMask: MaskResult? = null,
    val lastEngineId: EngineId? = null,
    val selectedEngine: EngineId = EngineId.ML_KIT,
    val availableEngines: Set<EngineId> = setOf(EngineId.ML_KIT),
    val featherPx: Int = 0,
    val isCropping: Boolean = false,
    val exportFormat: ExportFormat = ExportFormat.PNG,
    val exportResolution: ExportResolution = ExportResolution.ORIGINAL,
    val isBusy: Boolean = false,
    val statusText: String? = null,
    val isDownloadingModel: Boolean = false,
    val downloadProgressPct: Int? = null,
    val errorMessage: String? = null,
    val infoMessage: String? = null,
    val compareResults: List<CompareResult> = emptyList(),
    val showCompareGrid: Boolean = false,
    val fullscreenCompareItem: CompareResult? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private val engines: Map<EngineId, SegEngine> = mapOf(
        EngineId.ML_KIT to MlKitEngine(appContext) { downloading, pct ->
            _uiState.update {
                it.copy(
                    isDownloadingModel = downloading,
                    downloadProgressPct = pct,
                    statusText = if (downloading) {
                        if (pct != null && pct > 0) "Downloading model ($pct%)" else "Downloading model"
                    } else {
                        it.statusText
                    }
                )
            }
        },
        EngineId.MODNET to ModNetEngine(appContext),
        EngineId.EDGESAM to EdgeSamEngine(appContext),
        EngineId.U2NETP to U2NetPEngine(appContext)
    )

    private var activeEngineId: EngineId? = null
    private var activeJob: Job? = null

    init {
        refreshAvailability()
    }

    private fun refreshAvailability() {
        viewModelScope.launch {
            val available = mutableSetOf<EngineId>()
            for ((id, engine) in engines) {
                if (engine.isAvailable()) {
                    available.add(id)
                }
            }
            _uiState.update { state ->
                val nextSelected = if (state.selectedEngine in available) {
                    state.selectedEngine
                } else {
                    available.firstOrNull() ?: EngineId.ML_KIT
                }
                state.copy(
                    availableEngines = available,
                    selectedEngine = nextSelected
                )
            }
        }
    }

    fun selectImage(uri: Uri) {
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    isCropping = false,
                    statusText = "Loading image",
                    errorMessage = null,
                    infoMessage = null,
                    resultBitmap = null,
                    lastMask = null,
                    lastEngineId = null,
                    compareResults = emptyList(),
                    showCompareGrid = false,
                    fullscreenCompareItem = null
                )
            }
            try {
                val bitmap = ImageLoader.loadNormalizedBitmap(appContext, uri)
                _uiState.update {
                    it.copy(
                        sourceBitmap = bitmap,
                        isBusy = false,
                        statusText = null
                    )
                }
            } catch (_: OutOfMemoryError) {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        statusText = null,
                        errorMessage = "Out of memory while decoding image."
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        statusText = null,
                        errorMessage = e.message ?: "Failed to load image."
                    )
                }
            }
        }
    }

    fun startCrop() {
        if (_uiState.value.sourceBitmap == null || _uiState.value.isBusy) return
        _uiState.update {
            it.copy(
                isCropping = true,
                showCompareGrid = false,
                fullscreenCompareItem = null,
                errorMessage = null,
                infoMessage = null
            )
        }
    }

    fun cancelCrop() {
        _uiState.update { it.copy(isCropping = false) }
    }

    fun applyCrop(normLeft: Float, normTop: Float, normRight: Float, normBottom: Float) {
        val state = _uiState.value
        val src = state.sourceBitmap ?: return
        val left = (normLeft.coerceIn(0f, 1f) * src.width).toInt().coerceIn(0, src.width - 1)
        val top = (normTop.coerceIn(0f, 1f) * src.height).toInt().coerceIn(0, src.height - 1)
        val right = (normRight.coerceIn(0f, 1f) * src.width).toInt().coerceIn(left + 1, src.width)
        val bottom = (normBottom.coerceIn(0f, 1f) * src.height).toInt().coerceIn(top + 1, src.height)
        val cropW = (right - left).coerceAtLeast(1)
        val cropH = (bottom - top).coerceAtLeast(1)

        if (cropW == src.width && cropH == src.height) {
            _uiState.update { it.copy(isCropping = false) }
            return
        }

        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            try {
                val (croppedSrc, croppedMask, croppedResult) = withContext(Dispatchers.Default) {
                    val cSrc = Bitmap.createBitmap(src, left, top, cropW, cropH)
                    val prevMask = state.lastMask
                    val cMask = if (prevMask != null && prevMask.width == src.width && prevMask.height == src.height) {
                        val outAlpha = ByteArray(cropW * cropH)
                        for (y in 0 until cropH) {
                            val srcOffset = (top + y) * src.width + left
                            val dstOffset = y * cropW
                            System.arraycopy(prevMask.alphaMask, srcOffset, outAlpha, dstOffset, cropW)
                        }
                        prevMask.copy(
                            alphaMask = outAlpha,
                            width = cropW,
                            height = cropH
                        )
                    } else {
                        null
                    }
                    val cResult = if (cMask != null) {
                        MaskOps.applyAlphaMask(cSrc, cMask.alphaMask, state.featherPx)
                    } else {
                        null
                    }
                    Triple(cSrc, cMask, cResult)
                }

                _uiState.update {
                    it.copy(
                        sourceBitmap = croppedSrc,
                        lastMask = croppedMask,
                        resultBitmap = croppedResult,
                        isCropping = false,
                        infoMessage = "Cropped to ${cropW}×${cropH} px"
                    )
                }
            } catch (_: OutOfMemoryError) {
                _uiState.update {
                    it.copy(
                        isCropping = false,
                        errorMessage = "Out of memory while cropping image."
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isCropping = false,
                        errorMessage = e.message ?: "Crop failed."
                    )
                }
            }
        }
    }

    fun selectExportFormat(format: ExportFormat) {
        _uiState.update { it.copy(exportFormat = format, infoMessage = null) }
    }

    fun selectExportResolution(resolution: ExportResolution) {
        _uiState.update { it.copy(exportResolution = resolution, infoMessage = null) }
    }

    fun selectEngine(id: EngineId) {
        if (_uiState.value.isBusy) return
        if (id !in _uiState.value.availableEngines) return
        if (activeEngineId != null && activeEngineId != id) {
            engines[activeEngineId]?.close()
            activeEngineId = null
        }
        _uiState.update {
            it.copy(
                selectedEngine = id,
                errorMessage = null,
                infoMessage = null
            )
        }
    }

    fun removeBackground() {
        val src = _uiState.value.sourceBitmap ?: return
        val targetId = _uiState.value.selectedEngine
        if (targetId !in _uiState.value.availableEngines) {
            _uiState.update { it.copy(errorMessage = "${targetId.displayName} model missing.") }
            return
        }

        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    isCropping = false,
                    statusText = "Running ${targetId.displayName}",
                    errorMessage = null,
                    infoMessage = null,
                    showCompareGrid = false,
                    fullscreenCompareItem = null
                )
            }
            try {
                if (activeEngineId != null && activeEngineId != targetId) {
                    engines[activeEngineId]?.close()
                }
                val engine = engines.getValue(targetId)
                activeEngineId = targetId
                val mask = engine.segment(src)
                val feather = _uiState.value.featherPx
                val cutout = withContext(Dispatchers.Default) {
                    MaskOps.applyAlphaMask(src, mask.alphaMask, feather)
                }
                _uiState.update {
                    it.copy(
                        resultBitmap = cutout,
                        lastMask = mask,
                        lastEngineId = targetId,
                        isBusy = false,
                        isDownloadingModel = false,
                        downloadProgressPct = null,
                        statusText = null
                    )
                }
            } catch (_: OutOfMemoryError) {
                closeAllEngines()
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        isDownloadingModel = false,
                        downloadProgressPct = null,
                        statusText = null,
                        errorMessage = "Out of memory during ${targetId.displayName} inference."
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        isDownloadingModel = false,
                        downloadProgressPct = null,
                        statusText = null,
                        errorMessage = e.message ?: "${targetId.displayName} inference failed."
                    )
                }
            }
        }
    }

    fun setFeatherPx(radiusPx: Int) {
        val clamped = radiusPx.coerceIn(0, 4)
        if (clamped == _uiState.value.featherPx) return
        _uiState.update { it.copy(featherPx = clamped) }

        val src = _uiState.value.sourceBitmap ?: return
        val mask = _uiState.value.lastMask ?: return
        viewModelScope.launch {
            try {
                val recomposited = withContext(Dispatchers.Default) {
                    MaskOps.applyAlphaMask(src, mask.alphaMask, clamped)
                }
                _uiState.update { it.copy(resultBitmap = recomposited) }
            } catch (_: OutOfMemoryError) {
                _uiState.update { it.copy(errorMessage = "Out of memory while feathering mask.") }
            }
        }
    }

    fun compareAll() {
        val src = _uiState.value.sourceBitmap ?: return
        val availableList = EngineId.entries.filter { it in _uiState.value.availableEngines }
        if (availableList.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "No available models to compare.") }
            return
        }

        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            closeAllEngines()
            _uiState.update {
                it.copy(
                    isBusy = true,
                    isCropping = false,
                    showCompareGrid = true,
                    fullscreenCompareItem = null,
                    compareResults = emptyList(),
                    errorMessage = null,
                    infoMessage = null,
                    statusText = "Comparing models"
                )
            }
            val collected = mutableListOf<CompareResult>()
            val feather = _uiState.value.featherPx

            for (id in EngineId.entries) {
                if (id !in _uiState.value.availableEngines) {
                    collected.add(
                        CompareResult(
                            engineId = id,
                            label = id.displayName,
                            bitmap = null,
                            maskResult = null,
                            error = "model missing"
                        )
                    )
                    _uiState.update { it.copy(compareResults = collected.toList()) }
                    continue
                }
                _uiState.update { it.copy(statusText = "Comparing: ${id.displayName}") }
                val engine = engines.getValue(id)
                try {
                    activeEngineId = id
                    val mask = engine.segment(src)
                    val cutout = withContext(Dispatchers.Default) {
                        MaskOps.applyAlphaMask(src, mask.alphaMask, feather)
                    }
                    collected.add(
                        CompareResult(
                            engineId = id,
                            label = id.displayName,
                            bitmap = cutout,
                            maskResult = mask,
                            error = null
                        )
                    )
                } catch (_: OutOfMemoryError) {
                    collected.add(
                        CompareResult(
                            engineId = id,
                            label = id.displayName,
                            bitmap = null,
                            maskResult = null,
                            error = "out of memory"
                        )
                    )
                } catch (e: Exception) {
                    collected.add(
                        CompareResult(
                            engineId = id,
                            label = id.displayName,
                            bitmap = null,
                            maskResult = null,
                            error = e.message ?: "failed"
                        )
                    )
                } finally {
                    engine.close()
                    activeEngineId = null
                }
                _uiState.update { it.copy(compareResults = collected.toList()) }
            }

            _uiState.update {
                it.copy(
                    isBusy = false,
                    isDownloadingModel = false,
                    downloadProgressPct = null,
                    statusText = null
                )
            }
        }
    }

    fun closeCompareGrid() {
        _uiState.update {
            it.copy(
                showCompareGrid = false,
                fullscreenCompareItem = null
            )
        }
    }

    fun openCompareItem(item: CompareResult) {
        if (item.bitmap != null) {
            _uiState.update { it.copy(fullscreenCompareItem = item) }
        }
    }

    fun closeCompareFullscreen() {
        _uiState.update { it.copy(fullscreenCompareItem = null) }
    }

    fun saveExport(overrideBitmap: Bitmap? = null) {
        val state = _uiState.value
        val target = overrideBitmap ?: state.resultBitmap ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(errorMessage = null, infoMessage = null) }
            try {
                val path = Exporter.saveToMediaStore(
                    context = appContext,
                    bitmap = target,
                    format = state.exportFormat,
                    resolution = state.exportResolution
                )
                _uiState.update { it.copy(infoMessage = "Saved $path") }
            } catch (_: OutOfMemoryError) {
                _uiState.update { it.copy(errorMessage = "Out of memory at ${state.exportResolution.label} export.") }
            } catch (e: Exception) {
                _uiState.update { it.copy(errorMessage = e.message ?: "Save failed.") }
            }
        }
    }

    fun shareExport(overrideBitmap: Bitmap? = null, onIntentReady: (Intent) -> Unit) {
        val state = _uiState.value
        val target = overrideBitmap ?: state.resultBitmap ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(errorMessage = null, infoMessage = null) }
            try {
                val intent = Exporter.createShareIntent(
                    context = appContext,
                    bitmap = target,
                    format = state.exportFormat,
                    resolution = state.exportResolution
                )
                onIntentReady(intent)
            } catch (_: OutOfMemoryError) {
                _uiState.update { it.copy(errorMessage = "Out of memory while preparing share file.") }
            } catch (e: Exception) {
                _uiState.update { it.copy(errorMessage = e.message ?: "Share failed.") }
            }
        }
    }

    private fun closeAllEngines() {
        for (engine in engines.values) {
            engine.close()
        }
        activeEngineId = null
    }

    override fun onCleared() {
        activeJob?.cancel()
        closeAllEngines()
        super.onCleared()
    }
}
