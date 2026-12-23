package com.eyeshot.domain.usecase

import com.eyeshot.domain.model.*
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Compares a recorded take with the shot it recreates and says what was missed, in terms of the user's camera.
 * Both sides are measurements made by EyeShot's on-device analysis, so every result is an estimate; aspects that
 * couldn't be measured are reported as such rather than guessed. Never suggests changing aperture: it's fixed.
 */
object TakeComparator {
    private const val STEADY_JITTER = 0.006
    private const val HANDHELD_JITTER = 0.012
    private const val MIN_CONFIDENCE = 0.3f

    /** Compare with an analysed original shot. */
    fun compare(take: ShotProfile, original: ShotProfile, camera: CameraProfile): TakeComparison {
        val b = Builder(camera)
        b.movement(original.movement, original.movementConfidence, original.movementAlternatives, take)
        b.speed(original, take)
        b.steadiness(original.motion?.jitter, take)
        b.horizon(original.motion?.horizonTiltDeg, take)
        b.duration(original.durationMs, take)
        b.framing(original.framing.takeIf { original.framingConfidence >= MIN_CONFIDENCE }, take)
        b.angle(original.angle.takeIf { original.angleConfidence >= MIN_CONFIDENCE }, take)
        b.colour(original.palette, take.palette)
        return b.build(ComparisonBasis.REFERENCE_SHOT)
    }

    /** Compare with a library technique when there's no analysed original (for example a shot planned from a web page). */
    fun compareToTechnique(take: ShotProfile, technique: ShotTechnique, camera: CameraProfile): TakeComparison {
        val b = Builder(camera)
        val expectedMovement = expectedMovement(technique)
        if (expectedMovement != null) b.movement(expectedMovement, 1f, emptyList(), take)
        val handheldLook = technique.id == "handheld" || expectedMovement == CameraMovement.HANDHELD
        b.steadiness(if (handheldLook) HANDHELD_JITTER * 1.5 else STEADY_JITTER / 2, take)
        if (technique.id != "dutch_angle") b.horizon(0.0, take)
        framingFor(technique.id)?.let { b.framing(it, take) }
        angleFor(technique.id)?.let { b.angle(it, take) }
        return b.build(ComparisonBasis.TECHNIQUE)
    }

    fun expectedMovement(technique: ShotTechnique): CameraMovement? = technique.relatedMovement ?: movementFor(technique.id)

    /** Whether a shot travels, so the moving part of a take should be measured rather than its middle. */
    fun travels(movement: CameraMovement?): Boolean =
        movement != null && movement != CameraMovement.STATIC && movement != CameraMovement.HANDHELD && movement != CameraMovement.UNKNOWN

    private fun movementFor(id: String): CameraMovement? = when (id) {
        "dolly_in" -> CameraMovement.DOLLY_IN; "dolly_out" -> CameraMovement.DOLLY_OUT
        "push_in" -> CameraMovement.PUSH_IN; "pull_out" -> CameraMovement.PULL_OUT
        "tracking" -> CameraMovement.TRACKING; "parallax" -> CameraMovement.PARALLAX
        "handheld" -> CameraMovement.HANDHELD
        else -> null
    }

    private fun framingFor(id: String): Framing? = when (id) {
        "ews" -> Framing.EXTREME_WIDE; "ws" -> Framing.WIDE; "ms" -> Framing.MEDIUM; "mcu" -> Framing.MEDIUM_CLOSE_UP
        "cu" -> Framing.CLOSE_UP; "ecu" -> Framing.EXTREME_CLOSE_UP; "macro" -> Framing.MACRO; "top_down" -> Framing.TOP_DOWN
        else -> null
    }

    private fun angleFor(id: String): CameraAngle? = when (id) {
        "eye_level" -> CameraAngle.EYE_LEVEL; "low_angle" -> CameraAngle.LOW_ANGLE; "high_angle" -> CameraAngle.HIGH_ANGLE
        "dutch_angle" -> CameraAngle.DUTCH_ANGLE; "birds_eye" -> CameraAngle.BIRDS_EYE; "worms_eye" -> CameraAngle.WORMS_EYE
        "ots" -> CameraAngle.OVER_THE_SHOULDER; "pov" -> CameraAngle.POV
        else -> null
    }

    private val opposites = listOf(
        CameraMovement.PAN_LEFT to CameraMovement.PAN_RIGHT, CameraMovement.TILT_UP to CameraMovement.TILT_DOWN,
        CameraMovement.DOLLY_IN to CameraMovement.DOLLY_OUT, CameraMovement.PUSH_IN to CameraMovement.PULL_OUT,
        CameraMovement.ORBIT_LEFT to CameraMovement.ORBIT_RIGHT, CameraMovement.CRANE_UP to CameraMovement.CRANE_DOWN,
        CameraMovement.ZOOM_IN to CameraMovement.ZOOM_OUT, CameraMovement.DOLLY_IN to CameraMovement.PULL_OUT,
        CameraMovement.PUSH_IN to CameraMovement.DOLLY_OUT,
    )
    private val families = listOf(
        setOf(CameraMovement.DOLLY_IN, CameraMovement.PUSH_IN, CameraMovement.ZOOM_IN),
        setOf(CameraMovement.DOLLY_OUT, CameraMovement.PULL_OUT, CameraMovement.ZOOM_OUT),
        setOf(CameraMovement.TILT_UP, CameraMovement.CRANE_UP),
        setOf(CameraMovement.TILT_DOWN, CameraMovement.CRANE_DOWN),
        setOf(CameraMovement.TRACKING, CameraMovement.PARALLAX),
    )

    private fun isOpposite(a: CameraMovement, b: CameraMovement) = opposites.any { (x, y) -> (a == x && b == y) || (a == y && b == x) }
    private fun sameFamily(a: CameraMovement, b: CameraMovement) = families.any { a in it && b in it }

    private val sizeOrder = listOf(
        Framing.EXTREME_WIDE, Framing.WIDE, Framing.MEDIUM, Framing.MEDIUM_CLOSE_UP, Framing.CLOSE_UP, Framing.EXTREME_CLOSE_UP, Framing.MACRO,
    )

    private fun steadinessLabel(j: Double) = when {
        j < STEADY_JITTER -> "Smooth"
        j < HANDHELD_JITTER -> "Slight shake"
        else -> "Shaky"
    }

    private fun steadinessLevel(j: Double) = when {
        j < STEADY_JITTER -> 0
        j < HANDHELD_JITTER -> 1
        else -> 2
    }

    private fun f1(v: Double) = String.format(Locale.US, "%.1f", v)

    /** Mean brightness, warmth and saturation of a palette (0..1 scales; warmth is red minus blue). */
    internal data class Tone(val luma: Double, val warmth: Double, val saturation: Double)

    internal fun tone(palette: List<Int>): Tone? {
        if (palette.isEmpty()) return null
        var l = 0.0; var w = 0.0; var s = 0.0
        palette.forEach { c ->
            val r = (c shr 16 and 0xFF) / 255.0; val g = (c shr 8 and 0xFF) / 255.0; val bl = (c and 0xFF) / 255.0
            l += 0.2126 * r + 0.7152 * g + 0.0722 * bl
            w += r - bl
            val mx = maxOf(r, g, bl); val mn = minOf(r, g, bl)
            s += if (mx <= 0.0) 0.0 else (mx - mn) / mx
        }
        val n = palette.size.toDouble()
        return Tone(l / n, w / n, s / n)
    }

    private class Builder(val camera: CameraProfile) {
        val metrics = ArrayList<MetricComparison>()
        val suggestions = ArrayList<Suggestion>()
        var weighted = 0.0
        var weights = 0.0
        val gimbal = camera.stabilization == StabilizationType.MECHANICAL_3_AXIS

        fun mode(id: String, fallback: String) = camera.stabilizationModes.firstOrNull { it.id == id }?.name ?: fallback

        fun add(m: MetricComparison, weight: Double) {
            metrics += m
            val value = when (m.verdict) {
                MatchVerdict.MATCH -> 1.0
                MatchVerdict.CLOSE -> 0.6
                MatchVerdict.OFF -> 0.0
                MatchVerdict.UNKNOWN -> return
            }
            weighted += weight * value
            weights += weight
        }

        fun suggest(verdict: MatchVerdict, basePriority: Int, title: String, detail: String) {
            if (verdict == MatchVerdict.MATCH || verdict == MatchVerdict.UNKNOWN) return
            suggestions += Suggestion(title, detail, if (verdict == MatchVerdict.OFF) basePriority else basePriority + 10)
        }

        fun howTo(m: CameraMovement): String = when (m) {
            CameraMovement.STATIC -> if (gimbal) "Hold still in ${mode("tilt_locked", "Tilt Locked")} mode, or set the camera down on a surface or mini tripod."
                else "Put the camera on a mount or tripod so nothing moves."
            CameraMovement.PAN_LEFT, CameraMovement.PAN_RIGHT -> (if (m == CameraMovement.PAN_LEFT) "Turn left" else "Turn right") +
                if (gimbal) " at an even speed with the joystick, or in ${mode("follow", "Follow")} mode." else " from your hips at an even speed."
            CameraMovement.TILT_UP, CameraMovement.TILT_DOWN -> (if (m == CameraMovement.TILT_UP) "Tilt up" else "Tilt down") +
                if (gimbal) " with the joystick for an even move." else " smoothly, pivoting at the wrists."
            CameraMovement.DOLLY_IN, CameraMovement.PUSH_IN -> "Walk toward the subject at a steady pace, heel to toe, keeping it centred."
            CameraMovement.DOLLY_OUT, CameraMovement.PULL_OUT -> "Walk backwards away from the subject at a steady pace. Have someone spot you."
            CameraMovement.ZOOM_IN, CameraMovement.ZOOM_OUT -> "This camera can't zoom optically. Walk toward or away from the subject instead, or scale in editing."
            CameraMovement.ORBIT_LEFT, CameraMovement.ORBIT_RIGHT -> "Circle the subject at a constant distance, keeping it centred" +
                if (gimbal) " (${mode("follow", "Follow")} mode helps)." else "."
            CameraMovement.TRACKING -> "Move alongside the subject at its speed, keeping the same distance."
            CameraMovement.CRANE_UP, CameraMovement.CRANE_DOWN -> (if (m == CameraMovement.CRANE_UP) "Rise" else "Lower the camera") +
                " smoothly, from a crouch to above your head or on an extension pole."
            CameraMovement.HANDHELD -> if (gimbal) "Switch the gimbal to ${mode("fpv", "FPV")} mode and let your body movement show."
                else "Lower stabilisation (${mode("off", "Off")}) to keep natural shake."
            CameraMovement.PARALLAX -> "Slide sideways past a foreground object while keeping the subject in frame."
            CameraMovement.ROLL -> if (gimbal) "Switch to ${mode("fpv", "FPV")} mode and roll the camera." else "Turn off horizon levelling and roll the camera."
            CameraMovement.UNKNOWN -> "Follow the movement in the reference."
        }

        fun movement(target: CameraMovement, targetConfidence: Float, alternatives: List<CameraMovement>, take: ShotProfile) {
            val uncertain = take.movementConfidence < MIN_CONFIDENCE || targetConfidence < MIN_CONFIDENCE
            val verdict = when {
                target == CameraMovement.UNKNOWN || take.movement == CameraMovement.UNKNOWN -> MatchVerdict.UNKNOWN
                // Too unsure to call it a miss, like shot size and angle below.
                uncertain -> MatchVerdict.UNKNOWN
                take.movement == target -> MatchVerdict.MATCH
                isOpposite(target, take.movement) -> MatchVerdict.OFF
                take.movement in alternatives || target in take.movementAlternatives || sameFamily(target, take.movement) -> MatchVerdict.CLOSE
                else -> MatchVerdict.OFF
            }
            val note = when {
                uncertain -> "Low confidence, so it isn't scored: check this one by eye."
                verdict == MatchVerdict.CLOSE && sameFamily(target, take.movement) &&
                    (target == CameraMovement.ZOOM_IN || target == CameraMovement.ZOOM_OUT) -> "A walk-in is the nearest this camera gets to a zoom; the background changes differently."
                else -> null
            }
            add(MetricComparison("Camera movement", target.label, take.movement.label, verdict, note), 3.0)
            val title = if (isOpposite(target, take.movement)) "Move the other way: ${target.label}" else "Match the move: ${target.label}"
            if (!(verdict == MatchVerdict.CLOSE && (target == CameraMovement.ZOOM_IN || target == CameraMovement.ZOOM_OUT))) {
                suggest(verdict, 1, title, "Your take reads as ${take.movement.label}. ${howTo(target)}")
            }
        }

        fun speed(original: ShotProfile, take: ShotProfile) {
            val o = original.motion ?: return
            val t = take.motion ?: return
            if (original.movement == CameraMovement.STATIC || original.movement == CameraMovement.UNKNOWN) return
            val os = sqrt(o.dxPerSec.pow(2) + o.dyPerSec.pow(2) + o.scalePerSec.pow(2))
            val ts = sqrt(t.dxPerSec.pow(2) + t.dyPerSec.pow(2) + t.scalePerSec.pow(2))
            if (os < 0.01) return
            // Moving the wrong way is already reported under movement; comparing speeds would call it a match.
            val cos = (o.dxPerSec * t.dxPerSec + o.dyPerSec * t.dyPerSec + o.scalePerSec * t.scalePerSec) / (os * max(ts, 1e-9))
            if (cos < 0.3) return
            val ratio = ts / os
            val verdict = when {
                ratio in 0.75..1.33 -> MatchVerdict.MATCH
                ratio in 0.5..2.0 -> MatchVerdict.CLOSE
                else -> MatchVerdict.OFF
            }
            fun pct(v: Double) = "${(v * 100).roundToInt()}% of frame/s"
            add(MetricComparison("Movement speed", pct(os), pct(ts), verdict, "${f1(ratio)}× the original"), 2.0)
            val change = if (ratio > 1) "slower" else "faster"
            val amount = if (ratio > 1) ((1 - 1 / ratio) * 100).roundToInt() else ((1 / max(ratio, 0.05) - 1) * 100).roundToInt().coerceAtMost(300)
            suggest(verdict, 2, "Move about $amount% $change",
                "Your move was ${f1(ratio)}× the original's speed. Spread the same move over about ${f1(original.durationMs / 1000.0)} s, like the original." +
                    if (camera.horizontalFovDegrees >= 100 && ratio > 1) " Wide lenses make movement look faster, so go gentler than feels natural." else "")
        }

        fun steadiness(targetJitter: Double?, take: ShotProfile) {
            val tj = take.motion?.jitter
            if (targetJitter == null || tj == null) {
                add(MetricComparison("Steadiness", targetJitter?.let { steadinessLabel(it) } ?: "?", tj?.let { steadinessLabel(it) } ?: "?", MatchVerdict.UNKNOWN), 1.5)
                return
            }
            val diff = steadinessLevel(tj) - steadinessLevel(targetJitter)
            val verdict = when (abs(diff)) { 0 -> MatchVerdict.MATCH; 1 -> MatchVerdict.CLOSE; else -> MatchVerdict.OFF }
            add(MetricComparison("Steadiness", steadinessLabel(targetJitter), steadinessLabel(tj), verdict), 1.5)
            if (diff > 0) suggest(verdict, 5, "Steady the shot",
                if (gimbal) "Use ${mode("tilt_locked", "Tilt Locked")} mode, hold the handle with both hands close to your body and walk heel to toe."
                else "Turn on ${mode("rocksteady_plus", mode("rocksteady", "stabilisation"))}, hold the camera with both hands or on a grip, and walk heel to toe.")
            else if (diff < 0) suggest(verdict, 5, "Let some shake in",
                "The original has a handheld feel. " + howTo(CameraMovement.HANDHELD))
        }

        fun horizon(targetTilt: Double?, take: ShotProfile) {
            if (targetTilt == null) return
            val tt = take.motion?.horizonTiltDeg
            if (tt == null) {
                add(MetricComparison("Horizon", "${f1(abs(targetTilt))}°", "No horizon found", MatchVerdict.UNKNOWN), 1.0); return
            }
            val diff = abs(tt - targetTilt)
            val verdict = when { diff < 2 -> MatchVerdict.MATCH; diff < 5 -> MatchVerdict.CLOSE; else -> MatchVerdict.OFF }
            add(MetricComparison("Horizon tilt", "${f1(abs(targetTilt))}°", "${f1(abs(tt))}°", verdict), 1.0)
            if (abs(targetTilt) < 2) suggest(verdict, 7, "Level the horizon",
                "It's ${f1(diff)}° off. " + if (gimbal) "${mode("tilt_locked", "Tilt Locked")} keeps the horizon level; use the level line in Shoot Mode."
                else "Turn on ${mode("horizon_balancing", "horizon levelling")} and use the level line in Shoot Mode.")
            else suggest(verdict, 7, "Match the tilted horizon",
                "The original is rolled about ${f1(abs(targetTilt))}°; yours is ${f1(abs(tt))}°. " + howTo(CameraMovement.ROLL))
        }

        fun duration(originalMs: Long, take: ShotProfile) {
            if (originalMs <= 0 || take.durationMs <= 0) return
            val verdict = if (take.durationMs >= originalMs * 0.9) MatchVerdict.MATCH else MatchVerdict.OFF
            add(MetricComparison("Length", "${f1(originalMs / 1000.0)} s", "${f1(take.durationMs / 1000.0)} s", verdict), 1.0)
            suggest(verdict, 6, "Record longer",
                "Your take is shorter than the shot you're matching. Record at least ${f1(originalMs / 1000.0 + 4)} s: 2 s of handle before and after.")
        }

        fun framing(target: Framing?, take: ShotProfile) {
            if (target == null || target == Framing.UNKNOWN) return
            if (take.framing == Framing.UNKNOWN || take.framingConfidence < MIN_CONFIDENCE) {
                add(MetricComparison("Shot size", target.label, "Unclear", MatchVerdict.UNKNOWN), 2.0); return
            }
            val ti = sizeOrder.indexOf(target); val ki = sizeOrder.indexOf(take.framing)
            val verdict = when {
                take.framing == target -> MatchVerdict.MATCH
                ti < 0 || ki < 0 -> MatchVerdict.OFF
                abs(ti - ki) == 1 -> MatchVerdict.CLOSE
                else -> MatchVerdict.OFF
            }
            add(MetricComparison("Shot size", target.label, take.framing.label, verdict), 2.0)
            val ratio = target.visibleHeightMeters?.let { a -> take.framing.visibleHeightMeters?.let { b -> a / b } }
            val move = when {
                ratio == null || ti < 0 || ki < 0 -> "Frame it as a ${target.label.lowercase()}."
                ki > ti -> "Your take is tighter. Step back to about ${f1(ratio)}× your distance."
                else -> "Your take is wider. Move in to about ${f1(ratio)}× your distance."
            }
            suggest(verdict, 3, "Frame a ${target.label.lowercase()}", "$move The lens is fixed, so move rather than zoom: digital zoom costs detail.")
        }

        fun angle(target: CameraAngle?, take: ShotProfile) {
            if (target == null || target == CameraAngle.UNKNOWN) return
            if (take.angle == CameraAngle.UNKNOWN || take.angleConfidence < MIN_CONFIDENCE) {
                add(MetricComparison("Camera angle", target.label, "Unclear", MatchVerdict.UNKNOWN), 1.5); return
            }
            val verdict = if (take.angle == target) MatchVerdict.MATCH else MatchVerdict.OFF
            add(MetricComparison("Camera angle", target.label, take.angle.label, verdict), 1.5)
            val how = when (target) {
                CameraAngle.EYE_LEVEL -> "Hold the camera at the subject's eye height, level."
                CameraAngle.LOW_ANGLE -> "Lower the camera to waist or knee height and tilt up at the subject."
                CameraAngle.HIGH_ANGLE -> "Raise the camera above eye level and tilt down at the subject."
                CameraAngle.DUTCH_ANGLE -> "Roll the camera about 15–25°. " + howTo(CameraMovement.ROLL)
                CameraAngle.BIRDS_EYE -> "Point the camera straight down from well above the subject, on a pole if you can."
                CameraAngle.WORMS_EYE -> "Put the camera on the ground, pointing up."
                CameraAngle.OVER_THE_SHOULDER -> "Shoot past the shoulder of a person in the foreground."
                CameraAngle.POV -> "Hold the camera where the character's eyes would be."
                CameraAngle.UNKNOWN -> ""
            }
            suggest(verdict, 4, "Change the angle: ${target.label}", "Yours reads as ${take.angle.label}. $how")
        }

        fun colour(originalPalette: List<Int>, takePalette: List<Int>) {
            val o = tone(originalPalette) ?: return
            val t = tone(takePalette) ?: run {
                add(MetricComparison("Exposure", "—", "Not measured", MatchVerdict.UNKNOWN), 1.0); return
            }
            val basis = "From the dominant colours; a different scene or subject also changes this."

            // Exposure, in stops of linear light.
            fun linear(l: Double) = max(l, 0.01).pow(2.2)
            val ev = ln(linear(o.luma) / linear(t.luma)) / ln(2.0)
            val evVerdict = when { abs(ev) < 0.4 -> MatchVerdict.MATCH; abs(ev) < 0.9 -> MatchVerdict.CLOSE; else -> MatchVerdict.OFF }
            fun lum(v: Double) = "${(v * 100).roundToInt()}% brightness"
            add(MetricComparison("Exposure", lum(o.luma), lum(t.luma), evVerdict, basis), 1.0)
            val stops = (abs(ev) / camera.evStep).roundToInt() * camera.evStep
            val evText = String.format(Locale.US, "%.1f", stops.coerceAtMost(3.0))
            if (ev > 0) suggest(evVerdict, 8, "Brighten by about +$evText EV",
                "Raise exposure compensation (up to +${f1(camera.evMax)} EV) or ISO, or use a lighter ND filter. Aperture is fixed on this camera, so it can't help.")
            else suggest(evVerdict, 8, "Darken by about $evText EV",
                "Lower exposure compensation (down to ${f1(camera.evMin)} EV) or add a stronger ND filter (${camera.ndFilterProductName}). Aperture is fixed on this camera, so it can't help.")

            // White balance: a lower Kelvin setting makes the picture cooler.
            val dw = t.warmth - o.warmth
            val wbVerdict = when { abs(dw) < 0.04 -> MatchVerdict.MATCH; abs(dw) < 0.09 -> MatchVerdict.CLOSE; else -> MatchVerdict.OFF }
            fun warmLabel(w: Double) = when { w > 0.12 -> "Warm"; w > 0.03 -> "Slightly warm"; w < -0.12 -> "Cool"; w < -0.03 -> "Slightly cool"; else -> "Neutral" }
            add(MetricComparison("Colour temperature", warmLabel(o.warmth), warmLabel(t.warmth), wbVerdict, basis), 1.0)
            val kelvin = ((abs(dw) * 6000 / 100).roundToInt() * 100).coerceIn(200, 2000)
            if (dw > 0) suggest(wbVerdict, 9, "Cooler white balance",
                "Your take is warmer. Lower the white balance by about $kelvin K (range ${camera.whiteBalanceMinK}–${camera.whiteBalanceMaxK} K) instead of auto.")
            else suggest(wbVerdict, 9, "Warmer white balance",
                "Your take is cooler. Raise the white balance by about $kelvin K (range ${camera.whiteBalanceMinK}–${camera.whiteBalanceMaxK} K) instead of auto.")

            val ds = t.saturation - o.saturation
            val satVerdict = when { abs(ds) < 0.08 -> MatchVerdict.MATCH; abs(ds) < 0.16 -> MatchVerdict.CLOSE; else -> MatchVerdict.OFF }
            fun satLabel(s: Double) = when { s > 0.55 -> "Vivid"; s > 0.3 -> "Natural"; else -> "Muted" }
            add(MetricComparison("Saturation", satLabel(o.saturation), satLabel(t.saturation), satVerdict, basis), 0.5)
            val log = camera.colorProfiles.firstOrNull { "log" in it.lowercase() }
            if (ds < 0) suggest(satVerdict, 10, "Add colour",
                "Your take is more muted than the original." + (log?.let { " If you shot $it, it needs a grade to look finished; otherwise raise saturation in editing." } ?: " Raise saturation in editing."))
            else suggest(satVerdict, 10, "Tone the colour down", "Your take is more saturated than the original. Lower saturation in editing" +
                (log?.let { ", or shoot $it and grade it to match" } ?: "") + ".")
        }

        fun build(basis: ComparisonBasis): TakeComparison {
            // The move is the heart of a recreation: missing it caps the score however well the rest matches.
            val moveMissed = metrics.any { it.aspect == "Camera movement" && it.verdict == MatchVerdict.OFF }
            return TakeComparison(
                basis = basis,
                score = if (weights > 0) (100 * weighted / weights).roundToInt().let { if (moveMissed) minOf(it, 60) else it } else null,
                metrics = metrics,
                suggestions = suggestions.sortedBy { it.priority }.take(6),
            )
        }
    }
}
