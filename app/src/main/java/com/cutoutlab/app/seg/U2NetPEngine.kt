package com.cutoutlab.app.seg

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class U2NetPEngine(private val context: Context) : SegEngine {

    override val name: String = EngineId.U2NETP.displayName

    private var session: OrtSession? = null
    private var lastLoadMs: Long = 0L

    override suspend fun isAvailable(): Boolean = withContext(Dispatchers.IO) {
        OnnxSessionFactory.listOnnxFilesInAssetDir(context, ASSET_DIR).isNotEmpty()
    }

    override suspend fun load() {
        if (session != null) return
        val start = SystemClock.elapsedRealtime()
        withContext(Dispatchers.Default) {
            val onnxFiles = OnnxSessionFactory.listOnnxFilesInAssetDir(context, ASSET_DIR)
            if (onnxFiles.isEmpty()) {
                error("U2NetP model missing in assets/$ASSET_DIR/")
            }
            val cacheDir = OnnxSessionFactory.copyAssetDirToCache(context, ASSET_DIR)
            val modelFile = File(cacheDir, onnxFiles.first())
            val env = OrtEnvironment.getEnvironment()
            session = OnnxSessionFactory.createSession(env, modelFile)
        }
        lastLoadMs = SystemClock.elapsedRealtime() - start
    }

    override suspend fun segment(src: Bitmap): MaskResult = withContext(Dispatchers.Default) {
        val hadSession = session != null
        if (!hadSession) {
            load()
        }
        val loadMs = if (!hadSession) lastLoadMs else 0L
        val activeSession = session ?: error("U2NetP session is not loaded.")
        val env = OrtEnvironment.getEnvironment()

        val start = SystemClock.elapsedRealtime()
        val inputName = activeSession.inputNames.firstOrNull()
            ?: error("U2NetP model has no input tensor.")
        val outputNames = activeSession.outputNames
        val mainOutputName = outputNames.firstOrNull { it.equals("d0", ignoreCase = true) }
            ?: outputNames.firstOrNull()
            ?: error("U2NetP model has no output tensor.")

        val (modelH, modelW) = OnnxSessionFactory.extractSpatialSize(
            activeSession.inputInfo[inputName],
            defaultHeight = DEFAULT_SIZE,
            defaultWidth = DEFAULT_SIZE
        )

        val resized = ImageOps.resizeBitmap(src, modelW, modelH)
        val inputBuffer = ImageOps.bitmapToChwFloatBuffer(
            bitmap = resized,
            mean = ImageOps.IMAGENET_MEAN,
            std = ImageOps.IMAGENET_STD
        )
        if (resized !== src) resized.recycle()

        val alphaBytes = OnnxTensor.createTensor(
            env,
            inputBuffer,
            longArrayOf(1L, 3L, modelH.toLong(), modelW.toLong())
        ).use { inputTensor ->
            activeSession.run(mapOf(inputName to inputTensor)).use { outputs ->
                val outOpt = outputs.get(mainOutputName)
                val outTensor = ((if (outOpt.isPresent) outOpt.get() else outputs.get(0)) as? OnnxTensor)
                    ?: error("U2NetP output tensor is not float data.")
                val shape = OnnxSessionFactory.extractShape(outTensor)
                val outH = if (shape.size >= 2) shape[shape.size - 2].toInt().coerceAtLeast(1) else modelH
                val outW = if (shape.size >= 1) shape[shape.size - 1].toInt().coerceAtLeast(1) else modelW
                val raw = OnnxSessionFactory.extractFloatArray(outTensor)
                val expected = outH * outW
                val plane = if (raw.size >= expected) raw.copyOf(expected) else raw
                val normalized = MaskOps.minMaxNormalize(plane)
                MaskOps.resizeFloatMaskToBytes(
                    src = normalized,
                    srcW = outW,
                    srcH = outH,
                    dstW = src.width,
                    dstH = src.height
                )
            }
        }
        val inferMs = SystemClock.elapsedRealtime() - start

        MaskResult(
            alphaMask = alphaBytes,
            width = src.width,
            height = src.height,
            inferenceMs = inferMs,
            loadMs = loadMs
        )
    }

    override fun close() {
        try {
            session?.close()
        } catch (_: Exception) {
        } finally {
            session = null
        }
    }

    companion object {
        const val ASSET_DIR = "models/u2netp"
        private const val DEFAULT_SIZE = 320
    }
}
