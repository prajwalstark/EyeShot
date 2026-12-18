package com.eyeshot.core.designsystem.diagram

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import com.eyeshot.domain.model.AnimationKey
import com.eyeshot.domain.model.AnimationKey.*
import kotlin.math.*

/**
 * A looping, procedurally drawn "what the camera sees" example for a technique.
 * It renders a layered stylised scene (sky, sun, far hills, near hills, ground, subject, foreground
 * post) through a virtual camera whose transform is animated per [AnimationKey]. Because it is
 * procedural it works fully offline and costs no storage.
 */
@Composable
fun ShotPreview(key: AnimationKey, modifier: Modifier = Modifier, playing: Boolean = true, periodMs: Int = 3600) {
    val t = if (playing) {
        val transition = rememberInfiniteTransition(label = "preview")
        val v by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(periodMs, easing = LinearEasing), RepeatMode.Restart), label = "t")
        v
    } else 0.35f
    Canvas(modifier.aspectRatio(16f / 9f).clipToBounds()) { drawShot(key, t) }
}

/** A single frame of the preview at progress [t] (0..1) — used by the simulator's scrubber. */
@Composable
fun ShotPreviewAt(key: AnimationKey, t: Float, modifier: Modifier = Modifier) {
    Canvas(modifier.aspectRatio(16f / 9f).clipToBounds()) { drawShot(key, t) }
}

/** Camera state applied to the stylised scene. */
internal data class Cam(
    val x: Float = 0f,          // horizontal look offset (fraction of width), + = camera looks right
    val y: Float = 0f,          // vertical look offset, + = camera looks up
    val zoom: Float = 1f,       // magnification of the whole image
    val dolly: Float = 0f,      // camera moved toward the subject (perspective: near layers grow faster)
    val truck: Float = 0f,      // lateral camera translation (parallax)
    val rise: Float = 0f,       // camera height change (crane)
    val roll: Float = 0f,       // degrees
    val horizon: Float = 0.62f, // horizon height as fraction from top (angle)
    val subjectScale: Float = 1f,
    val subjectX: Float = 0.5f,
    val topDown: Boolean = false,
    val pov: Boolean = false,
    val ots: Boolean = false,
    val night: Boolean = false,
    val shake: Float = 0f,
)

private fun ease(t: Float) = (0.5f - 0.5f * cos(PI * t)).toFloat()
private fun pingPong(t: Float) = if (t < 0.5f) ease(t * 2) else ease((1 - t) * 2)

internal fun camFor(key: AnimationKey, t: Float): Cam {
    val p = pingPong(t)
    val s = sin(2 * PI * t).toFloat()
    return when (key) {
        DOLLY_IN -> Cam(dolly = 0.55f * p)
        DOLLY_OUT -> Cam(dolly = 0.55f * (1 - p))
        PUSH_IN -> Cam(dolly = 0.3f * p, zoom = 1f + 0.08f * p)
        PULL_OUT -> Cam(dolly = 0.3f * (1 - p), zoom = 1.08f - 0.08f * p)
        PAN -> Cam(x = -0.28f + 0.56f * p)
        TILT -> Cam(y = -0.18f + 0.36f * p)
        ORBIT -> Cam(truck = -0.6f + 1.2f * p, subjectX = 0.5f)
        TRACKING -> Cam(truck = -0.7f + 1.4f * t, subjectX = 0.5f + 0.02f * s)
        CRANE -> Cam(rise = p, horizon = 0.62f + 0.12f * p)
        HANDHELD -> Cam(shake = 1f, dolly = 0.1f)
        PARALLAX -> Cam(truck = -0.5f + 1.0f * p, subjectX = 0.38f)
        ANGLE_EYE -> Cam()
        ANGLE_LOW -> Cam(horizon = 0.86f, subjectScale = 1.15f, y = 0.02f * s)
        ANGLE_HIGH -> Cam(horizon = 0.3f, subjectScale = 0.85f, y = 0.02f * s)
        ANGLE_DUTCH -> Cam(roll = 14f + 2f * s)
        ANGLE_BIRDS -> Cam(topDown = true, zoom = 0.9f + 0.05f * p)
        ANGLE_WORMS -> Cam(horizon = 0.97f, subjectScale = 1.3f)
        ANGLE_OTS -> Cam(ots = true, subjectX = 0.62f)
        ANGLE_POV -> Cam(pov = true, shake = 0.35f, dolly = 0.25f * p)
        FRAME_EWS -> Cam(zoom = 0.55f)
        FRAME_WS -> Cam(zoom = 1f)
        FRAME_MS -> Cam(zoom = 2.1f, y = 0.0f)
        FRAME_MCU -> Cam(zoom = 3.0f)
        FRAME_CU -> Cam(zoom = 4.6f)
        FRAME_ECU -> Cam(zoom = 8f)
        FRAME_MACRO -> Cam(zoom = 12f)
        FRAME_TOP -> Cam(topDown = true, zoom = 1.6f)
        STYLE_BROLL -> Cam(truck = -0.3f + 0.6f * t, dolly = 0.1f)
        STYLE_TRAVEL -> Cam(x = -0.2f + 0.4f * t, zoom = 0.8f)
        STYLE_LIFESTYLE -> Cam(zoom = 2.2f, shake = 0.3f, truck = 0.1f * s)
        STYLE_STREET -> Cam(shake = 0.6f, truck = -0.3f + 0.6f * t, zoom = 1.3f)
        STYLE_PRODUCT -> Cam(zoom = 3.5f, truck = -0.4f + 0.8f * p)
        STYLE_ACTION -> Cam(truck = -1f + 2f * t, shake = 0.5f, roll = 3f * s)
        STYLE_SLOWMO -> Cam(dolly = 0.15f * t)
        STYLE_NIGHT -> Cam(night = true, truck = -0.2f + 0.4f * p)
        // Transitions draw two scenes; the camera is mostly static here.
        TR_WHIP, TR_MATCH, TR_MOVEMENT, TR_SPEED_RAMP, TR_MASK, TR_WIPE, TR_ZOOM -> Cam()
    }
}

private data class Palette(val skyTop: Color, val skyBottom: Color, val sun: Color, val far: Color, val near: Color, val ground: Color, val subject: Color, val accent: Color)

private val Day = Palette(Color(0xFF1B2A45), Color(0xFFE79A5B), Color(0xFFFFD08A), Color(0xFF3B3552), Color(0xFF252036), Color(0xFF15121E), Color(0xFF0A0A0E), Color(0xFFFFB547))
private val Alt = Palette(Color(0xFF0B2533), Color(0xFF2E7C8C), Color(0xFFE0F4FF), Color(0xFF1B4652), Color(0xFF10303A), Color(0xFF0A1C22), Color(0xFF050B0E), Color(0xFF6CE0D0))
private val Night = Palette(Color(0xFF03040A), Color(0xFF151A33), Color(0xFFE9E6FF), Color(0xFF14172A), Color(0xFF0C0E1C), Color(0xFF07080F), Color(0xFF000000), Color(0xFFFF5CA8))

internal fun DrawScope.drawShot(key: AnimationKey, t: Float) {
    when (key) {
        TR_WHIP -> transitionWhip(t)
        TR_MATCH -> transitionMatch(t)
        TR_MOVEMENT -> transitionMovement(t)
        TR_SPEED_RAMP -> transitionSpeedRamp(t)
        TR_MASK -> transitionMask(t)
        TR_WIPE -> transitionWipe(t)
        TR_ZOOM -> transitionZoom(t)
        else -> scene(camFor(key, t), if (key == STYLE_NIGHT) Night else Day, t)
    }
    drawFrameLines()
}

private fun DrawScope.drawFrameLines() {
    // subtle letterbox corner marks — the "viewfinder" feel
    val c = Color.White.copy(alpha = 0.35f)
    val l = size.minDimension * 0.07f
    val i = size.minDimension * 0.05f
    val w = 1.5f
    listOf(Offset(i, i) to Offset(1f, 1f), Offset(size.width - i, i) to Offset(-1f, 1f), Offset(i, size.height - i) to Offset(1f, -1f), Offset(size.width - i, size.height - i) to Offset(-1f, -1f))
        .forEach { (o, d) ->
            drawLine(c, o, o + Offset(l * d.x, 0f), w)
            drawLine(c, o, o + Offset(0f, l * d.y), w)
        }
}

/** Draws the layered scene through [cam]. */
private fun DrawScope.scene(cam: Cam, pal: Palette, t: Float) {
    val w = size.width
    val h = size.height
    var sx = 0f
    var sy = 0f
    var sr = 0f
    if (cam.shake > 0f) {
        // deterministic pseudo-handheld: sum of incommensurate sines
        val k = (t * 2 * PI).toFloat()
        sx = (sin(k * 3.1f) * 0.6f + sin(k * 7.3f) * 0.4f) * 0.012f * w * cam.shake
        sy = (sin(k * 4.7f) * 0.6f + sin(k * 9.1f) * 0.4f) * 0.012f * h * cam.shake
        sr = sin(k * 2.3f) * 1.2f * cam.shake
    }
    if (cam.topDown) { topDownScene(cam, pal, sx, sy); return }

    withTransform({
        rotate(cam.roll + sr, Offset(w / 2, h / 2))
        translate(sx, sy)
        scale(cam.zoom * (1f + 0.1f * cam.dolly), cam.zoom * (1f + 0.1f * cam.dolly), Offset(w / 2, h * 0.56f))
    }) {
        val horizonY = h * cam.horizon - cam.y * h + cam.rise * h * 0.08f
        val lookX = cam.x * w
        // sky (oversized so rotation never shows edges)
        drawRect(Brush.verticalGradient(listOf(pal.skyTop, pal.skyBottom), startY = horizonY - h, endY = horizonY), Offset(-w, horizonY - 2 * h), Size(3 * w, 2 * h))
        // sun / moon — farthest layer, only affected by look direction
        drawCircle(pal.sun.copy(alpha = 0.9f), radius = h * 0.09f, center = Offset(w * 0.72f - lookX * 0.98f, horizonY - h * 0.22f))
        drawCircle(pal.sun.copy(alpha = 0.18f), radius = h * 0.2f, center = Offset(w * 0.72f - lookX * 0.98f, horizonY - h * 0.22f))
        if (pal == Night) repeat(24) { i ->
            val px = ((i * 137) % 100) / 100f * w * 2 - w * 0.5f - lookX
            val py = horizonY - ((i * 71) % 100) / 100f * h * 0.6f - h * 0.05f
            drawCircle(Color.White.copy(alpha = 0.6f), 1.2f, Offset(px, py))
        }
        // far hills — small parallax
        hills(pal.far, horizonY, amp = h * 0.12f, freq = 2.3f, shift = -lookX - cam.truck * w * 0.08f, w = w, h = h, grow = 1f + cam.dolly * 0.05f)
        // near hills — more parallax
        hills(pal.near, horizonY + h * 0.06f, amp = h * 0.08f, freq = 4.1f, shift = -lookX - cam.truck * w * 0.25f, w = w, h = h, grow = 1f + cam.dolly * 0.2f)
        // ground
        drawRect(pal.ground, Offset(-w, horizonY + h * 0.06f), Size(3 * w, 2 * h))
        // ground lines converging (gives the dolly / crane its depth)
        val vp = Offset(w * 0.5f - lookX - cam.truck * w * 0.3f, horizonY)
        for (i in -6..6) {
            val bx = w * 0.5f + i * w * 0.22f * (1 + cam.dolly) - lookX - cam.truck * w * 1.2f
            drawLine(pal.accent.copy(alpha = 0.08f), vp, Offset(bx, h * 1.6f), 1.2f)
        }
        // subject — mid layer
        val subjScale = cam.subjectScale * (1f + cam.dolly * 1.1f)
        val subjBaseY = horizonY + h * 0.24f * (1 + cam.dolly * 0.5f) - cam.rise * h * 0.05f
        val subjX = w * cam.subjectX - lookX - cam.truck * w * 0.6f
        person(pal, Offset(subjX, subjBaseY), h * 0.34f * subjScale)
        // foreground post — strongest parallax
        val fgX = w * 0.15f - lookX * 1.0f - cam.truck * w * 1.6f
        drawRect(Color.Black.copy(alpha = 0.9f), Offset(fgX, -h), Size(w * 0.05f * (1 + cam.dolly), 3 * h))
        if (cam.pov) {
            // hands / handlebars at the bottom of a POV frame
            drawOval(Color(0xFF1A1418), Offset(w * 0.08f, h * 0.82f), Size(w * 0.26f, h * 0.36f))
            drawOval(Color(0xFF1A1418), Offset(w * 0.66f, h * 0.82f), Size(w * 0.26f, h * 0.36f))
        }
    }
    if (cam.ots) {
        // dark out-of-focus shoulder occupying the left third
        drawOval(Color.Black.copy(alpha = 0.92f), Offset(-w * 0.22f, h * 0.35f), Size(w * 0.6f, h * 1.1f))
        drawCircle(Color.Black.copy(alpha = 0.92f), h * 0.24f, Offset(w * 0.06f, h * 0.28f))
    }
    if (cam.night) {
        // street-light bokeh
        val k = t * 2 * PI.toFloat()
        listOf(0.2f to 0.35f, 0.4f to 0.25f, 0.83f to 0.4f, 0.63f to 0.18f, 0.92f to 0.15f).forEachIndexed { i, (x, y) ->
            drawCircle((if (i % 2 == 0) pal.accent else Color(0xFF6CB4FF)).copy(alpha = 0.22f + 0.08f * sin(k + i)), h * 0.07f, Offset(w * x - cam.truck * w * 0.4f, h * y))
        }
    }
}

private fun DrawScope.hills(color: Color, baseY: Float, amp: Float, freq: Float, shift: Float, w: Float, h: Float, grow: Float) {
    val path = Path()
    val left = -w * 1.5f
    val right = w * 2.5f
    path.moveTo(left, h * 3)
    var x = left
    while (x <= right) {
        val u = (x - shift) / w
        val y = baseY - amp * grow * (0.6f + 0.4f * sin(u * freq * 2.1f) * cos(u * freq * 0.7f + 1f) + 0.25f * sin(u * freq * 5f))
        path.lineTo(x, y)
        x += w / 48f
    }
    path.lineTo(right, h * 3)
    path.close()
    drawPath(path, color)
}

/** Simple silhouette standing on [feet] with height [height]. */
private fun DrawScope.person(pal: Palette, feet: Offset, height: Float) {
    val head = height * 0.13f
    val c = pal.subject
    // rim light
    drawCircle(pal.accent.copy(alpha = 0.55f), head * 1.08f, Offset(feet.x + head * 0.06f, feet.y - height + head))
    drawCircle(c, head, Offset(feet.x, feet.y - height + head))
    val body = Path().apply {
        moveTo(feet.x - height * 0.13f, feet.y - height * 0.72f)
        quadraticTo(feet.x, feet.y - height * 0.78f, feet.x + height * 0.13f, feet.y - height * 0.72f)
        lineTo(feet.x + height * 0.1f, feet.y - height * 0.32f)
        lineTo(feet.x + height * 0.07f, feet.y)
        lineTo(feet.x - height * 0.07f, feet.y)
        lineTo(feet.x - height * 0.1f, feet.y - height * 0.32f)
        close()
    }
    drawPath(body, c)
    // eye glint so extreme close-ups have something to look at
    drawCircle(pal.accent.copy(alpha = 0.9f), head * 0.1f, Offset(feet.x + head * 0.35f, feet.y - height + head * 0.85f))
}

private fun DrawScope.topDownScene(cam: Cam, pal: Palette, sx: Float, sy: Float) {
    val w = size.width
    val h = size.height
    withTransform({ translate(sx, sy); scale(cam.zoom, cam.zoom, Offset(w / 2, h / 2)) }) {
        drawRect(Color(0xFF17141C), Offset(-w, -h), Size(3 * w, 3 * h))
        // table / ground tiles
        for (i in -6..12) drawLine(Color.White.copy(alpha = 0.04f), Offset(i * w / 8f, -h), Offset(i * w / 8f, 2 * h), 1f)
        drawRoundRect(Color(0xFF2B2230), Offset(w * 0.25f, h * 0.18f), Size(w * 0.5f, h * 0.64f), androidx.compose.ui.geometry.CornerRadius(12f))
        drawCircle(pal.accent.copy(alpha = 0.85f), h * 0.12f, Offset(w * 0.42f, h * 0.45f))
        drawCircle(Color(0xFF0B0B0F), h * 0.08f, Offset(w * 0.42f, h * 0.45f))
        drawRoundRect(Color(0xFFD8D2C8), Offset(w * 0.55f, h * 0.3f), Size(w * 0.12f, h * 0.36f), androidx.compose.ui.geometry.CornerRadius(6f))
        drawCircle(Color(0xFF6CB4FF).copy(alpha = 0.7f), h * 0.04f, Offset(w * 0.33f, h * 0.7f))
    }
}

// ---------- transitions: two clips, A → B ----------

private fun DrawScope.clipA(cam: Cam = Cam(), t: Float = 0f) = scene(cam, Day, t)
private fun DrawScope.clipB(cam: Cam = Cam(), t: Float = 0f) = scene(cam.copy(subjectX = 0.35f), Alt, t)

private fun DrawScope.transitionWhip(t: Float) {
    val w = size.width
    // A pans away fast, motion blur streaks, B lands
    if (t < 0.5f) {
        val k = ease((t / 0.5f).coerceIn(0f, 1f)).pow(3)
        clipA(Cam(x = k * 0.9f))
        streaks(k)
    } else {
        val k = 1 - ease(((t - 0.5f) / 0.5f).coerceIn(0f, 1f))
        val kk = k.pow(3)
        clipB(Cam(x = -kk * 0.9f))
        streaks(kk)
    }
    drawRect(Color.Transparent, size = Size(w, size.height))
}

private fun DrawScope.streaks(k: Float) {
    if (k < 0.05f) return
    repeat(14) { i ->
        val y = size.height * ((i * 37) % 100) / 100f
        drawLine(Color.White.copy(alpha = 0.18f * k), Offset(0f, y), Offset(size.width, y + 3f), size.height * 0.03f)
    }
    drawRect(Color.Black.copy(alpha = 0.25f * k))
}

private fun DrawScope.transitionMatch(t: Float) {
    // a round sun in A matches a round element in B in the same position
    if (t < 0.5f) clipA(Cam(dolly = 0.15f * t)) else clipB(Cam(dolly = 0.15f * t))
    val c = Offset(size.width * 0.72f, size.height * 0.62f - size.height * 0.22f)
    drawCircle(Color.White.copy(alpha = 0.5f), size.height * 0.11f, c, style = Stroke(2f))
}

private fun DrawScope.transitionMovement(t: Float) {
    // same direction of movement continues across the cut
    if (t < 0.5f) clipA(Cam(truck = -0.6f + 1.4f * t)) else clipB(Cam(truck = -0.6f + 1.4f * t))
}

private fun DrawScope.transitionSpeedRamp(t: Float) {
    // fast → slow → fast progression of a tracking move
    val p = t + 0.12f * sin(2 * PI * t).toFloat()
    val speed = abs(1f + 0.75f * cos(2 * PI * t).toFloat())
    clipA(Cam(truck = -0.8f + 1.6f * p))
    streaks(((speed - 1.2f) / 0.55f).coerceIn(0f, 1f) * 0.6f)
}

private fun DrawScope.transitionMask(t: Float) {
    // a dark foreground object passes the lens, B revealed behind it
    val w = size.width
    val x = -w * 0.6f + w * 2.2f * ease(t)
    if (x < w * 0.5f) clipA() else clipB()
    drawRect(Color(0xFF020203), Offset(x - w * 0.6f, 0f), Size(w * 0.6f, size.height))
}

private fun DrawScope.transitionWipe(t: Float) {
    val w = size.width
    val edge = w * ease(t)
    clipRect(right = edge) { clipB() }
    clipRect(left = edge) { clipA() }
    drawLine(Color.White.copy(alpha = 0.6f), Offset(edge, 0f), Offset(edge, size.height), 2f)
}

private fun DrawScope.transitionZoom(t: Float) {
    if (t < 0.5f) {
        val k = ease(t / 0.5f)
        clipA(Cam(zoom = 1f + 5f * k.pow(2)))
        drawRect(Color.White.copy(alpha = 0.25f * k.pow(4)))
    } else {
        val k = 1 - ease((t - 0.5f) / 0.5f)
        clipB(Cam(zoom = 1f + 5f * k.pow(2)))
        drawRect(Color.White.copy(alpha = 0.25f * k.pow(4)))
    }
}

/** Best illustrative animation for a detected or hand-entered camera movement. */
fun com.eyeshot.domain.model.CameraMovement.animationKey(): AnimationKey = when (this) {
    com.eyeshot.domain.model.CameraMovement.STATIC -> FRAME_WS
    com.eyeshot.domain.model.CameraMovement.PAN_LEFT, com.eyeshot.domain.model.CameraMovement.PAN_RIGHT -> PAN
    com.eyeshot.domain.model.CameraMovement.TILT_UP, com.eyeshot.domain.model.CameraMovement.TILT_DOWN -> TILT
    com.eyeshot.domain.model.CameraMovement.DOLLY_IN -> DOLLY_IN
    com.eyeshot.domain.model.CameraMovement.DOLLY_OUT -> DOLLY_OUT
    com.eyeshot.domain.model.CameraMovement.PUSH_IN, com.eyeshot.domain.model.CameraMovement.ZOOM_IN -> PUSH_IN
    com.eyeshot.domain.model.CameraMovement.PULL_OUT, com.eyeshot.domain.model.CameraMovement.ZOOM_OUT -> PULL_OUT
    com.eyeshot.domain.model.CameraMovement.ORBIT_LEFT, com.eyeshot.domain.model.CameraMovement.ORBIT_RIGHT -> ORBIT
    com.eyeshot.domain.model.CameraMovement.TRACKING -> TRACKING
    com.eyeshot.domain.model.CameraMovement.CRANE_UP, com.eyeshot.domain.model.CameraMovement.CRANE_DOWN -> CRANE
    com.eyeshot.domain.model.CameraMovement.HANDHELD -> HANDHELD
    com.eyeshot.domain.model.CameraMovement.PARALLAX -> PARALLAX
    com.eyeshot.domain.model.CameraMovement.ROLL -> ANGLE_DUTCH
    com.eyeshot.domain.model.CameraMovement.UNKNOWN -> FRAME_WS
}
