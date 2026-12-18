package com.cutoutlab.app.seg

import android.content.Context
import android.graphics.Bitmap
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel

object TfliteHelper {

    fun listTfliteFilesInAssetDir(context: Context, assetDir: String): List<String> {
        return try {
            context.assets.list(assetDir)
                ?.filter { it.endsWith(".tflite", ignoreCase = true) }
                ?.sorted()
                ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun createInterpreter(context: Context, assetPath: String): Interpreter {
        val modelBuffer = loadModelBuffer(context, assetPath)
        val options = Interpreter.Options().apply {
            setNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(2, 4))
            setUseXNNPACK(true)
        }
        return Interpreter(modelBuffer, options)
    }

    private fun loadModelBuffer(context: Context, assetPath: String): MappedByteBuffer {
        return try {
            val afd = context.assets.openFd(assetPath)
            FileInputStream(afd.fileDescriptor).use { fis ->
                fis.channel.map(FileChannel.MapMode.READ_ONLY, afd.startOffset, afd.declaredLength)
            }
        } catch (_: Exception) {
            // Fallback when asset is compressed inside APK
            val outFile = File(context.cacheDir, assetPath)
            outFile.parentFile?.mkdirs()
            if (!outFile.exists() || outFile.length() == 0L) {
                context.assets.open(assetPath).use { input ->
                    FileOutputStream(outFile).use { output ->
                        input.copyTo(output, bufferSize = 64 * 1024)
                    }
                }
            }
            FileInputStream(outFile).use { fis ->
                fis.channel.map(FileChannel.MapMode.READ_ONLY, 0L, outFile.length())
            }
        }
    }

    /**
     * Runs a single-input, single-output (or multi-output taking index 0) TFLite segmentation model.
     * Supports both NHWC ([1, H, W, 3]) and NCHW ([1, 3, H, W]) input layouts,
     * and both FLOAT32 and UINT8 tensor types.
     */
    fun runSegmentation(
        interpreter: Interpreter,
        src: Bitmap,
        defaultSize: Int,
        mean: FloatArray,
        std: FloatArray
    ): Triple<FloatArray, Int, Int> {
        val inTensor = interpreter.getInputTensor(0)
        val inShape = inTensor.shape()
        val inType = inTensor.dataType()

        val isNchw = inShape.size == 4 && inShape[1] == 3 && inShape[3] != 3
        val modelH = when {
            inShape.size == 4 && isNchw && inShape[2] > 0 -> inShape[2]
            inShape.size == 4 && !isNchw && inShape[1] > 0 -> inShape[1]
            else -> defaultSize
        }
        val modelW = when {
            inShape.size == 4 && isNchw && inShape[3] > 0 -> inShape[3]
            inShape.size == 4 && !isNchw && inShape[2] > 0 -> inShape[2]
            else -> defaultSize
        }

        val resized = ImageOps.resizeBitmap(src, modelW, modelH)
        val inputBuffer = bitmapToByteBuffer(resized, isNchw, inType, mean, std)
        if (resized !== src) resized.recycle()

        val outTensor = interpreter.getOutputTensor(0)
        val outShape = outTensor.shape()
        val outType = outTensor.dataType()
        val outElemCount = outShape.fold(1) { acc, d -> acc * d.coerceAtLeast(1) }
        val bytesPerElem = if (outType == DataType.FLOAT32) 4 else 1

        val outputBuffer = ByteBuffer.allocateDirect(outElemCount * bytesPerElem)
            .order(ByteOrder.nativeOrder())

        interpreter.run(inputBuffer, outputBuffer)
        outputBuffer.rewind()

        val (outH, outW) = extractOutputHW(outShape, modelH, modelW)
        val planeSize = outH * outW
        val floats = FloatArray(planeSize)

        if (outType == DataType.FLOAT32) {
            val fb = outputBuffer.asFloatBuffer()
            val toRead = minOf(planeSize, fb.remaining())
            fb.get(floats, 0, toRead)
        } else {
            val toRead = minOf(planeSize, outputBuffer.remaining())
            for (i in 0 until toRead) {
                floats[i] = (outputBuffer.get().toInt() and 0xFF) / 255f
            }
        }
        return Triple(floats, outW, outH)
    }

    private fun extractOutputHW(shape: IntArray, fallbackH: Int, fallbackW: Int): Pair<Int, Int> {
        return when (shape.size) {
            4 -> {
                if (shape[1] == 1) {
                    // NCHW [1, 1, H, W]
                    shape[2].coerceAtLeast(1) to shape[3].coerceAtLeast(1)
                } else {
                    // NHWC [1, H, W, C]
                    shape[1].coerceAtLeast(1) to shape[2].coerceAtLeast(1)
                }
            }
            3 -> shape[1].coerceAtLeast(1) to shape[2].coerceAtLeast(1)
            2 -> shape[0].coerceAtLeast(1) to shape[1].coerceAtLeast(1)
            else -> fallbackH to fallbackW
        }
    }

    private fun bitmapToByteBuffer(
        bitmap: Bitmap,
        isNchw: Boolean,
        dataType: DataType,
        mean: FloatArray,
        std: FloatArray
    ): ByteBuffer {
        val width = bitmap.width
        val height = bitmap.height
        val area = width * height
        val pixels = IntArray(area)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

        val bytesPerElem = if (dataType == DataType.FLOAT32) 4 else 1
        val buffer = ByteBuffer.allocateDirect(area * 3 * bytesPerElem)
            .order(ByteOrder.nativeOrder())

        if (dataType == DataType.FLOAT32) {
            val rMean = mean[0]
            val gMean = mean[1]
            val bMean = mean[2]
            val invRStd = 1f / std[0]
            val invGStd = 1f / std[1]
            val invBStd = 1f / std[2]

            if (isNchw) {
                for (i in 0 until area) {
                    val px = pixels[i]
                    buffer.putFloat((((px shr 16) and 0xFF) / 255f - rMean) * invRStd)
                }
                for (i in 0 until area) {
                    val px = pixels[i]
                    buffer.putFloat((((px shr 8) and 0xFF) / 255f - gMean) * invGStd)
                }
                for (i in 0 until area) {
                    val px = pixels[i]
                    buffer.putFloat(((px and 0xFF) / 255f - bMean) * invBStd)
                }
            } else {
                for (i in 0 until area) {
                    val px = pixels[i]
                    buffer.putFloat((((px shr 16) and 0xFF) / 255f - rMean) * invRStd)
                    buffer.putFloat((((px shr 8) and 0xFF) / 255f - gMean) * invGStd)
                    buffer.putFloat(((px and 0xFF) / 255f - bMean) * invBStd)
                }
            }
        } else {
            if (isNchw) {
                for (i in 0 until area) buffer.put(((pixels[i] shr 16) and 0xFF).toByte())
                for (i in 0 until area) buffer.put(((pixels[i] shr 8) and 0xFF).toByte())
                for (i in 0 until area) buffer.put((pixels[i] and 0xFF).toByte())
            } else {
                for (i in 0 until area) {
                    val px = pixels[i]
                    buffer.put(((px shr 16) and 0xFF).toByte())
                    buffer.put(((px shr 8) and 0xFF).toByte())
                    buffer.put((px and 0xFF).toByte())
                }
            }
        }

        buffer.rewind()
        return buffer
    }
}
