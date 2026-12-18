package com.cutoutlab.app.seg

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.tensorflow.lite.Interpreter
import java.io.File

class U2NetPEngine(private val context: Context) : SegEngine {

    override val name: String = EngineId.U2NETP.displayName

    private var onnxSession: OrtSession? = null
    private var tfliteInterpreter: Interpreter? = null
    private var lastLoadMs: Long = 0L

    override suspend fun isAvailable(): Boolean = withContext(Dispatchers.IO) {
        TfliteHelper.listTfliteFilesInAssetDir(context, ASSET_DIR).isNotEmpty() ||
            OnnxSessionFactory.listOnnxFilesInAssetDir(context, ASSET_DIR).isNotEmpty()
    }

    override suspend fun load() {
        if (tfliteInterpreter != null || onnxSession != null) return
        val start = SystemClock.elapsedRealtime()
        withContext(Dispatchers.Default) {
            val tfliteFiles = TfliteHelper.listTfliteFilesInAssetDir(context, ASSET_DIR)
            if (tfliteFiles.isNotEmpty()) {
                val assetPath = "$ASSET_DIR/${tfliteFiles.first()}"
                tfliteInterpreter = TfliteHelper.createInterpreter(context, assetPath)
                return@withContext
            }
            val onnxFiles = OnnxSessionFactory.listOnnxFilesInAssetDir(context, ASSET_DIR)
            if (onnxFiles.isNotEmpty()) {
                val cacheDir = OnnxSessionFactory.copyAssetDirToCache(context, ASSET_DIR)
                val modelFile = File(cacheDir, onnxFiles.first())
                val env = OrtEnvironment.getEnvironment()
                onnxSession = OnnxSessionFactory.createSession(env, modelFile)
                return@withContext
            }
            error("U2NetP model missing in assets/$ASSET_DIR/")
        }
        lastLoadMs = SystemClock.elapsedRealtime() - start
    }

    override suspend fun segment(src: Bitmap): MaskResult = withContext(Dispatchers.Default) {
        val hadSession = tfliteInterpreter != null || onnxSession != null
        if (!hadSession) {
            load()
        }
        val loadMs = if (!hadSession) lastLoadMs else 0L

        val start = SystemClock.elapsedRealtime()
        val alphaBytes = when {
            tfliteInterpreter != null -> {
                val (raw, outW, outH) = TfliteHelper.runSegmentation(
                    interpreter = tfliteInterpreter!!,
                    src = src,
                    defaultSize = DEFAULT_SIZE,
                    mean = ImageOps.IMAGENET_MEAN,
                    std = ImageOps.IMAGENET_STD
                )
                val normalized = MaskOps.minMaxNormalize(raw)
                MaskOps.resizeFloatMaskToBytes(normalized, outW, outH, src.width, src.height)
            }
            onnxSession != null -> runOnnx(onnxSession!!, src)
            else -> error("U2NetP engine is not loaded.")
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

    private fun runOnnx(activeSession: OrtSession, src: Bitmap): ByteArray {
        val env = OrtEnvironment.getEnvironment()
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

        return OnnxTensor.createTensor(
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
                MaskOps.resizeFloatMaskToBytes(normalized, outW, outH, src.width, src.height)
            }
        }
    }

    override fun close() {
        try {
            tfliteInterpreter?.close()
        } catch (_: Exception) {
        } finally {
            tfliteInterpreter = null
        }
        try {
            onnxSession?.close()
        } catch (_: Exception) {
        } finally {
            onnxSession = null
        }
    }

    companion object {
        const val ASSET_DIR = "models/u2netp"
        private const val DEFAULT_SIZE = 320
    }
}
