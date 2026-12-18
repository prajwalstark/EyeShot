package com.eyeshot.core.designsystem.diagram

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import com.eyeshot.core.designsystem.theme.EyeColors
import kotlin.math.abs

enum class GridType(val label: String) { NONE("Off"), THIRDS("Rule of thirds"), CENTER("Centre cross"), GOLDEN("Phi grid"), SQUARE("4×4 grid") }

/** Composition grid drawn over a preview or reference frame. */
@Composable
fun GridOverlay(type: GridType, modifier: Modifier = Modifier, color: Color = Color.White.copy(alpha = 0.45f)) {
    if (type == GridType.NONE) return
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        fun v(x: Float) = drawLine(color, Offset(x, 0f), Offset(x, h), 1.2f)
        fun hz(y: Float) = drawLine(color, Offset(0f, y), Offset(w, y), 1.2f)
        when (type) {
            GridType.THIRDS -> {
                v(w / 3); v(2 * w / 3); hz(h / 3); hz(2 * h / 3)
                listOf(w / 3, 2 * w / 3).forEach { x -> listOf(h / 3, 2 * h / 3).forEach { y -> drawCircle(EyeColors.Amber.copy(alpha = 0.7f), 4f, Offset(x, y)) } }
            }
            GridType.CENTER -> {
                val l = minOf(w, h) * 0.06f
                drawLine(color, Offset(w / 2 - l, h / 2), Offset(w / 2 + l, h / 2), 1.5f)
                drawLine(color, Offset(w / 2, h / 2 - l), Offset(w / 2, h / 2 + l), 1.5f)
                drawRect(color.copy(alpha = 0.25f), Offset(w * 0.05f, h * 0.05f), androidx.compose.ui.geometry.Size(w * 0.9f, h * 0.9f), style = Stroke(1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))))
            }
            GridType.GOLDEN -> { val a = 0.382f; v(w * a); v(w * (1 - a)); hz(h * a); hz(h * (1 - a)) }
            GridType.SQUARE -> for (i in 1..3) { v(w * i / 4f); hz(h * i / 4f) }
            GridType.NONE -> Unit
        }
    }
}

/**
 * Artificial-horizon indicator. [rollDeg] is the device roll; the line turns green within ±0.8°.
 */
@Composable
fun HorizonLevel(rollDeg: Float, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val c = Offset(size.width / 2, size.height / 2)
        val len = size.width * 0.32f
        val level = abs(rollDeg) < 0.8f
        val col = if (level) EyeColors.Success else EyeColors.Amber
        // fixed reference ticks
        drawLine(Color.White.copy(alpha = 0.5f), Offset(c.x - len - 24f, c.y), Offset(c.x - len - 6f, c.y), 2f)
        drawLine(Color.White.copy(alpha = 0.5f), Offset(c.x + len + 6f, c.y), Offset(c.x + len + 24f, c.y), 2f)
        rotate(-rollDeg, c) {
            drawLine(col, Offset(c.x - len, c.y), Offset(c.x - 14f, c.y), 2.5f)
            drawLine(col, Offset(c.x + 14f, c.y), Offset(c.x + len, c.y), 2.5f)
        }
        drawCircle(col, 5f, c, style = Stroke(2f))
    }
}
