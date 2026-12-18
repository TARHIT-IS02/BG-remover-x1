package com.cutoutlab.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * Pro editor slider with circular thumb, crisp track, and round minus/plus stepper buttons.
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

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = fg
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(surfaceVar)
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(
                    text = if (value > 0 && valueRange.first < 0) "+$value$unitSuffix" else "$value$unitSuffix",
                    style = MaterialTheme.typography.labelSmall,
                    color = accent
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(surfaceVar)
                    .border(1.dp, outline, CircleShape)
                    .clickable(enabled = enabled && value > valueRange.first) {
                        onValueChange((value - 1).coerceAtLeast(valueRange.first))
                    },
                contentAlignment = Alignment.Center
            ) {
                MinusIcon(
                    color = if (enabled && value > valueRange.first) fg else fg.copy(alpha = 0.3f),
                    modifier = Modifier.size(16.dp)
                )
            }

            Slider(
                value = value.toFloat(),
                onValueChange = { onValueChange(it.roundToInt().coerceIn(valueRange.first, valueRange.last)) },
                valueRange = valueRange.first.toFloat()..valueRange.last.toFloat(),
                enabled = enabled,
                modifier = Modifier.weight(1f),
                colors = SliderDefaults.colors(
                    thumbColor = accent,
                    activeTrackColor = accent,
                    inactiveTrackColor = outline
                ),
                thumb = {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onPrimary)
                            .border(3.dp, accent, CircleShape)
                    )
                }
            )

            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(surfaceVar)
                    .border(1.dp, outline, CircleShape)
                    .clickable(enabled = enabled && value < valueRange.last) {
                        onValueChange((value + 1).coerceAtMost(valueRange.last))
                    },
                contentAlignment = Alignment.Center
            ) {
                PlusIcon(
                    color = if (enabled && value < valueRange.last) fg else fg.copy(alpha = 0.3f),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}
