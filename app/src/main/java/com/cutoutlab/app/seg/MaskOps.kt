package com.cutoutlab.app.seg

import android.graphics.Bitmap
import kotlin.math.exp
import kotlin.math.floor

object MaskOps {

    fun sigmoid(x: Float): Float {
        return when {
            x >= 16f -> 1f
            x <= -16f -> 0f
            else -> (1.0 / (1.0 + exp(-x.toDouble()))).toFloat()
        }
    }

    /**
     * Converts raw floating-point saliency values into normalized [0..1] floats via min-max scaling.
     */
    fun minMaxNormalize(values: FloatArray): FloatArray {
        var minVal = Float.POSITIVE_INFINITY
        var maxVal = Float.NEGATIVE_INFINITY
        for (v in values) {
            if (v.isFinite()) {
                if (v < minVal) minVal = v
                if (v > maxVal) maxVal = v
            }
        }
        val out = FloatArray(values.size)
        if (!minVal.isFinite() || !maxVal.isFinite()) return out
        val range = maxVal - minVal
        if (range < 1e-6f) {
            val fill = if (maxVal > 0.5f) 1f else 0f
            out.fill(fill)
            return out
        }
        val invRange = 1f / range
        for (i in values.indices) {
            val v = values[i]
            out[i] = if (v.isFinite()) ((v - minVal) * invRange).coerceIn(0f, 1f) else 0f
        }
        return out
    }

    /**
     * Ensures values are in [0..1], applying sigmoid if values look like logits (outside [-0.05, 1.05]).
     */
    fun toUnitProbability(values: FloatArray): FloatArray {
        var needsSigmoid = false
        for (v in values) {
            if (v < -0.05f || v > 1.05f) {
                needsSigmoid = true
                break
            }
        }
        val out = FloatArray(values.size)
        if (needsSigmoid) {
            for (i in values.indices) {
                out[i] = sigmoid(values[i])
            }
        } else {
            for (i in values.indices) {
                out[i] = values[i].coerceIn(0f, 1f)
            }
        }
        return out
    }

    /**
     * Bilinearly resizes a [0..1] float mask of size [srcW]x[srcH] to a 0..255 ByteArray
     * alpha mask of size [dstW]x[dstH], optionally cropping to the top-left [validW]x[validH].
     */
    fun resizeFloatMaskToBytes(
        src: FloatArray,
        srcW: Int,
        srcH: Int,
        dstW: Int,
        dstH: Int,
        validW: Int = srcW,
        validH: Int = srcH
    ): ByteArray {
        val out = ByteArray(dstW * dstH)
        if (srcW <= 0 || srcH <= 0 || dstW <= 0 || dstH <= 0 || validW <= 0 || validH <= 0) {
            return out
        }
        val cw = validW.coerceAtMost(srcW)
        val ch = validH.coerceAtMost(srcH)

        if (cw == dstW && ch == dstH && srcW == dstW) {
            for (i in 0 until dstW * dstH) {
                out[i] = (src[i].coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255).toByte()
            }
            return out
        }

        val scaleX = cw.toFloat() / dstW.toFloat()
        val scaleY = ch.toFloat() / dstH.toFloat()
        val maxX = (cw - 1).coerceAtLeast(0)
        val maxY = (ch - 1).coerceAtLeast(0)

        for (y in 0 until dstH) {
            val fy = ((y + 0.5f) * scaleY - 0.5f).coerceIn(0f, maxY.toFloat())
            val y0 = floor(fy).toInt()
            val y1 = (y0 + 1).coerceAtMost(maxY)
            val wy = fy - y0
            val row0 = y0 * srcW
            val row1 = y1 * srcW
            val outRow = y * dstW

            for (x in 0 until dstW) {
                val fx = ((x + 0.5f) * scaleX - 0.5f).coerceIn(0f, maxX.toFloat())
                val x0 = floor(fx).toInt()
                val x1 = (x0 + 1).coerceAtMost(maxX)
                val wx = fx - x0

                val v00 = src[row0 + x0]
                val v01 = src[row0 + x1]
                val v10 = src[row1 + x0]
                val v11 = src[row1 + x1]

                val top = v00 + (v01 - v00) * wx
                val bottom = v10 + (v11 - v10) * wx
                val v = (top + (bottom - top) * wy).coerceIn(0f, 1f)
                out[outRow + x] = (v * 255f + 0.5f).toInt().coerceIn(0, 255).toByte()
            }
        }
        return out
    }

    /**
     * Separable box-blur feathering for an 8-bit alpha mask with radius [radiusPx] (0..10 px).
     */
    fun featherAlphaMask(alpha: ByteArray, width: Int, height: Int, radiusPx: Int): ByteArray {
        val r = radiusPx.coerceIn(0, 10)
        if (r == 0 || width <= 0 || height <= 0) return alpha

        val temp = ByteArray(width * height)
        val out = ByteArray(width * height)
        val window = 2 * r + 1

        for (y in 0 until height) {
            val rowOffset = y * width
            var sum = 0
            for (i in -r..r) {
                sum += alpha[rowOffset + i.coerceIn(0, width - 1)].toInt() and 0xFF
            }
            for (x in 0 until width) {
                temp[rowOffset + x] = (sum / window).coerceIn(0, 255).toByte()
                val removeX = (x - r).coerceIn(0, width - 1)
                val addX = (x + r + 1).coerceIn(0, width - 1)
                sum += (alpha[rowOffset + addX].toInt() and 0xFF) -
                    (alpha[rowOffset + removeX].toInt() and 0xFF)
            }
        }

        for (x in 0 until width) {
            var sum = 0
            for (i in -r..r) {
                sum += temp[i.coerceIn(0, height - 1) * width + x].toInt() and 0xFF
            }
            for (y in 0 until height) {
                out[y * width + x] = (sum / window).coerceIn(0, 255).toByte()
                val removeY = (y - r).coerceIn(0, height - 1)
                val addY = (y + r + 1).coerceIn(0, height - 1)
                sum += (temp[addY * width + x].toInt() and 0xFF) -
                    (temp[removeY * width + x].toInt() and 0xFF)
            }
        }
        return out
    }

    /**
     * Separable morphological expand (dilation, [expandPx] > 0) or contract (erosion, [expandPx] < 0).
     */
    fun expandAlphaMask(alpha: ByteArray, width: Int, height: Int, expandPx: Int): ByteArray {
        val clamped = expandPx.coerceIn(-10, 10)
        if (clamped == 0 || width <= 0 || height <= 0) return alpha

        val dilate = clamped > 0
        val r = if (dilate) clamped else -clamped
        val temp = ByteArray(width * height)
        val out = ByteArray(width * height)

        for (y in 0 until height) {
            val rowOffset = y * width
            for (x in 0 until width) {
                var acc = if (dilate) 0 else 255
                val xStart = (x - r).coerceAtLeast(0)
                val xEnd = (x + r).coerceAtMost(width - 1)
                for (ix in xStart..xEnd) {
                    val v = alpha[rowOffset + ix].toInt() and 0xFF
                    if (dilate) {
                        if (v > acc) acc = v
                    } else {
                        if (v < acc) acc = v
                    }
                }
                temp[rowOffset + x] = acc.toByte()
            }
        }

        for (x in 0 until width) {
            for (y in 0 until height) {
                var acc = if (dilate) 0 else 255
                val yStart = (y - r).coerceAtLeast(0)
                val yEnd = (y + r).coerceAtMost(height - 1)
                for (iy in yStart..yEnd) {
                    val v = temp[iy * width + x].toInt() and 0xFF
                    if (dilate) {
                        if (v > acc) acc = v
                    } else {
                        if (v < acc) acc = v
                    }
                }
                out[y * width + x] = acc.toByte()
            }
        }
        return out
    }

    /**
     * Smooths edge transitions using an anti-aliased S-curve + light blur proportional to [smoothnessPct] (0..100).
     */
    fun smoothAlphaMask(alpha: ByteArray, width: Int, height: Int, smoothnessPct: Int): ByteArray {
        val pct = smoothnessPct.coerceIn(0, 100)
        if (pct == 0 || width <= 0 || height <= 0) return alpha

        val blurRadius = (pct / 34).coerceIn(0, 3)
        val base = if (blurRadius > 0) featherAlphaMask(alpha, width, height, blurRadius) else alpha
        val lut = ByteArray(256)
        // Narrowing smoothstep window slightly tightens jagged halos while keeping edges silky.
        val halfWidth = (0.5f - (pct / 100f) * 0.28f).coerceIn(0.18f, 0.5f)
        val low = 0.5f - halfWidth
        val high = 0.5f + halfWidth
        val invSpan = 1f / (high - low).coerceAtLeast(0.01f)
        for (i in 0..255) {
            val t = ((i / 255f - low) * invSpan).coerceIn(0f, 1f)
            val s = t * t * (3f - 2f * t)
            lut[i] = (s * 255f + 0.5f).toInt().coerceIn(0, 255).toByte()
        }

        val out = ByteArray(base.size)
        for (i in base.indices) {
            out[i] = lut[base[i].toInt() and 0xFF]
        }
        return out
    }

    /**
     * Applies expand, smoothness, and feather refinement onto [alphaMask], then composites onto [src].
     */
    fun applyAlphaMask(
        src: Bitmap,
        alphaMask: ByteArray,
        featherPx: Int = 0,
        expandPx: Int = 0,
        smoothnessPct: Int = 0
    ): Bitmap {
        val width = src.width
        val height = src.height
        val count = width * height

        var mask = alphaMask
        if (expandPx != 0) {
            mask = expandAlphaMask(mask, width, height, expandPx)
        }
        if (smoothnessPct > 0) {
            mask = smoothAlphaMask(mask, width, height, smoothnessPct)
        }
        if (featherPx > 0) {
            mask = featherAlphaMask(mask, width, height, featherPx)
        }

        val srcPixels = IntArray(count)
        src.getPixels(srcPixels, 0, width, 0, 0, width, height)

        val outPixels = IntArray(count)
        for (i in 0 until count) {
            val px = srcPixels[i]
            val srcA = (px ushr 24) and 0xFF
            val maskA = mask[i].toInt() and 0xFF
            val outA = (srcA * maskA + 127) / 255
            if (outA == 0) {
                outPixels[i] = 0
            } else {
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF
                outPixels[i] = (outA shl 24) or (r shl 16) or (g shl 8) or b
            }
        }

        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        out.setPremultiplied(true)
        out.setPixels(outPixels, 0, width, 0, 0, width, height)
        return out
    }
}
