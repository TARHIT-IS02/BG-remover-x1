package com.cutoutlab.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/**
 * Interactive manual masking brush overlay.
 * Shows a translucent red mask over background pixels (alpha < 128) when [showOverlay] is true,
 * and paints restore/erase strokes mapped precisely to normalized [0..1] image coordinates.
 */
@Composable
fun MaskBrushOverlay(
    overlayBitmap: Bitmap?,
    showOverlay: Boolean,
    brushRadiusPx: Int,
    imageWidth: Int,
    imageHeight: Int,
    onStrokeStart: () -> Unit,
    onStrokePoint: (normX: Float, normY: Float) -> Unit,
    onStrokeEnd: () -> Unit,
    modifier: Modifier = Modifier
) {
    var cursorPos by remember { mutableStateOf<Offset?>(null) }
    val curStart by rememberUpdatedState(onStrokeStart)
    val curPoint by rememberUpdatedState(onStrokePoint)
    val curEnd by rememberUpdatedState(onStrokeEnd)
    val curRadius by rememberUpdatedState(brushRadiusPx)
    val curImgW by rememberUpdatedState(imageWidth.coerceAtLeast(1))
    val curImgH by rememberUpdatedState(imageHeight.coerceAtLeast(1))

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    curStart()
                    curPoint((offset.x / w).coerceIn(0f, 1f), (offset.y / h).coerceIn(0f, 1f))
                    curEnd()
                }
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { start ->
                        cursorPos = start
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        curStart()
                        curPoint((start.x / w).coerceIn(0f, 1f), (start.y / h).coerceIn(0f, 1f))
                    },
                    onDragEnd = {
                        cursorPos = null
                        curEnd()
                    },
                    onDragCancel = {
                        cursorPos = null
                        curEnd()
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        val pos = change.position
                        cursorPos = pos
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        curPoint((pos.x / w).coerceIn(0f, 1f), (pos.y / h).coerceIn(0f, 1f))
                    }
                )
            }
    ) {
        if (showOverlay && overlayBitmap != null && !overlayBitmap.isRecycled) {
            drawImage(
                image = overlayBitmap.asImageBitmap(),
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(size.width.toInt(), size.height.toInt())
            )
        }
        val pos = cursorPos
        if (pos != null) {
            val scale = minOf(size.width / curImgW.toFloat(), size.height / curImgH.toFloat())
            val drawRadius = (curRadius * scale).coerceIn(10f, 120f)
            drawCircle(
                color = Color.White,
                radius = drawRadius,
                center = pos,
                style = Stroke(width = 2.dp.toPx())
            )
            drawCircle(
                color = Color(0x55EF4444),
                radius = drawRadius,
                center = pos
            )
        }
    }
}
