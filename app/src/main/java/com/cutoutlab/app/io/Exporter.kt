package com.cutoutlab.app.io

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

enum class ExportFormat(
    val label: String,
    val extension: String,
    val mimeType: String,
    val supportsAlpha: Boolean
) {
    PNG("PNG", "png", "image/png", true),
    JPG("JPG", "jpg", "image/jpeg", false),
    WEBP("WebP", "webp", "image/webp", true)
}

enum class ExportResolution(
    val label: String,
    val maxLongSidePx: Int?
) {
    ORIGINAL("Original", null),
    FHD_1080("1080", 1080),
    RES_2048("2048", 2048),
    UHD_4K("4K", 3840)
}

object Exporter {

    fun computeOutputDimensions(
        srcWidth: Int,
        srcHeight: Int,
        resolution: ExportResolution
    ): Pair<Int, Int> {
        val targetLong = resolution.maxLongSidePx ?: return srcWidth to srcHeight
        val currentLong = maxOf(srcWidth, srcHeight)
        if (currentLong <= 0) return srcWidth to srcHeight
        val scale = targetLong.toFloat() / currentLong.toFloat()
        val outW = (srcWidth * scale).toInt().coerceAtLeast(1)
        val outH = (srcHeight * scale).toInt().coerceAtLeast(1)
        return outW to outH
    }

    private fun prepareExportBitmap(
        src: Bitmap,
        format: ExportFormat,
        resolution: ExportResolution
    ): Bitmap {
        val (targetW, targetH) = computeOutputDimensions(src.width, src.height, resolution)
        val scaled = if (targetW != src.width || targetH != src.height) {
            Bitmap.createScaledBitmap(src, targetW, targetH, true)
        } else {
            src
        }
        return if (!format.supportsAlpha) {
            val flattened = Bitmap.createBitmap(scaled.width, scaled.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(flattened)
            canvas.drawColor(Color.WHITE)
            canvas.drawBitmap(scaled, 0f, 0f, null)
            if (scaled !== src) scaled.recycle()
            flattened
        } else {
            scaled
        }
    }

    private fun compressBitmap(bitmap: Bitmap, format: ExportFormat, out: java.io.OutputStream) {
        val ok = when (format) {
            ExportFormat.PNG -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            ExportFormat.JPG -> bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
            ExportFormat.WEBP -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, out)
                } else {
                    @Suppress("DEPRECATION")
                    bitmap.compress(Bitmap.CompressFormat.WEBP, 95, out)
                }
            }
        }
        if (!ok) {
            error("Failed to encode ${format.label}.")
        }
    }

    suspend fun saveToMediaStore(
        context: Context,
        bitmap: Bitmap,
        format: ExportFormat = ExportFormat.PNG,
        resolution: ExportResolution = ExportResolution.ORIGINAL,
        displayNamePrefix: String = "cutout"
    ): String = withContext(Dispatchers.IO) {
        val filename = "${displayNamePrefix}_${resolution.label.lowercase()}_${System.currentTimeMillis()}.${format.extension}"
        val resolver = context.contentResolver
        val exportBmp = prepareExportBitmap(bitmap, format, resolution)

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                    put(MediaStore.Images.Media.MIME_TYPE, format.mimeType)
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/CutOutLab")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("Failed to create MediaStore entry.")
                try {
                    resolver.openOutputStream(uri)?.use { out ->
                        compressBitmap(exportBmp, format, out)
                    } ?: error("Failed to open output stream.")
                    val doneValues = ContentValues().apply {
                        put(MediaStore.Images.Media.IS_PENDING, 0)
                    }
                    resolver.update(uri, doneValues, null, null)
                    "Pictures/CutOutLab/$filename (${exportBmp.width}×${exportBmp.height})"
                } catch (e: Exception) {
                    resolver.delete(uri, null, null)
                    throw e
                }
            } else {
                @Suppress("DEPRECATION")
                val picturesDir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                    "CutOutLab"
                )
                if (!picturesDir.exists()) {
                    picturesDir.mkdirs()
                }
                val outFile = File(picturesDir, filename)
                FileOutputStream(outFile).use { out ->
                    compressBitmap(exportBmp, format, out)
                }
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                    put(MediaStore.Images.Media.MIME_TYPE, format.mimeType)
                    @Suppress("DEPRECATION")
                    put(MediaStore.Images.Media.DATA, outFile.absolutePath)
                }
                resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                "Pictures/CutOutLab/$filename (${exportBmp.width}×${exportBmp.height})"
            }
        } finally {
            if (exportBmp !== bitmap) {
                exportBmp.recycle()
            }
        }
    }

    suspend fun createShareIntent(
        context: Context,
        bitmap: Bitmap,
        format: ExportFormat = ExportFormat.PNG,
        resolution: ExportResolution = ExportResolution.ORIGINAL
    ): Intent = withContext(Dispatchers.IO) {
        val shareDir = File(context.cacheDir, "shared")
        if (!shareDir.exists()) {
            shareDir.mkdirs()
        }
        val outFile = File(shareDir, "cutout_share.${format.extension}")
        val exportBmp = prepareExportBitmap(bitmap, format, resolution)
        try {
            FileOutputStream(outFile).use { out ->
                compressBitmap(exportBmp, format, out)
            }
        } finally {
            if (exportBmp !== bitmap) {
                exportBmp.recycle()
            }
        }
        val contentUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            outFile
        )
        Intent(Intent.ACTION_SEND).apply {
            type = format.mimeType
            putExtra(Intent.EXTRA_STREAM, contentUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
