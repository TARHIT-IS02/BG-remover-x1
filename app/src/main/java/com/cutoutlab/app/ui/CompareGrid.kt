package com.cutoutlab.app.ui

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cutoutlab.app.vm.CompareItemStatus
import com.cutoutlab.app.vm.CompareResult
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.ceil

@Composable
fun CheckerboardBackground(modifier: Modifier = Modifier) {
    val isDark = isSystemInDarkTheme()
    val light = if (isDark) Color(0xFF232730) else Color(0xFFECEEF2)
    val dark = if (isDark) Color(0xFF191C23) else Color(0xFFD8DCE3)
    Canvas(modifier = modifier) {
        val tile = 11.dp.toPx()
        val cols = ceil(size.width / tile).toInt()
        val rows = ceil(size.height / tile).toInt()
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                drawRect(
                    color = if ((r + c) % 2 == 0) light else dark,
                    topLeft = Offset(c * tile, r * tile),
                    size = Size(tile + 0.5f, tile + 0.5f)
                )
            }
        }
    }
}

@Composable
fun CompareGrid(
    results: List<CompareResult>,
    imageAspect: Float,
    onItemClick: (CompareResult) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cardAspect = imageAspect.coerceIn(0.5f, 2.1f)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Compare cutouts",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${results.count { it.status == CompareItemStatus.DONE }}/${results.size} complete · tap to expand",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            OutlinedButton(
                onClick = onClose,
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Back")
            }
        }

        if (results.size == 1) {
            CompareCell(
                item = results.first(),
                cardAspect = cardAspect,
                onClick = { onItemClick(results.first()) },
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            val rows = results.chunked(2)
            for (rowItems in rows) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    for (item in rowItems) {
                        CompareCell(
                            item = item,
                            cardAspect = cardAspect,
                            onClick = { onItemClick(item) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (rowItems.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun CompareCell(
    item: CompareResult,
    cardAspect: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(16.dp)
    val ok = item.status == CompareItemStatus.DONE && item.bitmap != null

    val borderColor = when (item.status) {
        CompareItemStatus.RUNNING -> MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
        CompareItemStatus.DONE -> MaterialTheme.colorScheme.outline
        CompareItemStatus.ERROR -> MaterialTheme.colorScheme.error.copy(alpha = 0.6f)
        CompareItemStatus.QUEUED -> MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)
    }

    Column(
        modifier = modifier
            .clip(shape)
            .border(1.dp, borderColor, shape)
            .background(MaterialTheme.colorScheme.surface)
            .clickable(enabled = ok, onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(cardAspect),
            contentAlignment = Alignment.Center
        ) {
            Crossfade(
                targetState = item.status,
                animationSpec = tween(durationMillis = 360),
                label = "compareCardReveal"
            ) { status ->
                when (status) {
                    CompareItemStatus.DONE -> {
                        val bmp = item.bitmap
                        if (bmp != null) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                CheckerboardBackground(modifier = Modifier.fillMaxSize())
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = item.label,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize()
                                )
                                // Crisp top-right inference time badge
                                item.maskResult?.let { m ->
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(8.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color.Black.copy(alpha = 0.62f))
                                            .padding(horizontal = 7.dp, vertical = 3.dp)
                                    ) {
                                        Text(
                                            text = "${m.inferenceMs} ms",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White
                                        )
                                    }
                                }
                            }
                        }
                    }

                    CompareItemStatus.RUNNING -> {
                        FlowShimmerCard(
                            startedAtMs = item.startedAtMs,
                            estimatedTotalMs = item.estimatedTotalMs,
                            statusText = item.progressText,
                            isQueued = false
                        )
                    }

                    CompareItemStatus.QUEUED -> {
                        FlowShimmerCard(
                            startedAtMs = 0L,
                            estimatedTotalMs = item.estimatedTotalMs,
                            statusText = "Queued",
                            isQueued = true
                        )
                    }

                    CompareItemStatus.ERROR -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = item.error ?: "Failed",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                val dotColor = when (item.status) {
                    CompareItemStatus.DONE -> ReadyGreen
                    CompareItemStatus.RUNNING -> MaterialTheme.colorScheme.primary
                    CompareItemStatus.QUEUED -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    CompareItemStatus.ERROR -> MaterialTheme.colorScheme.error
                }
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            val rightText = when (item.status) {
                CompareItemStatus.DONE -> item.maskResult?.let { "${it.width}×${it.height}" } ?: "Done"
                CompareItemStatus.RUNNING -> "Running"
                CompareItemStatus.QUEUED -> "Waiting"
                CompareItemStatus.ERROR -> "Error"
            }
            Text(
                text = rightText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Google Flow-style progressive shimmer card with top-right live timer & percent badge.
 */
@Composable
private fun FlowShimmerCard(
    startedAtMs: Long,
    estimatedTotalMs: Long,
    statusText: String,
    isQueued: Boolean
) {
    var elapsedMs by remember(startedAtMs, isQueued) { mutableLongStateOf(0L) }
    LaunchedEffect(startedAtMs, isQueued) {
        if (!isQueued && startedAtMs > 0L) {
            while (true) {
                elapsedMs = (SystemClock.elapsedRealtime() - startedAtMs).coerceAtLeast(0L)
                delay(80L)
            }
        }
    }

    val progress = if (isQueued || estimatedTotalMs <= 0L) {
        0f
    } else {
        (elapsedMs.toFloat() / estimatedTotalMs.toFloat()).coerceIn(0.04f, 0.96f)
    }
    val pct = (progress * 100f).toInt()

    val transition = rememberInfiniteTransition(label = "flowShimmer")
    val shift by transition.animateFloat(
        initialValue = -300f,
        targetValue = 900f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmerShift"
    )

    val isDark = isSystemInDarkTheme()
    val base = if (isDark) Color(0xFF151821) else Color(0xFFE6E9F0)
    val glow = if (isDark) Color(0xFF252D45) else Color(0xFFD0D9F2)
    val brush = Brush.linearGradient(
        colors = listOf(base, glow, base),
        start = Offset(shift, shift * 0.4f),
        end = Offset(shift + 380f, shift * 0.4f + 280f)
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(brush)
            .padding(10.dp)
    ) {
        // Top-right corner live timer & percentage badge (Google Flow style)
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.Black.copy(alpha = 0.56f))
                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Text(
                text = if (isQueued) {
                    String.format(Locale.US, "~%.1fs", estimatedTotalMs / 1000f)
                } else {
                    String.format(Locale.US, "%d%% · %.1fs", pct, elapsedMs / 1000f)
                },
                style = MaterialTheme.typography.labelSmall,
                color = Color.White
            )
        }

        // Bottom stage label + sleek progress bar
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelSmall,
                color = if (isDark) Color.White.copy(alpha = 0.85f) else Color(0xFF1D2433),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            LinearProgressIndicator(
                progress = { if (isQueued) 0f else progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(999.dp)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = if (isDark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.12f)
            )
        }
    }
}

@Composable
fun CompareFullscreenView(
    item: CompareResult,
    imageAspect: Float,
    onSave: (Bitmap) -> Unit,
    onShare: (Bitmap) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bmp = item.bitmap ?: return
    val shape = RoundedCornerShape(16.dp)
    val cardAspect = imageAspect.coerceIn(0.45f, 2.2f)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                item.maskResult?.let { m ->
                    Text(
                        text = "load ${m.loadMs} ms · infer ${m.inferenceMs} ms · ${m.width}×${m.height}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            OutlinedButton(
                onClick = onClose,
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Close")
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(cardAspect)
                .clip(shape)
                .border(1.dp, MaterialTheme.colorScheme.outline, shape),
            contentAlignment = Alignment.Center
        ) {
            CheckerboardBackground(modifier = Modifier.fillMaxSize())
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = item.label,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = { onShare(bmp) },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Text("Share")
            }
            Button(
                onClick = { onSave(bmp) },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1.4f)
                    .height(48.dp)
            ) {
                Text("Save")
            }
        }
    }
}
