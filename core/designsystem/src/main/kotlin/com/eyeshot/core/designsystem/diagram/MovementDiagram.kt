package com.eyeshot.core.designsystem.diagram

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import com.eyeshot.core.designsystem.theme.EyeColors
import com.eyeshot.domain.model.AnimationKey
import com.eyeshot.domain.model.AnimationKey.*
import kotlin.math.*

/**
 * Plan-view (or side-view, for vertical moves and angles) diagram showing where the camera is,
 * where it travels, where it points and where the subject stands.
 */
@Composable
fun MovementDiagram(key: AnimationKey, modifier: Modifier = Modifier, playing: Boolean = true, periodMs: Int = 3600) {
    val t = if (playing) {
        val tr = rememberInfiniteTransition(label = "diagram")
        val v by tr.animateFloat(0f, 1f, infiniteRepeatable(tween(periodMs, easing = LinearEasing)), label = "t")
        v
    } else 0.35f
    Canvas(modifier.aspectRatio(16f / 9f)) { drawDiagram(key, t) }
}

@Composable
fun MovementDiagramAt(key: AnimationKey, t: Float, modifier: Modifier = Modifier) {
    Canvas(modifier.aspectRatio(16f / 9f)) { drawDiagram(key, t) }
}

private fun easeIO(t: Float) = (0.5f - 0.5f * cos(PI * t)).toFloat()
private fun pp(t: Float) = if (t < 0.5f) easeIO(t * 2) else easeIO((1 - t) * 2)

private enum class View { PLAN, SIDE }

private data class Pose(val cam: Offset, val aimDeg: Float, val subject: Offset, val fovDeg: Float = 46f, val view: View = View.PLAN)

private fun DrawScope.drawDiagram(key: AnimationKey, t: Float) {
    val w = size.width
    val h = size.height
    // blueprint grid
    val step = h / 8f
    var gx = 0f
    while (gx < w) { drawLine(Color.White.copy(alpha = 0.04f), Offset(gx, 0f), Offset(gx, h)); gx += step }
    var gy = 0f
    while (gy < h) { drawLine(Color.White.copy(alpha = 0.04f), Offset(0f, gy), Offset(w, gy)); gy += step }

    val p = pp(t)
    val subj = Offset(w * 0.5f, h * 0.3f)
    val home = Offset(w * 0.5f, h * 0.82f)
    fun aimAt(from: Offset, to: Offset) = Math.toDegrees(atan2((to.y - from.y).toDouble(), (to.x - from.x).toDouble())).toFloat()

    // path guide + pose for this technique
    val path = mutableListOf<Offset>()
    val pose: Pose = when (key) {
        DOLLY_IN, PUSH_IN, STYLE_SLOWMO -> {
            val a = home; val b = Offset(w * 0.5f, h * 0.5f)
            path += listOf(a, b)
            val c = lerp(a, b, if (key == STYLE_SLOWMO) t else p)
            Pose(c, -90f, subj)
        }
        DOLLY_OUT, PULL_OUT -> {
            val a = Offset(w * 0.5f, h * 0.5f); val b = home
            path += listOf(a, b)
            Pose(lerp(a, b, p), -90f, subj)
        }
        PAN, STYLE_TRAVEL -> Pose(home, -90f - 40f + 80f * p, subj, fovDeg = 40f).also { arcGuide(home, h * 0.18f, -130f, -50f) }
        TILT -> Pose(Offset(w * 0.25f, h * 0.65f), -25f + 40f * p, Offset(w * 0.75f, h * 0.65f), view = View.SIDE)
        ORBIT, STYLE_PRODUCT -> {
            val r = h * 0.46f
            val center = Offset(w * 0.5f, h * 0.38f)
            val ang = Math.toRadians((40 + 100 * p).toDouble())
            val c = Offset(center.x + r * cos(ang).toFloat(), center.y + r * sin(ang).toFloat())
            arcGuide(center, r, 40f, 140f)
            Pose(c, aimAt(c, center), center)
        }
        TRACKING, STYLE_BROLL, STYLE_ACTION, STYLE_STREET, PARALLAX, STYLE_NIGHT -> {
            val a = Offset(w * 0.12f, h * 0.8f); val b = Offset(w * 0.88f, h * 0.8f)
            path += listOf(a, b)
            val prog = if (key == PARALLAX || key == STYLE_NIGHT) p else t
            val c = lerp(a, b, prog)
            val s = if (key == PARALLAX || key == STYLE_NIGHT) Offset(w * 0.5f, h * 0.35f) else Offset(c.x, h * 0.38f)
            if (key == PARALLAX) {
                // foreground object near the path
                drawRect(EyeColors.Muted.copy(alpha = 0.6f), Offset(w * 0.4f, h * 0.6f), androidx.compose.ui.geometry.Size(w * 0.04f, h * 0.06f))
            }
            Pose(c, if (key == PARALLAX || key == STYLE_NIGHT) aimAt(c, s) else -90f, s)
        }
        CRANE -> {
            val a = Offset(w * 0.25f, h * 0.82f); val b = Offset(w * 0.25f, h * 0.18f)
            path += listOf(a, b)
            val c = lerp(a, b, p)
            val s = Offset(w * 0.75f, h * 0.7f)
            Pose(c, aimAt(c, s), s, view = View.SIDE)
        }
        HANDHELD, STYLE_LIFESTYLE, ANGLE_POV -> {
            val k = (t * 2 * PI).toFloat()
            val c = home + Offset(sin(k * 3) * w * 0.012f, sin(k * 5) * h * 0.02f)
            Pose(c, -90f + sin(k * 4) * 4f, subj)
        }
        ANGLE_EYE -> Pose(Offset(w * 0.22f, h * 0.48f), 0f, Offset(w * 0.75f, h * 0.7f), view = View.SIDE)
        ANGLE_LOW -> Pose(Offset(w * 0.22f, h * 0.8f), -18f, Offset(w * 0.75f, h * 0.7f), view = View.SIDE)
        ANGLE_WORMS -> Pose(Offset(w * 0.3f, h * 0.9f), -38f, Offset(w * 0.7f, h * 0.7f), view = View.SIDE)
        ANGLE_HIGH -> Pose(Offset(w * 0.22f, h * 0.18f), 25f, Offset(w * 0.75f, h * 0.7f), view = View.SIDE)
        ANGLE_BIRDS, FRAME_TOP -> Pose(Offset(w * 0.6f, h * 0.12f), 90f, Offset(w * 0.6f, h * 0.7f), view = View.SIDE)
        ANGLE_DUTCH -> Pose(Offset(w * 0.22f, h * 0.48f), 0f, Offset(w * 0.75f, h * 0.7f), view = View.SIDE)
        ANGLE_OTS -> {
            val fg = Offset(w * 0.42f, h * 0.62f)
            drawCircle(EyeColors.Muted.copy(alpha = 0.6f), h * 0.06f, fg)
            val c = Offset(w * 0.32f, h * 0.86f)
            Pose(c, aimAt(c, subj), subj)
        }
        FRAME_EWS, FRAME_WS, FRAME_MS, FRAME_MCU, FRAME_CU, FRAME_ECU, FRAME_MACRO -> {
            val d = when (key) { FRAME_EWS -> 0.9f; FRAME_WS -> 0.72f; FRAME_MS -> 0.52f; FRAME_MCU -> 0.42f; FRAME_CU -> 0.33f; FRAME_ECU -> 0.24f; else -> 0.17f }
            val c = Offset(w * 0.5f, h * (0.2f + d * 0.72f).coerceAtMost(0.95f))
            Pose(c, -90f, Offset(w * 0.5f, h * 0.18f))
        }
        TR_WHIP -> Pose(home, -90f - 60f + 120f * easeIO(t), subj, fovDeg = 36f).also { arcGuide(home, h * 0.18f, -150f, -30f) }
        TR_ZOOM -> Pose(home, -90f, subj, fovDeg = 52f - 34f * pp(t))
        TR_MATCH, TR_MOVEMENT, TR_SPEED_RAMP, TR_MASK, TR_WIPE -> {
            val a = Offset(w * 0.15f, h * 0.8f); val b = Offset(w * 0.85f, h * 0.8f)
            path += listOf(a, b)
            val c = lerp(a, b, t)
            if (key == TR_MASK || key == TR_WIPE) drawRect(EyeColors.Muted.copy(alpha = 0.5f), Offset(w * 0.47f, h * 0.6f), androidx.compose.ui.geometry.Size(w * 0.06f, h * 0.06f))
            Pose(c, -90f, Offset(c.x, h * 0.35f))
        }
    }

    if (pose.view == View.SIDE) {
        // ground line for side views
        drawLine(EyeColors.Outline, Offset(0f, h * 0.92f), Offset(w, h * 0.92f), 2f)
        // standing subject silhouette in side view
        val s = pose.subject
        val sh = h * 0.22f
        drawLine(EyeColors.Text.copy(alpha = 0.8f), Offset(s.x, h * 0.92f), Offset(s.x, h * 0.92f - sh), 6f, cap = StrokeCap.Round)
        drawCircle(EyeColors.Text.copy(alpha = 0.8f), h * 0.04f, Offset(s.x, h * 0.92f - sh - h * 0.04f))
    } else {
        // subject from above
        drawCircle(EyeColors.Text.copy(alpha = 0.12f), h * 0.07f, pose.subject)
        drawCircle(EyeColors.Text.copy(alpha = 0.85f), h * 0.035f, pose.subject)
    }

    if (path.size >= 2) {
        drawLine(EyeColors.Amber.copy(alpha = 0.35f), path.first(), path.last(), 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
        arrowHead(path[path.size - 2], path.last())
    }
    // field of view wedge
    val fovLen = hypot(w, h) * 0.5f
    val a1 = Math.toRadians((pose.aimDeg - pose.fovDeg / 2).toDouble())
    val a2 = Math.toRadians((pose.aimDeg + pose.fovDeg / 2).toDouble())
    val wedge = Path().apply {
        moveTo(pose.cam.x, pose.cam.y)
        lineTo(pose.cam.x + fovLen * cos(a1).toFloat(), pose.cam.y + fovLen * sin(a1).toFloat())
        lineTo(pose.cam.x + fovLen * cos(a2).toFloat(), pose.cam.y + fovLen * sin(a2).toFloat())
        close()
    }
    drawPath(wedge, Brush.radialGradient(listOf(EyeColors.Amber.copy(alpha = 0.28f), Color.Transparent), center = pose.cam, radius = fovLen))
    // camera body
    rotate(pose.aimDeg + 90f, pose.cam) {
        val cw = h * 0.07f
        drawRoundRect(EyeColors.Amber, Offset(pose.cam.x - cw / 2, pose.cam.y - cw * 0.35f), androidx.compose.ui.geometry.Size(cw, cw * 0.8f), androidx.compose.ui.geometry.CornerRadius(4f))
        drawRect(EyeColors.Amber, Offset(pose.cam.x - cw * 0.18f, pose.cam.y - cw * 0.62f), androidx.compose.ui.geometry.Size(cw * 0.36f, cw * 0.3f))
    }
    if (key == ANGLE_DUTCH) {
        drawLine(EyeColors.Amber, Offset(pose.cam.x - h * 0.08f, pose.cam.y + h * 0.05f), Offset(pose.cam.x + h * 0.08f, pose.cam.y - h * 0.05f), 2f)
    }
}

private fun lerp(a: Offset, b: Offset, t: Float) = Offset(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)

private fun DrawScope.arcGuide(center: Offset, r: Float, fromDeg: Float, toDeg: Float) {
    drawArc(
        EyeColors.Amber.copy(alpha = 0.35f), fromDeg, toDeg - fromDeg, false,
        topLeft = Offset(center.x - r, center.y - r), size = androidx.compose.ui.geometry.Size(2 * r, 2 * r),
        style = Stroke(2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))),
    )
}

private fun DrawScope.arrowHead(from: Offset, to: Offset) {
    val ang = atan2(to.y - from.y, to.x - from.x)
    val l = size.height * 0.04f
    val p1 = Offset(to.x - l * cos(ang - 0.5f), to.y - l * sin(ang - 0.5f))
    val p2 = Offset(to.x - l * cos(ang + 0.5f), to.y - l * sin(ang + 0.5f))
    drawPath(Path().apply { moveTo(to.x, to.y); lineTo(p1.x, p1.y); lineTo(p2.x, p2.y); close() }, EyeColors.Amber.copy(alpha = 0.6f))
}
