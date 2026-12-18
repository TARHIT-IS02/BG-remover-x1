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
import java.nio.FloatBuffer
import java.nio.LongBuffer
import kotlin.math.hypot

class EdgeSamEngine(private val context: Context) : SegEngine {

    override val name: String = EngineId.EDGESAM.displayName

    private var encoderSession: OrtSession? = null
    private var decoderSession: OrtSession? = null
    private var encoderFile: File? = null
    private var decoderFile: File? = null
    private var lastLoadMs: Long = 0L

    override suspend fun isAvailable(): Boolean = withContext(Dispatchers.IO) {
        val files = OnnxSessionFactory.listOnnxFilesInAssetDir(context, ASSET_DIR)
        findEncoderAndDecoder(files) != null
    }

    private fun findEncoderAndDecoder(files: List<String>): Pair<String, String>? {
        val encoder = files.firstOrNull { it.contains("encoder", ignoreCase = true) }
        val decoder = files.firstOrNull { it.contains("decoder", ignoreCase = true) }
        return if (encoder != null && decoder != null) encoder to decoder else null
    }

    override suspend fun load() {
        if (encoderSession != null && decoderSession != null) return
        val start = SystemClock.elapsedRealtime()
        withContext(Dispatchers.Default) {
            val files = OnnxSessionFactory.listOnnxFilesInAssetDir(context, ASSET_DIR)
            val pair = findEncoderAndDecoder(files)
                ?: error("EdgeSAM encoder/decoder .onnx files missing in assets/$ASSET_DIR/")
            val cacheDir = OnnxSessionFactory.copyAssetDirToCache(context, ASSET_DIR)
            val encF = File(cacheDir, pair.first)
            val decF = File(cacheDir, pair.second)
            encoderFile = encF
            decoderFile = decF

            val env = OrtEnvironment.getEnvironment()
            // Start with CPU ALL_OPT for EdgeSAM because many Android NNAPI drivers fail on SAM ops.
            val enc = OnnxSessionFactory.createSession(env, encF, forceCpu = true)
            val dec = try {
                OnnxSessionFactory.createSession(env, decF, forceCpu = true)
            } catch (e: Throwable) {
                enc.close()
                throw e
            }
            encoderSession = enc
            decoderSession = dec
        }
        lastLoadMs = SystemClock.elapsedRealtime() - start
    }

    override suspend fun segment(src: Bitmap): MaskResult = withContext(Dispatchers.Default) {
        val hadSession = encoderSession != null && decoderSession != null
        if (!hadSession) {
            load()
        }
        val loadMs = if (!hadSession) lastLoadMs else 0L
        val enc = encoderSession ?: error("EdgeSAM encoder is not loaded.")
        val dec = decoderSession ?: error("EdgeSAM decoder is not loaded.")
        val env = OrtEnvironment.getEnvironment()

        val start = SystemClock.elapsedRealtime()
        val encInputName = enc.inputNames.firstOrNull()
            ?: error("EdgeSAM encoder has no input tensor.")
        val encOutputName = enc.outputNames.firstOrNull()
            ?: error("EdgeSAM encoder has no output tensor.")

        val (encH, encW) = OnnxSessionFactory.extractSpatialSize(
            enc.inputInfo[encInputName],
            defaultHeight = DEFAULT_ENCODER_SIZE,
            defaultWidth = DEFAULT_ENCODER_SIZE
        )
        val targetSize = minOf(encH, encW)
        val letterbox = ImageOps.letterboxTopLeft(src, targetSize)
        val encInputBuffer = ImageOps.bitmapToChwFloatBuffer(
            bitmap = letterbox.bitmap,
            mean = ImageOps.IMAGENET_MEAN,
            std = ImageOps.IMAGENET_STD
        )
        letterbox.bitmap.recycle()

        // 1. Run encoder once
        val (embeddingData, embeddingShape) = OnnxTensor.createTensor(
            env,
            encInputBuffer,
            longArrayOf(1L, 3L, targetSize.toLong(), targetSize.toLong())
        ).use { imgTensor ->
            enc.run(mapOf(encInputName to imgTensor)).use { outputs ->
                val embOpt = outputs.get(encOutputName)
                val embTensor = ((if (embOpt.isPresent) embOpt.get() else outputs.get(0)) as? OnnxTensor)
                    ?: error("EdgeSAM encoder output is not a float tensor.")
                OnnxSessionFactory.extractFloatArray(embTensor) to
                    OnnxSessionFactory.extractShape(embTensor)
            }
        }

        // 2. Full-power prompting: multi-point (center FG + outer corner BG negatives)
        // plus dense 3x3 positive grid so the entire subject is captured cleanly.
        val multiPointSets: List<List<Triple<Float, Float, Float>>> = listOf(
            // Set A: center + upper/lower FG, 4 outer corners BG
            listOf(
                Triple(0.50f, 0.50f, 1f),
                Triple(0.50f, 0.32f, 1f),
                Triple(0.50f, 0.68f, 1f),
                Triple(0.05f, 0.05f, 0f),
                Triple(0.95f, 0.05f, 0f),
                Triple(0.05f, 0.95f, 0f),
                Triple(0.95f, 0.95f, 0f)
            ),
            // Set B: 5-point center cross FG, 4 outer corners BG
            listOf(
                Triple(0.50f, 0.50f, 1f),
                Triple(0.36f, 0.50f, 1f),
                Triple(0.64f, 0.50f, 1f),
                Triple(0.50f, 0.36f, 1f),
                Triple(0.50f, 0.64f, 1f),
                Triple(0.04f, 0.04f, 0f),
                Triple(0.96f, 0.04f, 0f),
                Triple(0.04f, 0.96f, 0f),
                Triple(0.96f, 0.96f, 0f)
            )
        )
        val candidates = listOf(
            0.50f to 0.50f,
            0.50f to 0.30f,
            0.50f to 0.70f,
            0.30f to 0.50f,
            0.70f to 0.50f,
            0.33f to 0.33f,
            0.67f to 0.33f,
            0.33f to 0.67f,
            0.67f to 0.67f
        )
        var bestScore = Float.NEGATIVE_INFINITY
        var bestMask: FloatArray? = null
        var bestMaskW = 0
        var bestMaskH = 0

        val decInputs = dec.inputNames
        val embInputName = decInputs.firstOrNull { it.contains("embed", ignoreCase = true) }
            ?: decInputs.firstOrNull()
            ?: error("EdgeSAM decoder has no inputs.")
        val coordsInputName = decInputs.firstOrNull { it.contains("coord", ignoreCase = true) }
        val labelsInputName = decInputs.firstOrNull { it.contains("label", ignoreCase = true) }
        val maskInputName = decInputs.firstOrNull { it.equals("mask_input", ignoreCase = true) }
        val hasMaskInputName = decInputs.firstOrNull { it.contains("has_mask", ignoreCase = true) }
        val origSizeInputName = decInputs.firstOrNull { it.contains("orig_im", ignoreCase = true) }

        val coordsIsInt64 = coordsInputName != null && OnnxSessionFactory.isInt64Input(dec.inputInfo[coordsInputName])
        val labelsIsInt64 = labelsInputName != null && OnnxSessionFactory.isInt64Input(dec.inputInfo[labelsInputName])
        val origSizeIsInt64 = origSizeInputName != null && OnnxSessionFactory.isInt64Input(dec.inputInfo[origSizeInputName])

        val decOutputs = dec.outputNames
        val masksOutName = decOutputs.firstOrNull { it.contains("mask", ignoreCase = true) }
            ?: decOutputs.firstOrNull()
            ?: error("EdgeSAM decoder has no outputs.")
        val scoresOutName = decOutputs.firstOrNull {
            it.contains("score", ignoreCase = true) || it.contains("iou", ignoreCase = true)
        }

        OnnxTensor.createTensor(
            env,
            FloatBuffer.wrap(embeddingData),
            embeddingShape
        ).use { embTensor ->
            val zeroMaskTensor = if (maskInputName != null) {
                OnnxTensor.createTensor(
                    env,
                    FloatBuffer.wrap(FloatArray(1 * 1 * 256 * 256)),
                    longArrayOf(1L, 1L, 256L, 256L)
                )
            } else {
                null
            }
            val hasMaskTensor = if (hasMaskInputName != null) {
                OnnxTensor.createTensor(
                    env,
                    FloatBuffer.wrap(floatArrayOf(0f)),
                    longArrayOf(1L)
                )
            } else {
                null
            }
            val origSizeTensor = if (origSizeInputName != null) {
                if (origSizeIsInt64) {
                    OnnxTensor.createTensor(
                        env,
                        LongBuffer.wrap(longArrayOf(targetSize.toLong(), targetSize.toLong())),
                        longArrayOf(2L)
                    )
                } else {
                    OnnxTensor.createTensor(
                        env,
                        FloatBuffer.wrap(floatArrayOf(targetSize.toFloat(), targetSize.toFloat())),
                        longArrayOf(2L)
                    )
                }
            } else {
                null
            }

            try {
                // First try multi-point FG+BG prompts for whole-subject accuracy.
                for (pts in multiPointSets) {
                    val n = pts.size.toLong()
                    val coordsTensor = if (coordsInputName != null) {
                        if (coordsIsInt64) {
                            val arr = LongArray(pts.size * 2)
                            for (i in pts.indices) {
                                arr[i * 2] = (pts[i].first * letterbox.contentWidth).toLong()
                                arr[i * 2 + 1] = (pts[i].second * letterbox.contentHeight).toLong()
                            }
                            OnnxTensor.createTensor(env, LongBuffer.wrap(arr), longArrayOf(1L, n, 2L))
                        } else {
                            val arr = FloatArray(pts.size * 2)
                            for (i in pts.indices) {
                                arr[i * 2] = pts[i].first * letterbox.contentWidth.toFloat()
                                arr[i * 2 + 1] = pts[i].second * letterbox.contentHeight.toFloat()
                            }
                            OnnxTensor.createTensor(env, FloatBuffer.wrap(arr), longArrayOf(1L, n, 2L))
                        }
                    } else null

                    val labelsTensor = if (labelsInputName != null) {
                        if (labelsIsInt64) {
                            val arr = LongArray(pts.size) { pts[it].third.toLong() }
                            OnnxTensor.createTensor(env, LongBuffer.wrap(arr), longArrayOf(1L, n))
                        } else {
                            val arr = FloatArray(pts.size) { pts[it].third }
                            OnnxTensor.createTensor(env, FloatBuffer.wrap(arr), longArrayOf(1L, n))
                        }
                    } else null

                    try {
                        val feed = LinkedHashMap<String, OnnxTensor>()
                        feed[embInputName] = embTensor
                        if (coordsInputName != null && coordsTensor != null) feed[coordsInputName] = coordsTensor
                        if (labelsInputName != null && labelsTensor != null) feed[labelsInputName] = labelsTensor
                        if (maskInputName != null && zeroMaskTensor != null) feed[maskInputName] = zeroMaskTensor
                        if (hasMaskInputName != null && hasMaskTensor != null) feed[hasMaskInputName] = hasMaskTensor
                        if (origSizeInputName != null && origSizeTensor != null) feed[origSizeInputName] = origSizeTensor

                        dec.run(feed).use { results ->
                            val maskOpt = results.get(masksOutName)
                            val maskTensor = (if (maskOpt.isPresent) maskOpt.get() else results.get(0)) as? OnnxTensor
                                ?: return@use
                            val maskShape = OnnxSessionFactory.extractShape(maskTensor)
                            val maskH = if (maskShape.size >= 2) maskShape[maskShape.size - 2].toInt() else 256
                            val maskW = if (maskShape.size >= 1) maskShape[maskShape.size - 1].toInt() else 256
                            val numMasks = if (maskShape.size >= 3) maskShape[maskShape.size - 3].toInt().coerceAtLeast(1) else 1
                            val allMaskData = OnnxSessionFactory.extractFloatArray(maskTensor)
                            val scores = if (scoresOutName != null) {
                                (results.get(scoresOutName).orElse(null) as? OnnxTensor)
                                    ?.let { OnnxSessionFactory.extractFloatArray(it) }
                            } else null

                            val planeSize = maskW * maskH
                            val validW = ((letterbox.contentWidth.toFloat() / targetSize) * maskW).toInt().coerceIn(1, maskW)
                            val validH = ((letterbox.contentHeight.toFloat() / targetSize) * maskH).toInt().coerceIn(1, maskH)

                            for (m in 0 until numMasks) {
                                val offset = m * planeSize
                                if (offset + planeSize > allMaskData.size) break
                                val plane = allMaskData.copyOfRange(offset, offset + planeSize)
                                val probPlane = MaskOps.toUnitProbability(plane)
                                val iouScore = scores?.getOrNull(m)?.coerceIn(0f, 1f) ?: 0.5f
                                // Slight bonus (+15%) for multi-point whole-subject masks.
                                val combined = scoreCandidate(probPlane, maskW, maskH, validW, validH, iouScore) * 1.15f
                                if (combined > bestScore) {
                                    bestScore = combined
                                    bestMask = probPlane
                                    bestMaskW = maskW
                                    bestMaskH = maskH
                                }
                            }
                        }
                    } catch (_: Throwable) {
                        // Model export may only accept single-point prompt; continue to 3x3 single-point sweep.
                    } finally {
                        coordsTensor?.close()
                        labelsTensor?.close()
                    }
                }

                for ((nx, ny) in candidates) {
                    val px = nx * letterbox.contentWidth.toFloat()
                    val py = ny * letterbox.contentHeight.toFloat()

                    val coordsTensor = if (coordsInputName != null) {
                        if (coordsIsInt64) {
                            OnnxTensor.createTensor(
                                env,
                                LongBuffer.wrap(longArrayOf(px.toLong(), py.toLong())),
                                longArrayOf(1L, 1L, 2L)
                            )
                        } else {
                            OnnxTensor.createTensor(
                                env,
                                FloatBuffer.wrap(floatArrayOf(px, py)),
                                longArrayOf(1L, 1L, 2L)
                            )
                        }
                    } else {
                        null
                    }
                    val labelsTensor = if (labelsInputName != null) {
                        if (labelsIsInt64) {
                            OnnxTensor.createTensor(
                                env,
                                LongBuffer.wrap(longArrayOf(1L)),
                                longArrayOf(1L, 1L)
                            )
                        } else {
                            OnnxTensor.createTensor(
                                env,
                                FloatBuffer.wrap(floatArrayOf(1f)),
                                longArrayOf(1L, 1L)
                            )
                        }
                    } else {
                        null
                    }

                    try {
                        val feed = LinkedHashMap<String, OnnxTensor>()
                        feed[embInputName] = embTensor
                        if (coordsInputName != null && coordsTensor != null) feed[coordsInputName] = coordsTensor
                        if (labelsInputName != null && labelsTensor != null) feed[labelsInputName] = labelsTensor
                        if (maskInputName != null && zeroMaskTensor != null) feed[maskInputName] = zeroMaskTensor
                        if (hasMaskInputName != null && hasMaskTensor != null) feed[hasMaskInputName] = hasMaskTensor
                        if (origSizeInputName != null && origSizeTensor != null) feed[origSizeInputName] = origSizeTensor

                        dec.run(feed).use { results ->
                            val maskOpt = results.get(masksOutName)
                            val maskTensor = (if (maskOpt.isPresent) maskOpt.get() else results.get(0)) as? OnnxTensor
                                ?: return@use
                            val maskShape = OnnxSessionFactory.extractShape(maskTensor)
                            val maskH = if (maskShape.size >= 2) maskShape[maskShape.size - 2].toInt() else 256
                            val maskW = if (maskShape.size >= 1) maskShape[maskShape.size - 1].toInt() else 256
                            val numMasks = if (maskShape.size >= 3) maskShape[maskShape.size - 3].toInt().coerceAtLeast(1) else 1
                            val allMaskData = OnnxSessionFactory.extractFloatArray(maskTensor)
                            val scores = if (scoresOutName != null) {
                                (results.get(scoresOutName).orElse(null) as? OnnxTensor)
                                    ?.let { OnnxSessionFactory.extractFloatArray(it) }
                            } else {
                                null
                            }

                            val planeSize = maskW * maskH
                            val validW = ((letterbox.contentWidth.toFloat() / targetSize) * maskW)
                                .toInt().coerceIn(1, maskW)
                            val validH = ((letterbox.contentHeight.toFloat() / targetSize) * maskH)
                                .toInt().coerceIn(1, maskH)

                            for (m in 0 until numMasks) {
                                val offset = m * planeSize
                                if (offset + planeSize > allMaskData.size) break
                                val plane = allMaskData.copyOfRange(offset, offset + planeSize)
                                val probPlane = MaskOps.toUnitProbability(plane)
                                val iouScore = scores?.getOrNull(m)?.coerceIn(0f, 1f) ?: 0.5f
                                val combined = scoreCandidate(probPlane, maskW, maskH, validW, validH, iouScore)
                                if (combined > bestScore) {
                                    bestScore = combined
                                    bestMask = probPlane
                                    bestMaskW = maskW
                                    bestMaskH = maskH
                                }
                            }
                        }
                    } finally {
                        coordsTensor?.close()
                        labelsTensor?.close()
                    }
                }
            } finally {
                zeroMaskTensor?.close()
                hasMaskTensor?.close()
                origSizeTensor?.close()
            }
        }

        val chosen = bestMask ?: error("EdgeSAM produced no valid segmentation mask.")
        val validOutW = ((letterbox.contentWidth.toFloat() / targetSize) * bestMaskW)
            .toInt().coerceIn(1, bestMaskW)
        val validOutH = ((letterbox.contentHeight.toFloat() / targetSize) * bestMaskH)
            .toInt().coerceIn(1, bestMaskH)

        val alphaBytes = MaskOps.resizeFloatMaskToBytes(
            src = chosen,
            srcW = bestMaskW,
            srcH = bestMaskH,
            dstW = src.width,
            dstH = src.height,
            validW = validOutW,
            validH = validOutH
        )
        val inferMs = SystemClock.elapsedRealtime() - start

        MaskResult(
            alphaMask = alphaBytes,
            width = src.width,
            height = src.height,
            inferenceMs = inferMs,
            loadMs = loadMs
        )
    }

    private fun scoreCandidate(
        prob: FloatArray,
        maskW: Int,
        maskH: Int,
        validW: Int,
        validH: Int,
        iouScore: Float
    ): Float {
        var fgCount = 0
        var sumX = 0.0
        var sumY = 0.0
        val total = validW * validH
        if (total <= 0) return 0f

        for (y in 0 until validH) {
            val row = y * maskW
            for (x in 0 until validW) {
                if (prob[row + x] >= 0.5f) {
                    fgCount++
                    sumX += x
                    sumY += y
                }
            }
        }
        val areaRatio = fgCount.toFloat() / total.toFloat()
        if (fgCount == 0 || areaRatio < 0.01f || areaRatio > 0.98f) {
            return 0f
        }
        val areaFactor = if (areaRatio in 0.05f..0.95f) 1.0f else 0.15f
        val cx = (sumX / fgCount) / validW.toDouble()
        val cy = (sumY / fgCount) / validH.toDouble()
        val dist = hypot(cx - 0.5, cy - 0.5).toFloat()
        val centrality = (1f - (dist / 0.7071f)).coerceIn(0.05f, 1f)
        return iouScore * centrality * areaFactor
    }

    override fun close() {
        try {
            encoderSession?.close()
        } catch (_: Exception) {
        } finally {
            encoderSession = null
        }
        try {
            decoderSession?.close()
        } catch (_: Exception) {
        } finally {
            decoderSession = null
        }
    }

    companion object {
        const val ASSET_DIR = "models/edgesam"
        private const val DEFAULT_ENCODER_SIZE = 1024
    }
}
