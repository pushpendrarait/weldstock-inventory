package com.weldstock.inventory.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun WeldIconSearch(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val stroke = Stroke(width = this.size.minDimension * 0.12f, cap = StrokeCap.Round)
        val r = this.size.minDimension * 0.30f
        val cx = this.size.width * 0.42f
        val cy = this.size.height * 0.42f
        drawCircle(color = tint, radius = r, center = Offset(cx, cy), style = stroke)
        drawLine(
            color = tint,
            start = Offset(cx + r * 0.72f, cy + r * 0.72f),
            end = Offset(this.size.width * 0.85f, this.size.height * 0.85f),
            strokeWidth = stroke.width,
            cap = StrokeCap.Round
        )
    }
}

@Composable
fun WeldIconGear(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f
        val cy = h / 2f
        val strokeW = w * 0.11f
        drawCircle(color = tint, radius = w * 0.28f, center = Offset(cx, cy), style = Stroke(width = strokeW))
        drawCircle(color = tint, radius = w * 0.11f, center = Offset(cx, cy))
        for (i in 0 until 6) {
            val angle = Math.toRadians((i * 60).toDouble())
            val sx = cx + (w * 0.30f * kotlin.math.cos(angle)).toFloat()
            val sy = cy + (h * 0.30f * kotlin.math.sin(angle)).toFloat()
            val ex = cx + (w * 0.43f * kotlin.math.cos(angle)).toFloat()
            val ey = cy + (h * 0.43f * kotlin.math.sin(angle)).toFloat()
            drawLine(color = tint, start = Offset(sx, sy), end = Offset(ex, ey), strokeWidth = strokeW, cap = StrokeCap.Round)
        }
    }
}

@Composable
fun WeldIconLogout(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = w * 0.11f
        val path = Path().apply {
            moveTo(w * 0.52f, h * 0.18f)
            lineTo(w * 0.22f, h * 0.18f)
            lineTo(w * 0.22f, h * 0.82f)
            lineTo(w * 0.52f, h * 0.82f)
        }
        drawPath(path, color = tint, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawLine(color = tint, start = Offset(w * 0.42f, h * 0.5f), end = Offset(w * 0.85f, h * 0.5f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(color = tint, start = Offset(w * 0.68f, h * 0.33f), end = Offset(w * 0.85f, h * 0.5f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(color = tint, start = Offset(w * 0.68f, h * 0.67f), end = Offset(w * 0.85f, h * 0.5f), strokeWidth = sw, cap = StrokeCap.Round)
    }
}

@Composable
fun WeldIconBack(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = w * 0.12f
        drawLine(color = tint, start = Offset(w * 0.82f, h * 0.5f), end = Offset(w * 0.20f, h * 0.5f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(color = tint, start = Offset(w * 0.46f, h * 0.24f), end = Offset(w * 0.20f, h * 0.5f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(color = tint, start = Offset(w * 0.46f, h * 0.76f), end = Offset(w * 0.20f, h * 0.5f), strokeWidth = sw, cap = StrokeCap.Round)
    }
}

@Composable
fun WeldIconGrid(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val box = w * 0.34f
        val r = CornerRadius(w * 0.08f, w * 0.08f)
        drawRoundRect(color = tint, topLeft = Offset(w * 0.12f, h * 0.12f), size = Size(box, box), cornerRadius = r)
        drawRoundRect(color = tint, topLeft = Offset(w * 0.54f, h * 0.12f), size = Size(box, box), cornerRadius = r)
        drawRoundRect(color = tint, topLeft = Offset(w * 0.12f, h * 0.54f), size = Size(box, box), cornerRadius = r)
        drawRoundRect(color = tint, topLeft = Offset(w * 0.54f, h * 0.54f), size = Size(box, box), cornerRadius = r)
    }
}

@Composable
fun WeldIconCart(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = w * 0.10f
        val path = Path().apply {
            moveTo(w * 0.10f, h * 0.20f)
            lineTo(w * 0.25f, h * 0.20f)
            lineTo(w * 0.35f, h * 0.64f)
            lineTo(w * 0.80f, h * 0.64f)
            lineTo(w * 0.88f, h * 0.32f)
            lineTo(w * 0.29f, h * 0.32f)
        }
        drawPath(path, color = tint, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(color = tint, radius = w * 0.075f, center = Offset(w * 0.39f, h * 0.80f))
        drawCircle(color = tint, radius = w * 0.075f, center = Offset(w * 0.74f, h * 0.80f))
    }
}

@Composable
fun WeldIconLedger(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = w * 0.10f
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.18f, h * 0.12f),
            size = Size(w * 0.64f, h * 0.76f),
            cornerRadius = CornerRadius(w * 0.10f, w * 0.10f),
            style = Stroke(width = sw)
        )
        drawLine(color = tint, start = Offset(w * 0.32f, h * 0.34f), end = Offset(w * 0.68f, h * 0.34f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(color = tint, start = Offset(w * 0.32f, h * 0.50f), end = Offset(w * 0.68f, h * 0.50f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(color = tint, start = Offset(w * 0.32f, h * 0.66f), end = Offset(w * 0.56f, h * 0.66f), strokeWidth = sw, cap = StrokeCap.Round)
    }
}

@Composable
fun WeldIconCamera(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = w * 0.10f
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.12f, h * 0.28f),
            size = Size(w * 0.76f, h * 0.54f),
            cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
            style = Stroke(width = sw)
        )
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.35f, h * 0.16f),
            size = Size(w * 0.30f, h * 0.12f),
            cornerRadius = CornerRadius(w * 0.05f, w * 0.05f)
        )
        drawCircle(color = tint, radius = w * 0.15f, center = Offset(w * 0.50f, h * 0.55f), style = Stroke(width = sw))
    }
}

@Composable
fun WeldIconTrash(tint: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = w * 0.10f
        drawLine(color = tint, start = Offset(w * 0.20f, h * 0.28f), end = Offset(w * 0.80f, h * 0.28f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(color = tint, start = Offset(w * 0.38f, h * 0.18f), end = Offset(w * 0.62f, h * 0.18f), strokeWidth = sw, cap = StrokeCap.Round)
        val body = Path().apply {
            moveTo(w * 0.27f, h * 0.30f)
            lineTo(w * 0.32f, h * 0.82f)
            lineTo(w * 0.68f, h * 0.82f)
            lineTo(w * 0.73f, h * 0.30f)
        }
        drawPath(body, color = tint, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun WeldIconCheck(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = w * 0.13f
        val path = Path().apply {
            moveTo(w * 0.20f, h * 0.52f)
            lineTo(w * 0.42f, h * 0.74f)
            lineTo(w * 0.82f, h * 0.28f)
        }
        drawPath(path, color = tint, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun WeldIconCategory(iconKey: String, tint: Color, modifier: Modifier = Modifier, size: Dp = 28.dp) {
    val key = iconKey.lowercase()
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = w * 0.095f
        when {
            key.contains("wire") -> {
                // MIG/TIG Filler Wire Spool
                drawCircle(color = tint, radius = w * 0.36f, center = Offset(w * 0.5f, h * 0.5f), style = Stroke(width = sw))
                drawCircle(color = tint, radius = w * 0.22f, center = Offset(w * 0.5f, h * 0.5f), style = Stroke(width = sw * 0.75f))
                drawCircle(color = tint, radius = w * 0.08f, center = Offset(w * 0.5f, h * 0.5f))
            }
            key.contains("disc") || key.contains("grinding") || key.contains("cutting") -> {
                // Grinding / Cutting Disc
                drawCircle(color = tint, radius = w * 0.38f, center = Offset(w * 0.5f, h * 0.5f), style = Stroke(width = sw))
                drawCircle(color = tint, radius = w * 0.12f, center = Offset(w * 0.5f, h * 0.5f), style = Stroke(width = sw))
                drawLine(color = tint, start = Offset(w * 0.5f, h * 0.15f), end = Offset(w * 0.5f, h * 0.33f), strokeWidth = sw * 0.8f)
                drawLine(color = tint, start = Offset(w * 0.5f, h * 0.67f), end = Offset(w * 0.5f, h * 0.85f), strokeWidth = sw * 0.8f)
                drawLine(color = tint, start = Offset(w * 0.15f, h * 0.5f), end = Offset(w * 0.33f, h * 0.5f), strokeWidth = sw * 0.8f)
                drawLine(color = tint, start = Offset(w * 0.67f, h * 0.5f), end = Offset(w * 0.85f, h * 0.5f), strokeWidth = sw * 0.8f)
            }
            key.contains("shield") || key.contains("safety") || key.contains("helmet") -> {
                // Welding Helmet / Safety Shield
                val shield = Path().apply {
                    moveTo(w * 0.5f, h * 0.12f)
                    lineTo(w * 0.82f, h * 0.26f)
                    lineTo(w * 0.76f, h * 0.62f)
                    lineTo(w * 0.5f, h * 0.88f)
                    lineTo(w * 0.24f, h * 0.62f)
                    lineTo(w * 0.18f, h * 0.26f)
                    close()
                }
                drawPath(shield, color = tint, style = Stroke(width = sw, join = StrokeJoin.Round))
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.31f, h * 0.36f),
                    size = Size(w * 0.38f, h * 0.16f),
                    cornerRadius = CornerRadius(w * 0.06f, w * 0.06f)
                )
            }
            key.contains("cable") || key.contains("holder") -> {
                // Electrode Holder & Cable Clamp
                drawLine(color = tint, start = Offset(w * 0.16f, h * 0.80f), end = Offset(w * 0.55f, h * 0.42f), strokeWidth = sw * 1.25f, cap = StrokeCap.Round)
                drawLine(color = tint, start = Offset(w * 0.55f, h * 0.42f), end = Offset(w * 0.82f, h * 0.28f), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(color = tint, start = Offset(w * 0.55f, h * 0.42f), end = Offset(w * 0.72f, h * 0.16f), strokeWidth = sw, cap = StrokeCap.Round)
            }
            key.contains("gauge") || key.contains("gas") || key.contains("torch") -> {
                // Gas Regulator Flowmeter Gauge
                drawCircle(color = tint, radius = w * 0.36f, center = Offset(w * 0.5f, h * 0.46f), style = Stroke(width = sw))
                drawLine(color = tint, start = Offset(w * 0.5f, h * 0.46f), end = Offset(w * 0.68f, h * 0.28f), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(color = tint, start = Offset(w * 0.5f, h * 0.82f), end = Offset(w * 0.5f, h * 0.92f), strokeWidth = sw * 1.3f, cap = StrokeCap.Round)
            }
            else -> {
                // Welding Electrode Stick + Arc Spark
                drawLine(color = tint, start = Offset(w * 0.20f, h * 0.80f), end = Offset(w * 0.68f, h * 0.32f), strokeWidth = sw * 1.35f, cap = StrokeCap.Round)
                drawCircle(color = Color(0xFFF59E0B), radius = w * 0.09f, center = Offset(w * 0.76f, h * 0.24f))
                drawLine(color = Color(0xFFF59E0B), start = Offset(w * 0.76f, h * 0.08f), end = Offset(w * 0.76f, h * 0.16f), strokeWidth = sw * 0.8f, cap = StrokeCap.Round)
                drawLine(color = Color(0xFFF59E0B), start = Offset(w * 0.86f, h * 0.24f), end = Offset(w * 0.94f, h * 0.24f), strokeWidth = sw * 0.8f, cap = StrokeCap.Round)
            }
        }
    }
}

@Composable
fun WeldIconEdit(tint: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = this.size.minDimension * 0.11f
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val p = Path().apply {
            moveTo(w * 0.68f, h * 0.16f)
            lineTo(w * 0.84f, h * 0.32f)
            lineTo(w * 0.34f, h * 0.82f)
            lineTo(w * 0.16f, h * 0.84f)
            lineTo(w * 0.18f, h * 0.66f)
            close()
        }
        drawPath(path = p, color = tint, style = stroke)
        drawLine(color = tint, start = Offset(w * 0.56f, h * 0.28f), end = Offset(w * 0.72f, h * 0.44f), strokeWidth = sw, cap = StrokeCap.Round)
    }
}

@Composable
fun WeldIconDepot(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = this.size.minDimension * 0.10f
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val roof = Path().apply {
            moveTo(w * 0.12f, h * 0.42f)
            lineTo(w * 0.50f, h * 0.16f)
            lineTo(w * 0.88f, h * 0.42f)
        }
        drawPath(path = roof, color = tint, style = stroke)
        drawRect(color = tint, topLeft = Offset(w * 0.18f, h * 0.42f), size = Size(w * 0.64f, h * 0.42f), style = stroke)
        drawRect(color = tint, topLeft = Offset(w * 0.36f, h * 0.56f), size = Size(w * 0.28f, h * 0.28f), style = stroke)
    }
}
