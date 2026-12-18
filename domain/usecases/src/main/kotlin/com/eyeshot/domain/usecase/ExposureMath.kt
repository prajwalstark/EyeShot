package com.eyeshot.domain.usecase

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.pow

/**
 * Exposure value relationships at a fixed aperture N:
 *   EV100 = log2(N² / t) - log2(ISO / 100)  =>  ISO = 100 · N² / (t · 2^EV100)
 */
object ExposureMath {
    val ISO_STOPS = listOf(
        50, 64, 80, 100, 125, 160, 200, 250, 320, 400, 500, 640, 800, 1000, 1250, 1600, 2000, 2500,
        3200, 4000, 5000, 6400, 8000, 10000, 12800, 16000, 20000, 25600,
    )

    fun isoFor(aperture: Double, shutterSeconds: Double, sceneEv100: Double): Double =
        100.0 * aperture * aperture / (shutterSeconds * 2.0.pow(sceneEv100))

    fun nearestIsoStop(iso: Double, min: Int, max: Int): Int =
        ISO_STOPS.filter { it in min..max }.minByOrNull { abs(ln(it.toDouble()) - ln(iso)) } ?: min.coerceAtLeast(1)

    /** Positive = image would be brighter than target by this many stops. */
    fun errorStops(requiredIso: Double, usedIso: Double): Double = log2(usedIso / requiredIso)
}
