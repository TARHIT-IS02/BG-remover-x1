package com.cutoutlab.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val LightColors = lightColorScheme(
    primary = Color(0xFF4461F2),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE9EDFF),
    onPrimaryContainer = Color(0xFF1A2A7A),
    secondary = Color(0xFF3E4554),
    onSecondary = Color(0xFFFFFFFF),
    background = Color(0xFFF3F4F7),
    onBackground = Color(0xFF111318),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF111318),
    surfaceVariant = Color(0xFFEBEEF3),
    onSurfaceVariant = Color(0xFF5D6575),
    outline = Color(0xFFDCDFE6),
    error = Color(0xFFD92D20),
    onError = Color(0xFFFFFFFF)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF6B84FF),
    onPrimary = Color(0xFF0A1026),
    primaryContainer = Color(0xFF1F2747),
    onPrimaryContainer = Color(0xFFD9E1FF),
    secondary = Color(0xFFB8C0D0),
    onSecondary = Color(0xFF14171F),
    background = Color(0xFF0D0F13),
    onBackground = Color(0xFFF0F2F7),
    surface = Color(0xFF161920),
    onSurface = Color(0xFFF0F2F7),
    surfaceVariant = Color(0xFF1F232C),
    onSurfaceVariant = Color(0xFF8E96A6),
    outline = Color(0xFF2B303C),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF2B0A0A)
)

private val AppTypography = Typography(
    titleLarge = TextStyle(
        fontSize = 20.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.1).sp
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold
    ),
    labelLarge = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 16.sp
    )
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp)
)

val ReadyGreen = Color(0xFF22C55E)
val MissingAmber = Color(0xFFF59E0B)

@Composable
fun CutOutLabTheme(content: @Composable () -> Unit) {
    val colors = if (isSystemInDarkTheme()) DarkColors else LightColors
    MaterialTheme(
        colorScheme = colors,
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}
