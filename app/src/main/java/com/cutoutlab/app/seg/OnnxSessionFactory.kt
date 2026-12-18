package com.cutoutlab.app.seg

import ai.onnxruntime.NodeInfo
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.Context
import java.io.File
import java.io.FileOutputStream

object OnnxSessionFactory {

    fun listOnnxFilesInAssetDir(context: Context, assetDir: String): List<String> {
        return try {
            context.assets.list(assetDir)
                ?.filter { it.endsWith(".onnx", ignoreCase = true) }
                ?.sorted()
                ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun copyAssetDirToCache(context: Context, assetDir: String): File {
        val targetDir = File(context.cacheDir, assetDir)
        if (!targetDir.exists()) {
            targetDir.mkdirs()
        }
        val entries = context.assets.list(assetDir) ?: emptyArray()
        for (entry in entries) {
            if (!entry.endsWith(".onnx", ignoreCase = true) &&
                !entry.endsWith(".onnx.data", ignoreCase = true) &&
                !entry.endsWith(".data", ignoreCase = true)
            ) {
                continue
            }
            val assetPath = "$assetDir/$entry"
            val outFile = File(targetDir, entry)
            val assetSize = try {
                context.assets.openFd(assetPath).use { it.length }
            } catch (_: Exception) {
                -1L
            }
            if (outFile.exists() && assetSize > 0 && outFile.length() == assetSize) {
                continue
            }
            if (outFile.exists() && assetSize <= 0 && outFile.length() > 0) {
                continue
            }
            val tmpFile = File(targetDir, "$entry.tmp")
            context.assets.open(assetPath).use { input ->
                FileOutputStream(tmpFile).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            }
            if (outFile.exists()) {
                outFile.delete()
            }
            tmpFile.renameTo(outFile)
        }
        return targetDir
    }

    fun createSession(env: OrtEnvironment, modelFile: File, forceCpu: Boolean = false): OrtSession {
        require(modelFile.exists() && modelFile.length() > 0L) {
            "Model file missing or empty: ${modelFile.name}"
        }
        val numThreads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
        if (!forceCpu) {
            try {
                return OrtSession.SessionOptions().use { options ->
                    options.setIntraOpNumThreads(numThreads)
                    options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT)
                    options.addNnapi()
                    env.createSession(modelFile.absolutePath, options)
                }
            } catch (_: Throwable) {
                // Fall through to CPU session
            }
        }
        return OrtSession.SessionOptions().use { options ->
            options.setIntraOpNumThreads(numThreads)
            options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            env.createSession(modelFile.absolutePath, options)
        }
    }

    fun extractSpatialSize(
        nodeInfo: NodeInfo?,
        defaultHeight: Int,
        defaultWidth: Int
    ): Pair<Int, Int> {
        val tensorInfo = nodeInfo?.info as? TensorInfo ?: return defaultHeight to defaultWidth
        val shape = tensorInfo.shape
        return if (shape.size == 4) {
            val h = if (shape[2] > 0) shape[2].toInt() else defaultHeight
            val w = if (shape[3] > 0) shape[3].toInt() else defaultWidth
            h to w
        } else {
            defaultHeight to defaultWidth
        }
    }

    fun isInt64Input(nodeInfo: NodeInfo?): Boolean {
        val tensorInfo = nodeInfo?.info as? TensorInfo ?: return false
        return tensorInfo.type == ai.onnxruntime.OnnxJavaType.INT64
    }

    fun extractFloatArray(tensor: OnnxTensor): FloatArray {
        val fb = tensor.floatBuffer
        val copy = FloatArray(fb.remaining())
        fb.duplicate().get(copy)
        return copy
    }

    fun extractShape(tensor: OnnxTensor): LongArray {
        return tensor.info.shape
    }
}
