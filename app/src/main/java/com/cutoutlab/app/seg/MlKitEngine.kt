package com.cutoutlab.app.seg

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import com.google.android.gms.common.moduleinstall.InstallStatusListener
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenter
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class MlKitEngine(
    private val context: Context,
    private val onDownloadStateChanged: (Boolean, Int?) -> Unit = { _, _ -> }
) : SegEngine {

    override val name: String = EngineId.ML_KIT.displayName

    private var segmenter: SubjectSegmenter? = null
    private var lastLoadMs: Long = 0L

    override suspend fun isAvailable(): Boolean = true

    override suspend fun load() {
        if (segmenter != null) return
        val start = SystemClock.elapsedRealtime()
        withContext(Dispatchers.Default) {
            val options = SubjectSegmenterOptions.Builder()
                .enableForegroundConfidenceMask()
                .build()
            val client = SubjectSegmentation.getClient(options)
            ensureModuleInstalled(client)
            segmenter = client
        }
        lastLoadMs = SystemClock.elapsedRealtime() - start
    }

    private suspend fun ensureModuleInstalled(client: SubjectSegmenter) {
        val moduleInstallClient = ModuleInstall.getClient(context)
        val availability = try {
            moduleInstallClient.areModulesAvailable(client).awaitTask()
        } catch (_: Exception) {
            return
        }
        if (availability.areModulesAvailable()) {
            onDownloadStateChanged(false, null)
            return
        }

        onDownloadStateChanged(true, 0)
        try {
            suspendCancellableCoroutine { cont ->
                val listener = object : InstallStatusListener {
                    override fun onInstallStatusUpdated(update: ModuleInstallStatusUpdate) {
                        val progressInfo = update.progressInfo
                        val pct = if (progressInfo != null && progressInfo.totalBytesToDownload > 0L) {
                            ((progressInfo.bytesDownloaded * 100L) / progressInfo.totalBytesToDownload)
                                .toInt()
                                .coerceIn(0, 100)
                        } else {
                            null
                        }
                        when (update.installState) {
                            ModuleInstallStatusUpdate.InstallState.STATE_DOWNLOADING,
                            ModuleInstallStatusUpdate.InstallState.STATE_INSTALLING,
                            ModuleInstallStatusUpdate.InstallState.STATE_PENDING -> {
                                onDownloadStateChanged(true, pct)
                            }
                            ModuleInstallStatusUpdate.InstallState.STATE_COMPLETED -> {
                                moduleInstallClient.unregisterListener(this)
                                onDownloadStateChanged(false, 100)
                                if (cont.isActive) cont.resume(Unit)
                            }
                            ModuleInstallStatusUpdate.InstallState.STATE_FAILED,
                            ModuleInstallStatusUpdate.InstallState.STATE_CANCELED -> {
                                moduleInstallClient.unregisterListener(this)
                                onDownloadStateChanged(false, null)
                                if (cont.isActive) {
                                    cont.resumeWithException(
                                        IllegalStateException(
                                            "ML Kit model download failed (code ${update.errorCode})."
                                        )
                                    )
                                }
                            }
                            else -> Unit
                        }
                    }
                }

                val request = ModuleInstallRequest.newBuilder()
                    .addApi(client)
                    .setListener(listener)
                    .build()

                moduleInstallClient.installModules(request)
                    .addOnSuccessListener { response ->
                        if (response.areModulesAlreadyInstalled()) {
                            moduleInstallClient.unregisterListener(listener)
                            onDownloadStateChanged(false, 100)
                            if (cont.isActive) cont.resume(Unit)
                        }
                    }
                    .addOnFailureListener { err ->
                        moduleInstallClient.unregisterListener(listener)
                        onDownloadStateChanged(false, null)
                        if (cont.isActive) cont.resumeWithException(err)
                    }

                cont.invokeOnCancellation {
                    moduleInstallClient.unregisterListener(listener)
                    onDownloadStateChanged(false, null)
                }
            }
        } finally {
            onDownloadStateChanged(false, null)
        }
    }

    override suspend fun segment(src: Bitmap): MaskResult = withContext(Dispatchers.Default) {
        val hadSession = segmenter != null
        if (!hadSession) {
            load()
        }
        val loadMs = if (!hadSession) lastLoadMs else 0L
        val activeClient = segmenter ?: error("ML Kit segmenter is not initialized.")

        val start = SystemClock.elapsedRealtime()
        val inputImage = InputImage.fromBitmap(src, 0)
        val result = activeClient.process(inputImage).awaitTask()
        val maskBuffer = result.foregroundConfidenceMask
            ?: error("ML Kit returned no foreground confidence mask.")

        val count = src.width * src.height
        val alpha = ByteArray(count)
        maskBuffer.rewind()
        val remaining = maskBuffer.remaining()
        val toRead = minOf(count, remaining)
        for (i in 0 until toRead) {
            val confidence = maskBuffer.get().coerceIn(0f, 1f)
            alpha[i] = (confidence * 255f + 0.5f).toInt().coerceIn(0, 255).toByte()
        }
        val inferMs = SystemClock.elapsedRealtime() - start

        MaskResult(
            alphaMask = alpha,
            width = src.width,
            height = src.height,
            inferenceMs = inferMs,
            loadMs = loadMs
        )
    }

    override fun close() {
        try {
            segmenter?.close()
        } catch (_: Exception) {
        } finally {
            segmenter = null
        }
    }

    private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { result ->
            if (cont.isActive) cont.resume(result)
        }
        addOnFailureListener { error ->
            if (cont.isActive) cont.resumeWithException(error)
        }
        addOnCanceledListener {
            cont.cancel()
        }
    }
}
