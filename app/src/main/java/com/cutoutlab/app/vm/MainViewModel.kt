package com.cutoutlab.app.vm

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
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

    fun savePng(overrideBitmap: Bitmap? = null) {
        val target = overrideBitmap ?: _uiState.value.resultBitmap ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(errorMessage = null, infoMessage = null) }
            try {
                val path = Exporter.savePngToMediaStore(appContext, target)
                _uiState.update { it.copy(infoMessage = "Saved to $path") }
            } catch (e: Exception) {
                _uiState.update { it.copy(errorMessage = e.message ?: "Save failed.") }
            }
        }
    }

    fun sharePng(overrideBitmap: Bitmap? = null, onIntentReady: (Intent) -> Unit) {
        val target = overrideBitmap ?: _uiState.value.resultBitmap ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(errorMessage = null, infoMessage = null) }
            try {
                val intent = Exporter.createShareIntent(appContext, target)
                onIntentReady(intent)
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
