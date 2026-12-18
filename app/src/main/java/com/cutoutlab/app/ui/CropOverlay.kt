package com.cutoutlab.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.hypot

enum class CropAspect(val label: String, val ratio: Float?) {
    FREE("Free", null),
    SQUARE("1:1", 1f),
    PORTRAIT("4:5", 4f / 5f),
    WIDE("16:9", 16f / 9f)
}

private enum class DragHandle { NONE, TL, TR, BL, BR, MOVE }

@Composable
fun CropOverlay(
    imageAspect: Float,
    modifier: Modifier = Modifier,
    onLeftChange: (Float) -> Unit,
    onTopChange: (Float) -> Unit,
    onRightChange: (Float) -> Unit,
    onBottomChange: (Float) -> Unit,
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    activeAspect: CropAspect
) {
    var handle by remember { mutableStateOf(DragHandle.NONE) }
    val curLeft by rememberUpdatedState(left)
    val curTop by rememberUpdatedState(top)
    val curRight by rememberUpdatedState(right)
    val curBottom by rememberUpdatedState(bottom)
    val accent = MaterialTheme.colorScheme.primary
    val minSize = 0.12f

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(activeAspect, imageAspect) {
                detectDragGestures(
                    onDragStart = { start ->
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        val lPx = curLeft * w
                        val tPx = curTop * h
                        val rPx = curRight * w
                        val bPx = curBottom * h
                        val grab = 36.dp.toPx()

                        handle = when {
                            hypot(start.x - lPx, start.y - tPx) <= grab -> DragHandle.TL
                            hypot(start.x - rPx, start.y - tPx) <= grab -> DragHandle.TR
                            hypot(start.x - lPx, start.y - bPx) <= grab -> DragHandle.BL
                            hypot(start.x - rPx, start.y - bPx) <= grab -> DragHandle.BR
                            start.x in lPx..rPx && start.y in tPx..bPx -> DragHandle.MOVE
                            else -> DragHandle.NONE
                        }
                    },
                    onDragEnd = { handle = DragHandle.NONE },
                    onDragCancel = { handle = DragHandle.NONE },
                    onDrag = { change, drag ->
                        change.consume()
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        val dx = drag.x / w
                        val dy = drag.y / h

                        var nl = curLeft
                        var nt = curTop
                        var nr = curRight
                        var nb = curBottom

                        when (handle) {
                            DragHandle.TL -> {
                                nl = (curLeft + dx).coerceIn(0f, curRight - minSize)
                                nt = (curTop + dy).coerceIn(0f, curBottom - minSize)
                            }
                            DragHandle.TR -> {
                                nr = (curRight + dx).coerceIn(curLeft + minSize, 1f)
                                nt = (curTop + dy).coerceIn(0f, curBottom - minSize)
                            }
                            DragHandle.BL -> {
                                nl = (curLeft + dx).coerceIn(0f, curRight - minSize)
                                nb = (curBottom + dy).coerceIn(curTop + minSize, 1f)
                            }
                            DragHandle.BR -> {
                                nr = (curRight + dx).coerceIn(curLeft + minSize, 1f)
                                nb = (curBottom + dy).coerceIn(curTop + minSize, 1f)
                            }
                            DragHandle.MOVE -> {
                                val cw = curRight - curLeft
                                val ch = curBottom - curTop
                                nl = (curLeft + dx).coerceIn(0f, 1f - cw)
                                nt = (curTop + dy).coerceIn(0f, 1f - ch)
                                nr = nl + cw
                                nb = nt + ch
                            }
                            DragHandle.NONE -> Unit
                        }

                        if (activeAspect.ratio != null && handle != DragHandle.MOVE && handle != DragHandle.NONE) {
                            val normRatio = activeAspect.ratio / imageAspect.coerceAtLeast(0.01f)
                            val curW = (nr - nl).coerceAtLeast(minSize)
                            var targetH = curW / normRatio
                            if (targetH < minSize) {
                                targetH = minSize
                            }
                            if (handle == DragHandle.TL || handle == DragHandle.TR) {
                                nt = (nb - targetH).coerceIn(0f, nb - minSize)
                            } else {
                                nb = (nt + targetH).coerceIn(nt + minSize, 1f)
                            }
                            val actualH = nb - nt
                            val actualW = (actualH * normRatio).coerceIn(minSize, 1f)
                            if (handle == DragHandle.TL || handle == DragHandle.BL) {
                                nl = (nr - actualW).coerceIn(0f, nr - minSize)
                            } else {
                                nr = (nl + actualW).coerceIn(nl + minSize, 1f)
                            }
                        }

                        onLeftChange(nl)
                        onTopChange(nt)
                        onRightChange(nr)
                        onBottomChange(nb)
                    }
                )
            }
    ) {
        val w = size.width
        val h = size.height
        val l = left * w
        val t = top * h
        val r = right * w
        val b = bottom * h
        val maskColor = Color.Black.copy(alpha = 0.56f)

        // Darkened area outside crop box
        drawRect(maskColor, Offset(0f, 0f), Size(w, t))
        drawRect(maskColor, Offset(0f, b), Size(w, h - b))
        drawRect(maskColor, Offset(0f, t), Size(l, b - t))
        drawRect(maskColor, Offset(r, t), Size(w - r, b - t))

        // Crop border
        val stroke = 2.dp.toPx()
        drawRect(
            color = Color.White,
            topLeft = Offset(l, t),
            size = Size(r - l, b - t),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke)
        )

        // Rule of thirds guides
        val thirdW = (r - l) / 3f
        val thirdH = (b - t) / 3f
        val guideColor = Color.White.copy(alpha = 0.35f)
        drawLine(guideColor, Offset(l + thirdW, t), Offset(l + thirdW, b), strokeWidth = 1.dp.toPx())
        drawLine(guideColor, Offset(l + 2f * thirdW, t), Offset(l + 2f * thirdW, b), strokeWidth = 1.dp.toPx())
        drawLine(guideColor, Offset(l, t + thirdH), Offset(r, t + thirdH), strokeWidth = 1.dp.toPx())
        drawLine(guideColor, Offset(l, t + 2f * thirdH), Offset(r, t + 2f * thirdH), strokeWidth = 1.dp.toPx())

        // Corner handles
        val handleLen = 18.dp.toPx()
        val handleThick = 3.5.dp.toPx()
        // Top-left
        drawLine(accent, Offset(l, t), Offset(l + handleLen, t), strokeWidth = handleThick)
        drawLine(accent, Offset(l, t), Offset(l, t + handleLen), strokeWidth = handleThick)
        // Top-right
        drawLine(accent, Offset(r, t), Offset(r - handleLen, t), strokeWidth = handleThick)
        drawLine(accent, Offset(r, t), Offset(r, t + handleLen), strokeWidth = handleThick)
        // Bottom-left
        drawLine(accent, Offset(l, b), Offset(l + handleLen, b), strokeWidth = handleThick)
        drawLine(accent, Offset(l, b), Offset(l, b - handleLen), strokeWidth = handleThick)
        // Bottom-right
        drawLine(accent, Offset(r, b), Offset(r - handleLen, b), strokeWidth = handleThick)
        drawLine(accent, Offset(r, b), Offset(r, b - handleLen), strokeWidth = handleThick)
    }
}

@Composable
fun CropControlsPanel(
    activeAspect: CropAspect,
    onSelectAspect: (CropAspect) -> Unit,
    cropW: Int,
    cropH: Int,
    onApply: () -> Unit,
    onCancel: () -> Unit
) {
    SectionCard(title = "Crop · ${cropW}×${cropH} px") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CropAspect.entries.forEach { aspect ->
                val selected = aspect == activeAspect
                val shape = RoundedCornerShape(10.dp)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(shape)
                        .background(
                            if (selected) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                        )
                        .border(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outline,
                            shape = shape
                        )
                        .clickable { onSelectAspect(aspect) }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = aspect.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onCancel,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
            ) {
                Text("Cancel")
            }
            Button(
                onClick = onApply,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
            ) {
                Text("Apply crop")
            }
        }
    }
}

fun fitCropRectToAspect(
    imageAspect: Float,
    targetAspect: Float
): FloatArray {
    val normRatio = targetAspect / imageAspect.coerceAtLeast(0.01f)
    return if (normRatio >= 1f) {
        val h = (1f / normRatio).coerceIn(0.15f, 1f)
        val top = (1f - h) / 2f
        floatArrayOf(0f, top, 1f, top + h)
    } else {
        val w = normRatio.coerceIn(0.15f, 1f)
        val left = (1f - w) / 2f
        floatArrayOf(left, 0f, left + w, 1f)
    }
}
