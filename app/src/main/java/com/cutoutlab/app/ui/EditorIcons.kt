package com.cutoutlab.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

@Composable
fun HomeIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val s = 1.9.dp.toPx()
        val w = size.width
        val h = size.height
        val roof = Path().apply {
            moveTo(w * 0.14f, h * 0.48f)
            lineTo(w * 0.50f, h * 0.16f)
            lineTo(w * 0.86f, h * 0.48f)
        }
        drawPath(roof, color, style = Stroke(s, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val body = Path().apply {
            moveTo(w * 0.24f, h * 0.45f)
            lineTo(w * 0.24f, h * 0.84f)
            lineTo(w * 0.76f, h * 0.84f)
            lineTo(w * 0.76f, h * 0.45f)
        }
        drawPath(body, color, style = Stroke(s, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun UndoIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val s = 1.9.dp.toPx()
        val w = size.width
        val h = size.height
        val arrow = Path().apply {
            moveTo(w * 0.36f, h * 0.22f)
            lineTo(w * 0.16f, h * 0.40f)
            lineTo(w * 0.36f, h * 0.58f)
        }
        drawPath(arrow, color, style = Stroke(s, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val curve = Path().apply {
            moveTo(w * 0.18f, h * 0.40f)
            lineTo(w * 0.62f, h * 0.40f)
            cubicTo(w * 0.84f, h * 0.40f, w * 0.84f, h * 0.76f, w * 0.56f, h * 0.76f)
            lineTo(w * 0.36f, h * 0.76f)
        }
        drawPath(curve, color, style = Stroke(s, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun RedoIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val s = 1.9.dp.toPx()
        val w = size.width
        val h = size.height
        val arrow = Path().apply {
            moveTo(w * 0.64f, h * 0.22f)
            lineTo(w * 0.84f, h * 0.40f)
            lineTo(w * 0.64f, h * 0.58f)
        }
        drawPath(arrow, color, style = Stroke(s, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val curve = Path().apply {
            moveTo(w * 0.82f, h * 0.40f)
            lineTo(w * 0.38f, h * 0.40f)
            cubicTo(w * 0.16f, h * 0.40f, w * 0.16f, h * 0.76f, w * 0.44f, h * 0.76f)
            lineTo(w * 0.64f, h * 0.76f)
        }
        drawPath(curve, color, style = Stroke(s, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun ModelsIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val s = 1.8.dp.toPx()
        val w = size.width
        val h = size.height
        val p1 = Path().apply {
            moveTo(w * 0.50f, h * 0.14f)
            lineTo(w * 0.86f, h * 0.34f)
            lineTo(w * 0.50f, h * 0.54f)
            lineTo(w * 0.14f, h * 0.34f)
            close()
        }
        val p2 = Path().apply {
            moveTo(w * 0.14f, h * 0.56f)
            lineTo(w * 0.50f, h * 0.76f)
            lineTo(w * 0.86f, h * 0.56f)
        }
        val p3 = Path().apply {
            moveTo(w * 0.14f, h * 0.72f)
            lineTo(w * 0.50f, h * 0.90f)
            lineTo(w * 0.86f, h * 0.72f)
        }
        drawPath(p1, color, style = Stroke(s, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(p2, color, style = Stroke(s, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(p3, color, style = Stroke(s, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun RefineIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val s = 1.8.dp.toPx()
        val w = size.width
        val h = size.height
        drawLine(color, Offset(w * 0.16f, h * 0.30f), Offset(w * 0.84f, h * 0.30f), s, cap = StrokeCap.Round)
        drawCircle(color, radius = w * 0.09f, center = Offset(w * 0.36f, h * 0.30f))
        drawLine(color, Offset(w * 0.16f, h * 0.56f), Offset(w * 0.84f, h * 0.56f), s, cap = StrokeCap.Round)
        drawCircle(color, radius = w * 0.09f, center = Offset(w * 0.68f, h * 0.56f))
        drawLine(color, Offset(w * 0.16f, h * 0.80f), Offset(w * 0.84f, h * 0.80f), s, cap = StrokeCap.Round)
        drawCircle(color, radius = w * 0.09f, center = Offset(w * 0.46f, h * 0.80f))
    }
}

@Composable
fun CropIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val s = 1.9.dp.toPx()
        val w = size.width
        val h = size.height
        val p1 = Path().apply {
            moveTo(w * 0.28f, h * 0.12f)
            lineTo(w * 0.28f, h * 0.72f)
            lineTo(w * 0.88f, h * 0.72f)
        }
        val p2 = Path().apply {
            moveTo(w * 0.12f, h * 0.28f)
            lineTo(w * 0.72f, h * 0.28f)
            lineTo(w * 0.72f, h * 0.88f)
        }
        drawPath(p1, color, style = Stroke(s, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(p2, color, style = Stroke(s, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun CompareIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val s = 1.8.dp.toPx()
        val w = size.width
        val h = size.height
        val cr = CornerRadius(2.dp.toPx())
        drawRoundRect(color, Offset(w * 0.14f, h * 0.14f), Size(w * 0.30f, h * 0.30f), cr, Stroke(s))
        drawRoundRect(color, Offset(w * 0.56f, h * 0.14f), Size(w * 0.30f, h * 0.30f), cr, Stroke(s))
        drawRoundRect(color, Offset(w * 0.14f, h * 0.56f), Size(w * 0.30f, h * 0.30f), cr, Stroke(s))
        drawRoundRect(color, Offset(w * 0.56f, h * 0.56f), Size(w * 0.30f, h * 0.30f), cr, Stroke(s))
    }
}

@Composable
fun ExportIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val s = 1.9.dp.toPx()
        val w = size.width
        val h = size.height
        drawLine(color, Offset(w * 0.50f, h * 0.16f), Offset(w * 0.50f, h * 0.64f), s, cap = StrokeCap.Round)
        val arrow = Path().apply {
            moveTo(w * 0.30f, h * 0.46f)
            lineTo(w * 0.50f, h * 0.66f)
            lineTo(w * 0.70f, h * 0.46f)
        }
        drawPath(arrow, color, style = Stroke(s, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val tray = Path().apply {
            moveTo(w * 0.18f, h * 0.66f)
            lineTo(w * 0.18f, h * 0.84f)
            lineTo(w * 0.82f, h * 0.84f)
            lineTo(w * 0.82f, h * 0.66f)
        }
        drawPath(tray, color, style = Stroke(s, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun MinusIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        drawLine(
            color = color,
            start = Offset(size.width * 0.24f, size.height * 0.5f),
            end = Offset(size.width * 0.76f, size.height * 0.5f),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}

@Composable
fun PlusIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val s = 2.dp.toPx()
        drawLine(color, Offset(size.width * 0.24f, size.height * 0.5f), Offset(size.width * 0.76f, size.height * 0.5f), s, StrokeCap.Round)
        drawLine(color, Offset(size.width * 0.5f, size.height * 0.24f), Offset(size.width * 0.5f, size.height * 0.76f), s, StrokeCap.Round)
    }
}

@Composable
fun CheckCircleIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val s = 2.dp.toPx()
        drawCircle(color = color, style = Stroke(width = s))
        val check = Path().apply {
            moveTo(size.width * 0.28f, size.height * 0.52f)
            lineTo(size.width * 0.44f, size.height * 0.68f)
            lineTo(size.width * 0.74f, size.height * 0.34f)
        }
        drawPath(check, color, style = Stroke(s, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun ImageGlyphIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val s = 1.9.dp.toPx()
        val w = size.width
        val h = size.height
        drawRoundRect(
            color = color,
            topLeft = Offset(s, s),
            size = Size(w - s * 2, h - s * 2),
            cornerRadius = CornerRadius(4.dp.toPx()),
            style = Stroke(width = s)
        )
        drawCircle(
            color = color,
            radius = size.minDimension * 0.08f,
            center = Offset(w * 0.33f, h * 0.35f)
        )
        val mountain = Path().apply {
            moveTo(w * 0.16f, h * 0.78f)
            lineTo(w * 0.44f, h * 0.52f)
            lineTo(w * 0.62f, h * 0.68f)
            lineTo(w * 0.74f, h * 0.56f)
            lineTo(w * 0.86f, h * 0.78f)
        }
        drawPath(mountain, color, style = Stroke(s, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun BrushIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val s = 1.8.dp.toPx()
        val w = size.width
        val h = size.height
        val handle = Path().apply {
            moveTo(w * 0.78f, h * 0.16f)
            lineTo(w * 0.44f, h * 0.56f)
        }
        drawPath(handle, color, style = Stroke(s * 1.15f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val tip = Path().apply {
            moveTo(w * 0.46f, h * 0.54f)
            cubicTo(w * 0.28f, h * 0.56f, w * 0.18f, h * 0.72f, w * 0.18f, h * 0.84f)
            cubicTo(w * 0.34f, h * 0.84f, w * 0.48f, h * 0.74f, w * 0.48f, h * 0.56f)
            close()
        }
        drawPath(tip, color, style = Stroke(s, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
