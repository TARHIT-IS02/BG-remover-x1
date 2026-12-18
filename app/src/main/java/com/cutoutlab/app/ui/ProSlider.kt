package com.cutoutlab.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * Refined studio slider with pill track, glowing circular thumb, and round minus/plus steppers.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProSlider(
    label: String,
    value: Int,
    valueRange: IntRange,
    unitSuffix: String,
    enabled: Boolean = true,
    onValueChange: (Int) -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    val surfaceVar = MaterialTheme.colorScheme.surfaceVariant
    val outline = MaterialTheme.colorScheme.outline
    val fg = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (enabled) fg else muted
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (enabled && value != 0) accent.copy(alpha = 0.16f) else surfaceVar)
                    .border(
                        width = 1.dp,
                        color = if (enabled && value != 0) accent.copy(alpha = 0.45f) else outline,
                        shape = RoundedCornerShape(999.dp)
                    )
                    .padding(horizontal = 9.dp, vertical = 2.dp)
            ) {
                Text(
                    text = if (value > 0 && valueRange.first < 0) "+$value$unitSuffix" else "$value$unitSuffix",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (enabled) accent else muted
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val canDec = enabled && value > valueRange.first
            val canInc = enabled && value < valueRange.last

            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(if (canDec) surfaceVar else surfaceVar.copy(alpha = 0.45f))
                    .border(1.dp, if (canDec) outline else outline.copy(alpha = 0.5f), CircleShape)
                    .clickable(enabled = canDec) {
                        onValueChange((value - 1).coerceAtLeast(valueRange.first))
                    },
                contentAlignment = Alignment.Center
            ) {
                MinusIcon(
                    color = if (canDec) fg else fg.copy(alpha = 0.28f),
                    modifier = Modifier.size(14.dp)
                )
            }

            Slider(
                value = value.toFloat(),
                onValueChange = { onValueChange(it.roundToInt().coerceIn(valueRange.first, valueRange.last)) },
                valueRange = valueRange.first.toFloat()..valueRange.last.toFloat(),
                enabled = enabled,
                modifier = Modifier.weight(1f),
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = accent,
                    inactiveTrackColor = outline.copy(alpha = 0.9f),
                    disabledActiveTrackColor = muted.copy(alpha = 0.35f),
                    disabledInactiveTrackColor = outline.copy(alpha = 0.4f)
                ),
                thumb = {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .shadow(
                                elevation = if (enabled) 4.dp else 0.dp,
                                shape = CircleShape,
                                clip = false
                            )
                            .clip(CircleShape)
                            .background(Color.White)
                            .border(
                                width = 2.5.dp,
                                color = if (enabled) accent else muted.copy(alpha = 0.5f),
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (enabled) accent else muted.copy(alpha = 0.5f))
                        )
                    }
                },
                track = { sliderState ->
                    SliderDefaults.Track(
                        sliderState = sliderState,
                        modifier = Modifier.height(6.dp),
                        thumbTrackGapSize = 0.dp,
                        drawStopIndicator = null,
                        colors = SliderDefaults.colors(
                            activeTrackColor = accent,
                            inactiveTrackColor = outline.copy(alpha = 0.85f),
                            disabledActiveTrackColor = muted.copy(alpha = 0.35f),
                            disabledInactiveTrackColor = outline.copy(alpha = 0.4f)
                        )
                    )
                }
            )

            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(if (canInc) surfaceVar else surfaceVar.copy(alpha = 0.45f))
                    .border(1.dp, if (canInc) outline else outline.copy(alpha = 0.5f), CircleShape)
                    .clickable(enabled = canInc) {
                        onValueChange((value + 1).coerceAtMost(valueRange.last))
                    },
                contentAlignment = Alignment.Center
            ) {
                PlusIcon(
                    color = if (canInc) fg else fg.copy(alpha = 0.28f),
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}
