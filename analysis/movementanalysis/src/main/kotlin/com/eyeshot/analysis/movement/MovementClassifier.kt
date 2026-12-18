package com.eyeshot.analysis.movement

import com.eyeshot.domain.model.CameraMovement
import com.eyeshot.domain.model.MotionStats
import com.eyeshot.domain.model.SubjectMovement
import kotlin.math.abs
import kotlin.math.sqrt

/** Motion between two consecutive samples. */
data class PairMotion(val timeUs: Long, val dtSeconds: Double, val motion: GlobalMotion, val sharpness: Double)

data class MovementResult(
    val movement: CameraMovement,
    val alternatives: List<CameraMovement>,
    val confidence: Float,
    val subject: SubjectMovement,
    val stats: MotionStats,
)

/**
 * Classifies the dominant camera movement of a shot from per-pair global motion.
 * Results are approximate: zoom vs dolly and orbit vs tracking are ambiguous from 2D motion,
 * so plausible alternatives are reported and confidence is capped.
 */
object MovementClassifier {
    private const val TRANSLATE_THRESHOLD = 0.025 // fraction of frame per second
    private const val SCALE_THRESHOLD = 0.025     // relative scale per second
    private const val ROLL_THRESHOLD_DEG = 4.0
    private const val JITTER_THRESHOLD = 0.012
    private const val PARALLAX_HIGH = 0.006

    fun classify(pairs: List<PairMotion>): MovementResult {
        val valid = pairs.filter { it.motion.vectorCount >= 4 && it.dtSeconds > 0 }
        if (valid.isEmpty()) {
            return MovementResult(CameraMovement.UNKNOWN, emptyList(), 0f, SubjectMovement.UNKNOWN, MotionStats())
        }
        val total = valid.sumOf { it.dtSeconds }
        val dx = valid.sumOf { it.motion.tx } / total
        val dy = valid.sumOf { it.motion.ty } / total
        val sc = valid.sumOf { it.motion.scale } / total
        val rot = Math.toDegrees(valid.sumOf { it.motion.rotationRad }) / total
        val parallax = valid.map { it.motion.parallax }.average()
        val cRx = valid.sumOf { it.motion.centerResidualX } / total
        val cRy = valid.sumOf { it.motion.centerResidualY } / total
        val inliers = valid.map { it.motion.inlierRatio }.average()
        val sharp = valid.map { it.sharpness }.average()

        // Jitter: frame-to-frame variation of per-pair velocity around its moving average.
        val vx = valid.map { it.motion.tx / it.dtSeconds }
        val vy = valid.map { it.motion.ty / it.dtSeconds }
        val jitter = (detrendedStd(vx) + detrendedStd(vy)) / 2 * valid.first().dtSeconds

        val stats = MotionStats(
            dxPerSec = dx, dyPerSec = dy, scalePerSec = sc, rotationDegPerSec = rot, jitter = jitter,
            parallax = parallax, centerResidualDx = cRx, centerResidualDy = cRy, meanSharpness = sharp,
        )

        // Consistency: share of pairs agreeing with the dominant direction.
        fun agreement(values: List<Double>, sign: Double) = values.count { it * sign > 0 }.toDouble() / values.size

        val absDx = abs(dx); val absDy = abs(dy); val absSc = abs(sc)
        var movement: CameraMovement
        val alternatives = mutableListOf<CameraMovement>()
        var strength: Double
        var consistency: Double

        when {
            abs(rot) > ROLL_THRESHOLD_DEG && abs(rot) / 60.0 > maxOf(absDx, absDy) -> {
                movement = CameraMovement.ROLL
                strength = abs(rot) / ROLL_THRESHOLD_DEG
                consistency = agreement(valid.map { it.motion.rotationRad }, rot)
            }
            absSc > SCALE_THRESHOLD && absSc * 2 > maxOf(absDx, absDy) -> {
                val inward = sc > 0
                movement = if (inward) CameraMovement.PUSH_IN else CameraMovement.PULL_OUT
                if (parallax < PARALLAX_HIGH / 2) alternatives += if (inward) CameraMovement.ZOOM_IN else CameraMovement.ZOOM_OUT
                alternatives += if (inward) CameraMovement.DOLLY_IN else CameraMovement.DOLLY_OUT
                strength = absSc / SCALE_THRESHOLD
                consistency = agreement(valid.map { it.motion.scale }, sc)
            }
            absDx > TRANSLATE_THRESHOLD && absDx >= absDy -> {
                // Content moving right (+dx) means the camera turns/moves left.
                val cameraLeft = dx > 0
                val subjectAbs = dx + cRx
                val subjectHeld = abs(subjectAbs) < absDx * 0.35
                movement = when {
                    subjectHeld && parallax > PARALLAX_HIGH -> {
                        alternatives += CameraMovement.TRACKING
                        if (cameraLeft) CameraMovement.ORBIT_LEFT else CameraMovement.ORBIT_RIGHT
                    }
                    parallax > PARALLAX_HIGH * 1.5 -> {
                        alternatives += if (cameraLeft) CameraMovement.PAN_LEFT else CameraMovement.PAN_RIGHT
                        alternatives += CameraMovement.TRACKING
                        CameraMovement.PARALLAX
                    }
                    else -> {
                        if (parallax > PARALLAX_HIGH) alternatives += CameraMovement.TRACKING
                        if (cameraLeft) CameraMovement.PAN_LEFT else CameraMovement.PAN_RIGHT
                    }
                }
                strength = absDx / TRANSLATE_THRESHOLD
                consistency = agreement(valid.map { it.motion.tx }, dx)
            }
            absDy > TRANSLATE_THRESHOLD -> {
                // Content moving down (+dy) means the camera tilts/moves up.
                val up = dy > 0
                movement = if (parallax > PARALLAX_HIGH * 1.5) {
                    alternatives += if (up) CameraMovement.TILT_UP else CameraMovement.TILT_DOWN
                    if (up) CameraMovement.CRANE_UP else CameraMovement.CRANE_DOWN
                } else {
                    alternatives += if (up) CameraMovement.CRANE_UP else CameraMovement.CRANE_DOWN
                    if (up) CameraMovement.TILT_UP else CameraMovement.TILT_DOWN
                }
                strength = absDy / TRANSLATE_THRESHOLD
                consistency = agreement(valid.map { it.motion.ty }, dy)
            }
            jitter > JITTER_THRESHOLD -> {
                movement = CameraMovement.HANDHELD
                strength = jitter / JITTER_THRESHOLD
                consistency = 0.7
            }
            else -> {
                movement = CameraMovement.STATIC
                if (jitter > JITTER_THRESHOLD * 0.6) alternatives += CameraMovement.HANDHELD
                strength = 1.5
                consistency = 0.85
            }
        }
        if (movement != CameraMovement.HANDHELD && movement != CameraMovement.STATIC && jitter > JITTER_THRESHOLD * 1.5) {
            alternatives += CameraMovement.HANDHELD
        }

        val strengthTerm = ((strength - 1.0) / 3.0).coerceIn(0.0, 1.0)
        val coverage = (valid.size.toDouble() / pairs.size.coerceAtLeast(1)).coerceIn(0.0, 1.0)
        val confidence = (0.25 + 0.3 * strengthTerm + 0.2 * consistency + 0.15 * inliers + 0.1 * coverage)
            .coerceIn(0.1, 0.9)
        val penalty = if (alternatives.isNotEmpty()) 0.85 else 1.0

        val subject = when {
            valid.size < 2 -> SubjectMovement.UNKNOWN
            abs(cRx) > 0.03 && abs(cRx) >= abs(cRy) -> if (cRx > 0) SubjectMovement.MOVING_RIGHT else SubjectMovement.MOVING_LEFT
            abs(cRy) > 0.03 -> if (cRy > 0) SubjectMovement.MOVING_DOWN else SubjectMovement.MOVING_UP
            else -> SubjectMovement.NONE
        }

        return MovementResult(movement, alternatives.distinct(), (confidence * penalty).toFloat(), subject, stats)
    }

    private fun detrendedStd(v: List<Double>): Double {
        if (v.size < 3) return 0.0
        val residuals = v.indices.map { i ->
            val lo = maxOf(0, i - 2); val hi = minOf(v.lastIndex, i + 2)
            v[i] - v.subList(lo, hi + 1).average()
        }
        val m = residuals.average()
        return sqrt(residuals.sumOf { (it - m) * (it - m) } / residuals.size)
    }
}
