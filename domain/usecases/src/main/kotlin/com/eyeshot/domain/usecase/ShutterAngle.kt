package com.eyeshot.domain.usecase

import com.eyeshot.domain.model.MainsFrequency
import kotlin.math.abs
import kotlin.math.ln

/** Shutter-angle helpers. 180° ≈ 1/(2 × fps): 24→1/50 (1/48 exact), 30→1/60, 60→1/120. */
object ShutterAngle {
    /** Shutter speeds commonly offered by DJI cameras (denominators). */
    val STANDARD_DENOMINATORS = listOf(
        24, 25, 30, 50, 60, 100, 120, 125, 160, 200, 240, 250, 320, 400, 480, 500, 640, 800,
        1000, 1250, 1600, 2000, 2500, 3200, 4000, 5000, 6400, 8000,
    )

    fun nearestStandard(denominator: Double): Int =
        STANDARD_DENOMINATORS.minBy { abs(ln(it.toDouble()) - ln(denominator)) }

    /**
     * Denominator for a target shutter angle. Under artificial light the result is snapped
     * to a flicker-safe multiple of the mains frequency (100/120 Hz light pulses).
     */
    fun denominatorFor(fps: Int, angleDegrees: Double = 180.0, flickerSafe: MainsFrequency? = null): Int {
        val ideal = fps * 360.0 / angleDegrees
        if (flickerSafe != null) {
            val base = flickerSafe.hz
            // Light pulses at 2×mains. Exposure times that are integer multiples of the pulse period
            // (1/100 s or 1/120 s) — i.e. 1/50, 1/100 or 1/60, 1/120 — avoid banding. Never slower than 1/fps.
            val candidates = listOf(base, base * 2).filter { it >= fps }
            if (candidates.isNotEmpty()) return candidates.minBy { abs(ln(it.toDouble()) - ln(ideal)) }
        }
        return nearestStandard(ideal).coerceAtLeast(fps)
    }

    fun angleOf(fps: Int, denominator: Int): Double = 360.0 * fps / denominator

    /** Human explanation of when to deviate from the 180° starting point. */
    fun adjustmentGuidance(fps: Int): List<String> = listOf(
        "Start at 180°: 1/${denominatorFor(fps)} for $fps fps gives natural motion blur.",
        "Go faster (e.g. 1/${denominatorFor(fps, 90.0)}) for crisp, staccato action or when you need sharp still frames — motion will look choppier.",
        "Go slower (down to 1/$fps) only in low light when you can't add light or ISO; expect more blur.",
        "Under LED/fluorescent lights use 1/50 or 1/100 (50 Hz mains) or 1/60 or 1/120 (60 Hz) to avoid flicker.",
        "In bright light, keep 180° with an ND filter instead of raising shutter speed.",
    )
}
