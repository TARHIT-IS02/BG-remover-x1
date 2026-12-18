package com.cutoutlab.app.vm

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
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

enum class CompareItemStatus {
    QUEUED,
    RUNNING,
    DONE,
    ERROR
}

data class CompareResult(
    val engineId: EngineId,
    val label: String,
    val bitmap: Bitmap?,
    val maskResult: MaskResult?,
    val error: String?,
    val status: CompareItemStatus = CompareItemStatus.QUEUED,
    val startedAtMs: Long = 0L,
    val estimatedTotalMs: Long = 2200L,
    val progressText: String = "Queued",
    val variationIndex: Int = 0,
    val variationLabel: String = ""
)

private data class EditorSnapshot(
    val sourceBitmap: Bitmap,
    val lastMask: MaskResult?,
    val lastEngineId: EngineId?,
    val featherPx: Int,
    val expandPx: Int,
    val smoothnessPct: Int
)

data class MainUiState(
    val sourceBitmap: Bitmap? = null,
    val resultBitmap: Bitmap? = null,
    val lastMask: MaskResult? = null,
    val lastEngineId: EngineId? = null,
    val selectedEngine: EngineId = EngineId.ML_KIT,
    val availableEngines: Set<EngineId> = setOf(EngineId.ML_KIT),
    val featherPx: Int = 0,
    val expandPx: Int = 0,
    val smoothnessPct: Int = 0,
    val isCropping: Boolean = false,
    val exportFormat: ExportFormat = ExportFormat.PNG,
    val exportResolution: ExportResolution = ExportResolution.ORIGINAL,
    val isBusy: Boolean = false,
    val statusText: String? = null,
    val processingStartedMs: Long = 0L,
    val estimatedTotalMs: Long = 2500L,
    val isDownloadingModel: Boolean = false,
    val downloadProgressPct: Int? = null,
    val errorMessage: String? = null,
    val infoMessage: String? = null,
    val lastSavedPath: String? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val isMasking: Boolean = false,
    val brushEraseMode: Boolean = true,
    val brushSizePx: Int = 36,
    val showRedMaskOverlay: Boolean = true,
    val maskOverlayBitmap: Bitmap? = null,
    val compareSelection: Set<EngineId> = setOf(EngineId.ML_KIT),
    val compareVariationsPerModel: Int = 4,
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
                        if (pct != null && pct > 0) "Downloading ML Kit ($pct%)" else "Downloading ML Kit model"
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
    private val undoStack = ArrayDeque<EditorSnapshot>()
    private val redoStack = ArrayDeque<EditorSnapshot>()
    private var workingMaskBytes: ByteArray? = null
    private var workingMaskW: Int = 0
    private var workingMaskH: Int = 0

    init {
        refreshAvailability()
    }

    private fun estimateMsFor(id: EngineId): Long = when (id) {
        EngineId.ML_KIT -> 1800L
        EngineId.U2NETP -> 1200L
        EngineId.MODNET -> 2200L
        EngineId.EDGESAM -> 5500L
    }

    private fun captureCurrentSnapshot(): EditorSnapshot? {
        val s = _uiState.value
        val src = s.sourceBitmap ?: return null
        return EditorSnapshot(
            sourceBitmap = src,
            lastMask = s.lastMask,
            lastEngineId = s.lastEngineId,
            featherPx = s.featherPx,
            expandPx = s.expandPx,
            smoothnessPct = s.smoothnessPct
        )
    }

    private fun pushUndo() {
        val snap = captureCurrentSnapshot() ?: return
        undoStack.addLast(snap)
        while (undoStack.size > 12) {
            undoStack.removeFirst()
        }
        redoStack.clear()
        updateHistoryFlags()
    }

    private fun updateHistoryFlags() {
        _uiState.update {
            it.copy(
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
        }
    }

    fun undo() {
        if (_uiState.value.isBusy || undoStack.isEmpty()) return
        captureCurrentSnapshot()?.let { redoStack.addLast(it) }
        val prev = undoStack.removeLast()
        restoreSnapshot(prev)
    }

    fun redo() {
        if (_uiState.value.isBusy || redoStack.isEmpty()) return
        captureCurrentSnapshot()?.let { undoStack.addLast(it) }
        val next = redoStack.removeLast()
        restoreSnapshot(next)
    }

    private fun restoreSnapshot(snap: EditorSnapshot) {
        viewModelScope.launch {
            val cutout = snap.lastMask?.let { m ->
                withContext(Dispatchers.Default) {
                    MaskOps.applyAlphaMask(
                        snap.sourceBitmap,
                        m.alphaMask,
                        featherPx = snap.featherPx,
                        expandPx = snap.expandPx,
                        smoothnessPct = snap.smoothnessPct
                    )
                }
            }
            _uiState.update {
                it.copy(
                    sourceBitmap = snap.sourceBitmap,
                    lastMask = snap.lastMask,
                    lastEngineId = snap.lastEngineId,
                    resultBitmap = cutout,
                    featherPx = snap.featherPx,
                    expandPx = snap.expandPx,
                    smoothnessPct = snap.smoothnessPct,
                    isCropping = false,
                    errorMessage = null,
                    infoMessage = null,
                    lastSavedPath = null,
                    canUndo = undoStack.isNotEmpty(),
                    canRedo = redoStack.isNotEmpty()
                )
            }
        }
    }

    fun goHome() {
        activeJob?.cancel()
        closeAllEngines()
        undoStack.clear()
        redoStack.clear()
        _uiState.update {
            it.copy(
                sourceBitmap = null,
                resultBitmap = null,
                lastMask = null,
                lastEngineId = null,
                featherPx = 0,
                expandPx = 0,
                smoothnessPct = 0,
                isCropping = false,
                isMasking = false,
                maskOverlayBitmap = null,
                isBusy = false,
                isDownloadingModel = false,
                downloadProgressPct = null,
                statusText = null,
                errorMessage = null,
                infoMessage = null,
                lastSavedPath = null,
                canUndo = false,
                canRedo = false,
                compareResults = emptyList(),
                showCompareGrid = false,
                fullscreenCompareItem = null
            )
        }
    }

    fun dismissSavedBanner() {
        _uiState.update { it.copy(lastSavedPath = null) }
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
                val nextCompare = state.compareSelection.intersect(available).ifEmpty { available }
                state.copy(
                    availableEngines = available,
                    selectedEngine = nextSelected,
                    compareSelection = nextCompare
                )
            }
        }
    }

    fun selectImage(uri: Uri) {
        activeJob?.cancel()
        undoStack.clear()
        redoStack.clear()
        activeJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    isCropping = false,
                    statusText = "Opening image",
                    processingStartedMs = SystemClock.elapsedRealtime(),
                    estimatedTotalMs = 600L,
                    errorMessage = null,
                    infoMessage = null,
                    lastSavedPath = null,
                    resultBitmap = null,
                    lastMask = null,
                    lastEngineId = null,
                    featherPx = 0,
                    expandPx = 0,
                    smoothnessPct = 0,
                    canUndo = false,
                    canRedo = false,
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
                infoMessage = null,
                lastSavedPath = null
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

        pushUndo()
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
                        MaskOps.applyAlphaMask(
                            cSrc,
                            cMask.alphaMask,
                            featherPx = state.featherPx,
                            expandPx = state.expandPx,
                            smoothnessPct = state.smoothnessPct
                        )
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
        _uiState.update { it.copy(exportFormat = format, infoMessage = null, lastSavedPath = null) }
    }

    fun selectExportResolution(resolution: ExportResolution) {
        _uiState.update { it.copy(exportResolution = resolution, infoMessage = null, lastSavedPath = null) }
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
                infoMessage = null,
                lastSavedPath = null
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

        pushUndo()
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    isCropping = false,
                    statusText = "Removing background · ${targetId.displayName}",
                    processingStartedMs = SystemClock.elapsedRealtime(),
                    estimatedTotalMs = estimateMsFor(targetId),
                    errorMessage = null,
                    infoMessage = null,
                    lastSavedPath = null,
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
                val s = _uiState.value
                val cutout = withContext(Dispatchers.Default) {
                    MaskOps.applyAlphaMask(
                        src,
                        mask.alphaMask,
                        featherPx = s.featherPx,
                        expandPx = s.expandPx,
                        smoothnessPct = s.smoothnessPct
                    )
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
        val clamped = radiusPx.coerceIn(0, 10)
        if (clamped == _uiState.value.featherPx) return
        _uiState.update { it.copy(featherPx = clamped, lastSavedPath = null) }
        reapplyRefinement()
    }

    fun setExpandPx(expandPx: Int) {
        val clamped = expandPx.coerceIn(-10, 10)
        if (clamped == _uiState.value.expandPx) return
        _uiState.update { it.copy(expandPx = clamped, lastSavedPath = null) }
        reapplyRefinement()
    }

    fun setSmoothnessPct(pct: Int) {
        val clamped = pct.coerceIn(0, 100)
        if (clamped == _uiState.value.smoothnessPct) return
        _uiState.update { it.copy(smoothnessPct = clamped, lastSavedPath = null) }
        reapplyRefinement()
    }

    fun resetRefinement() {
        _uiState.update { it.copy(featherPx = 0, expandPx = 0, smoothnessPct = 0, lastSavedPath = null) }
        reapplyRefinement()
    }

    private fun reapplyRefinement() {
        val s = _uiState.value
        val src = s.sourceBitmap ?: return
        val mask = s.lastMask ?: return
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            try {
                val recomposited = withContext(Dispatchers.Default) {
                    MaskOps.applyAlphaMask(
                        src = src,
                        alphaMask = mask.alphaMask,
                        featherPx = s.featherPx,
                        expandPx = s.expandPx,
                        smoothnessPct = s.smoothnessPct
                    )
                }
                _uiState.update { it.copy(resultBitmap = recomposited) }
            } catch (_: OutOfMemoryError) {
                _uiState.update { it.copy(errorMessage = "Out of memory while refining mask.") }
            }
        }
    }

    fun setCompareVariations(count: Int) {
        if (_uiState.value.isBusy) return
        _uiState.update { it.copy(compareVariationsPerModel = count.coerceIn(1, 4)) }
    }

    fun startMasking() {
        val s = _uiState.value
        val src = s.sourceBitmap ?: return
        if (s.isBusy) return
        viewModelScope.launch {
            val overlay = withContext(Dispatchers.Default) {
                buildRedOverlay(s.lastMask?.alphaMask, src.width, src.height)
            }
            _uiState.update {
                it.copy(
                    isMasking = true,
                    isCropping = false,
                    showCompareGrid = false,
                    fullscreenCompareItem = null,
                    maskOverlayBitmap = overlay,
                    errorMessage = null
                )
            }
        }
    }

    fun stopMasking() {
        _uiState.update { it.copy(isMasking = false) }
    }

    fun setBrushEraseMode(erase: Boolean) {
        _uiState.update { it.copy(brushEraseMode = erase) }
    }

    fun setBrushSizePx(sizePx: Int) {
        _uiState.update { it.copy(brushSizePx = sizePx.coerceIn(8, 120)) }
    }

    fun toggleRedMaskOverlay() {
        _uiState.update { it.copy(showRedMaskOverlay = !it.showRedMaskOverlay) }
    }

    fun beginMaskStroke() {
        val s = _uiState.value
        val src = s.sourceBitmap ?: return
        pushUndo()
        val existing = s.lastMask
        if (existing != null && existing.width == src.width && existing.height == src.height) {
            workingMaskBytes = existing.alphaMask.copyOf()
        } else {
            workingMaskBytes = ByteArray(src.width * src.height) { 255.toByte() }
        }
        workingMaskW = src.width
        workingMaskH = src.height
    }

    fun paintMaskStrokeAt(normX: Float, normY: Float) {
        val buf = workingMaskBytes ?: return
        val w = workingMaskW
        val h = workingMaskH
        if (w <= 0 || h <= 0) return

        val s = _uiState.value
        val cx = (normX.coerceIn(0f, 1f) * (w - 1)).toInt()
        val cy = (normY.coerceIn(0f, 1f) * (h - 1)).toInt()
        val r = s.brushSizePx.coerceIn(6, 120)
        val rSq = r * r
        val targetVal = if (s.brushEraseMode) 0f else 255f

        val x0 = (cx - r).coerceAtLeast(0)
        val x1 = (cx + r).coerceAtMost(w - 1)
        val y0 = (cy - r).coerceAtLeast(0)
        val y1 = (cy + r).coerceAtMost(h - 1)

        for (y in y0..y1) {
            val dy = y - cy
            val dySq = dy * dy
            val rowOff = y * w
            for (x in x0..x1) {
                val dx = x - cx
                val distSq = dx * dx + dySq
                if (distSq <= rSq) {
                    val norm = kotlin.math.sqrt(distSq.toFloat()) / r.toFloat()
                    // Soft brush falloff near the rim for hair-friendly blending.
                    val strength = if (norm < 0.65f) 1f else (1f - (norm - 0.65f) / 0.35f).coerceIn(0f, 1f)
                    val cur = (buf[rowOff + x].toInt() and 0xFF).toFloat()
                    val blended = (cur + (targetVal - cur) * strength).toInt().coerceIn(0, 255)
                    buf[rowOff + x] = blended.toByte()
                }
            }
        }
    }

    fun endMaskStroke() {
        val buf = workingMaskBytes ?: return
        val w = workingMaskW
        val h = workingMaskH
        workingMaskBytes = null
        val s = _uiState.value
        val src = s.sourceBitmap ?: return
        val updatedMask = (s.lastMask ?: MaskResult(buf, w, h, 0L, 0L)).copy(
            alphaMask = buf,
            width = w,
            height = h
        )
        viewModelScope.launch {
            val (cutout, overlay) = withContext(Dispatchers.Default) {
                val bmp = MaskOps.applyAlphaMask(
                    src = src,
                    alphaMask = updatedMask.alphaMask,
                    featherPx = s.featherPx,
                    expandPx = s.expandPx,
                    smoothnessPct = s.smoothnessPct
                )
                val ov = buildRedOverlay(updatedMask.alphaMask, w, h)
                bmp to ov
            }
            _uiState.update {
                it.copy(
                    lastMask = updatedMask,
                    resultBitmap = cutout,
                    maskOverlayBitmap = overlay,
                    lastSavedPath = null
                )
            }
        }
    }

    private fun buildRedOverlay(alpha: ByteArray?, w: Int, h: Int): Bitmap? {
        if (alpha == null || w <= 0 || h <= 0 || alpha.size < w * h) return null
        val pixels = IntArray(w * h)
        val redMaskBase = 0x00EF4444
        for (i in 0 until w * h) {
            val fg = alpha[i].toInt() and 0xFF
            val bgRatio = 255 - fg
            // Semi-transparent red highlight proportional to removed area
            val a = ((bgRatio * 145) / 255).coerceIn(0, 150)
            pixels[i] = (a shl 24) or redMaskBase
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    fun toggleCompareEngine(id: EngineId) {
        if (_uiState.value.isBusy) return
        if (id !in _uiState.value.availableEngines) return
        _uiState.update { state ->
            val current = state.compareSelection.toMutableSet()
            if (id in current) {
                if (current.size > 1) current.remove(id)
            } else {
                current.add(id)
            }
            state.copy(compareSelection = current)
        }
    }

    fun compareAll() {
        val src = _uiState.value.sourceBitmap ?: return
        val selectedList = EngineId.entries.filter {
            it in _uiState.value.availableEngines && it in _uiState.value.compareSelection
        }.ifEmpty {
            EngineId.entries.filter { it in _uiState.value.availableEngines }
        }
        if (selectedList.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "No available models to compare.") }
            return
        }

        val perModel = _uiState.value.compareVariationsPerModel.coerceIn(1, 4)
        // Distinct edge-refinement profiles so every variation is genuinely useful for fine hair & glow effects.
        val presets = listOf(
            Triple("Raw", Triple(0, 0, 0), "Full raw mask"),
            Triple("Soft Hair", Triple(2, 0, 35), "Soft hair & glow"),
            Triple("Tight Edge", Triple(1, -1, 50), "Tight clean edge"),
            Triple("Crisp Halo", Triple(3, 1, 25), "Preserve halo")
        ).take(perModel)

        val initialCards = mutableListOf<CompareResult>()
        for (id in selectedList) {
            for ((vIdx, preset) in presets.withIndex()) {
                initialCards.add(
                    CompareResult(
                        engineId = id,
                        label = "${id.displayName} · ${preset.first}",
                        bitmap = null,
                        maskResult = null,
                        error = null,
                        status = CompareItemStatus.QUEUED,
                        startedAtMs = 0L,
                        estimatedTotalMs = if (vIdx == 0) estimateMsFor(id) else 450L,
                        progressText = "Queued · ${preset.third}",
                        variationIndex = vIdx,
                        variationLabel = preset.first
                    )
                )
            }
        }

        val totalEstMs = selectedList.sumOf { estimateMsFor(it) + (perModel - 1) * 450L }
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            closeAllEngines()
            _uiState.update {
                it.copy(
                    isBusy = true,
                    isCropping = false,
                    isMasking = false,
                    showCompareGrid = true,
                    fullscreenCompareItem = null,
                    compareResults = initialCards.toList(),
                    errorMessage = null,
                    infoMessage = null,
                    lastSavedPath = null,
                    processingStartedMs = SystemClock.elapsedRealtime(),
                    estimatedTotalMs = totalEstMs,
                    statusText = "Generating ${initialCards.size} cutout${if (initialCards.size > 1) "s" else ""}"
                )
            }

            val items = initialCards.toMutableList()
            var cardCursor = 0

            for (id in selectedList) {
                val baseStart = SystemClock.elapsedRealtime()
                items[cardCursor] = items[cardCursor].copy(
                    status = CompareItemStatus.RUNNING,
                    startedAtMs = baseStart,
                    progressText = "Analyzing subject (100%)..."
                )
                _uiState.update {
                    it.copy(
                        compareResults = items.toList(),
                        statusText = "Running ${id.displayName} · ${cardCursor + 1}/${items.size}"
                    )
                }

                val engine = engines.getValue(id)
                val baseMask: MaskResult? = try {
                    activeEngineId = id
                    engine.segment(src)
                } catch (e: OutOfMemoryError) {
                    for (v in 0 until perModel) {
                        items[cardCursor + v] = items[cardCursor + v].copy(
                            status = CompareItemStatus.ERROR,
                            error = "Out of memory",
                            progressText = "Failed"
                        )
                    }
                    _uiState.update { it.copy(compareResults = items.toList()) }
                    null
                } catch (e: Exception) {
                    for (v in 0 until perModel) {
                        items[cardCursor + v] = items[cardCursor + v].copy(
                            status = CompareItemStatus.ERROR,
                            error = e.message ?: "Failed",
                            progressText = "Failed"
                        )
                    }
                    _uiState.update { it.copy(compareResults = items.toList()) }
                    null
                } finally {
                    engine.close()
                    activeEngineId = null
                }

                if (baseMask != null) {
                    for ((vIdx, preset) in presets.withIndex()) {
                        val slot = cardCursor + vIdx
                        val vStart = SystemClock.elapsedRealtime()
                        if (vIdx > 0) {
                            items[slot] = items[slot].copy(
                                status = CompareItemStatus.RUNNING,
                                startedAtMs = vStart,
                                progressText = "Refining · ${preset.first}"
                            )
                            _uiState.update { it.copy(compareResults = items.toList()) }
                        }
                        try {
                            val (fPx, ePx, sPct) = preset.second
                            val cutout = withContext(Dispatchers.Default) {
                                MaskOps.applyAlphaMask(
                                    src = src,
                                    alphaMask = baseMask.alphaMask,
                                    featherPx = fPx,
                                    expandPx = ePx,
                                    smoothnessPct = sPct
                                )
                            }
                            items[slot] = items[slot].copy(
                                bitmap = cutout,
                                maskResult = baseMask,
                                error = null,
                                status = CompareItemStatus.DONE,
                                progressText = "Done"
                            )
                        } catch (_: OutOfMemoryError) {
                            items[slot] = items[slot].copy(
                                status = CompareItemStatus.ERROR,
                                error = "Out of memory",
                                progressText = "Failed"
                            )
                        }
                        _uiState.update { it.copy(compareResults = items.toList()) }
                    }
                }
                cardCursor += perModel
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
        val target = overrideBitmap ?: state.resultBitmap ?: state.sourceBitmap ?: return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    statusText = "Saving ${state.exportFormat.label}",
                    processingStartedMs = SystemClock.elapsedRealtime(),
                    estimatedTotalMs = 900L,
                    errorMessage = null,
                    infoMessage = null
                )
            }
            try {
                val path = Exporter.saveToMediaStore(
                    context = appContext,
                    bitmap = target,
                    format = state.exportFormat,
                    resolution = state.exportResolution
                )
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        statusText = null,
                        lastSavedPath = path,
                        infoMessage = "Saved to $path"
                    )
                }
            } catch (_: OutOfMemoryError) {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        statusText = null,
                        errorMessage = "Out of memory at ${state.exportResolution.label} export."
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        statusText = null,
                        errorMessage = e.message ?: "Save failed."
                    )
                }
            }
        }
    }

    fun shareExport(overrideBitmap: Bitmap? = null, onIntentReady: (Intent) -> Unit) {
        val state = _uiState.value
        val target = overrideBitmap ?: state.resultBitmap ?: state.sourceBitmap ?: return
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
