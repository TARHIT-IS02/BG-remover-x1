package com.cutoutlab.app.seg

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import java.nio.FloatBuffer

data class LetterboxResult(
    val bitmap: Bitmap,
    val contentWidth: Int,
    val contentHeight: Int,
    val scale: Float
)

object ImageOps {

    val IMAGENET_MEAN = floatArrayOf(0.485f, 0.456f, 0.406f)
    val IMAGENET_STD = floatArrayOf(0.229f, 0.224f, 0.225f)
    val HALF_MEAN = floatArrayOf(0.5f, 0.5f, 0.5f)
    val HALF_STD = floatArrayOf(0.5f, 0.5f, 0.5f)

    fun resizeBitmap(src: Bitmap, targetWidth: Int, targetHeight: Int): Bitmap {
        if (src.width == targetWidth && src.height == targetHeight) {
            return src
        }
        return Bitmap.createScaledBitmap(src, targetWidth, targetHeight, true)
    }

    /**
     * Resizes [src] keeping aspect ratio so its longest side fits within [targetSize],
     * and draws it at the top-left corner of a square [targetSize]x[targetSize] bitmap.
     * Matches standard SAM / EdgeSAM encoder padding semantics.
     */
    fun letterboxTopLeft(src: Bitmap, targetSize: Int): LetterboxResult {
        val srcW = src.width
        val srcH = src.height
        val scale = targetSize.toFloat() / maxOf(srcW, srcH).toFloat()
        val newW = (srcW * scale).toInt().coerceIn(1, targetSize)
        val newH = (srcH * scale).toInt().coerceIn(1, targetSize)

        val canvasBitmap = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(canvasBitmap)
        canvas.drawColor(Color.BLACK)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        val dstRect = Rect(0, 0, newW, newH)
        canvas.drawBitmap(src, null, dstRect, paint)

        return LetterboxResult(
            bitmap = canvasBitmap,
            contentWidth = newW,
            contentHeight = newH,
            scale = scale
        )
    }

    /**
     * Converts an ARGB_8888 [bitmap] to an NCHW RGB FloatBuffer normalized by
     * `((channel / 255f) - mean[c]) / std[c]`.
     */
    fun bitmapToChwFloatBuffer(
        bitmap: Bitmap,
        mean: FloatArray,
        std: FloatArray
    ): FloatBuffer {
        val width = bitmap.width
        val height = bitmap.height
        val area = width * height
        val pixels = IntArray(area)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

        val buffer = FloatBuffer.allocate(3 * area)
        val rOffset = 0
        val gOffset = area
        val bOffset = 2 * area

        val rMean = mean[0]
        val gMean = mean[1]
        val bMean = mean[2]
        val invRStd = 1f / std[0]
        val invGStd = 1f / std[1]
        val invBStd = 1f / std[2]

        for (i in 0 until area) {
            val px = pixels[i]
            val r = ((px shr 16) and 0xFF) / 255f
            val g = ((px shr 8) and 0xFF) / 255f
            val b = (px and 0xFF) / 255f

            buffer.put(rOffset + i, (r - rMean) * invRStd)
            buffer.put(gOffset + i, (g - gMean) * invGStd)
            buffer.put(bOffset + i, (b - bMean) * invBStd)
        }
        buffer.rewind()
        return buffer
    }
}
