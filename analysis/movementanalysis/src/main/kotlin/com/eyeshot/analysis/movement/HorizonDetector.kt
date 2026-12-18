package com.eyeshot.analysis.movement

import com.eyeshot.domain.model.analysis.FrameSample
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class HorizonLine(val tiltDegrees: Double, val yNormalized: Double, val strength: Double)

/** Finds the dominant near-horizontal straight edge with a small Hough transform (±40°). */
object HorizonDetector {
    fun detect(frame: FrameSample, maxTiltDeg: Int = 40): HorizonLine? {
        val w = frame.width; val h = frame.height; val l = frame.luma
        if (w < 16 || h < 16) return null
        val mags = FloatArray(w * h)
        val gyArr = FloatArray(w * h)
        var magSum = 0.0
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            val gx = (l[i - w + 1] + 2 * l[i + 1] + l[i + w + 1] - l[i - w - 1] - 2 * l[i - 1] - l[i + w - 1]).toFloat()
            val gy = (l[i + w - 1] + 2 * l[i + w] + l[i + w + 1] - l[i - w - 1] - 2 * l[i - w] - l[i - w + 1]).toFloat()
            val m = sqrt(gx * gx + gy * gy)
            mags[i] = m; gyArr[i] = gy; magSum += m
        }
        val mean = magSum / (w * h)
        val threshold = (mean * 2.5).coerceAtLeast(60.0)
        val angles = (-maxTiltDeg..maxTiltDeg).toList()
        val diag = sqrt((w * w + h * h).toDouble())
        val rhoBins = (2 * diag).toInt() + 1
        val acc = Array(angles.size) { IntArray(rhoBins) }
        val cosT = angles.map { cos(Math.toRadians(it + 90.0)) }
        val sinT = angles.map { sin(Math.toRadians(it + 90.0)) }
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            // Mostly horizontal edges have strong vertical gradients.
            if (mags[i] < threshold || abs(gyArr[i]) < mags[i] * 0.6f) continue
            for (a in angles.indices) {
                val rho = (x * cosT[a] + y * sinT[a] + diag).toInt()
                if (rho in 0 until rhoBins) acc[a][rho]++
            }
        }
        var best = 0; var bestA = 0; var bestR = 0
        for (a in acc.indices) for (r in acc[a].indices) if (acc[a][r] > best) { best = acc[a][r]; bestA = a; bestR = r }
        val strength = best.toDouble() / w
        if (strength < 0.35) return null
        val theta = angles[bestA].toDouble()
        val rho = bestR - diag
        // Line: x·cos(θ+90) + y·sin(θ+90) = ρ → y at the centre column.
        val s = sin(Math.toRadians(theta + 90)); val c = cos(Math.toRadians(theta + 90))
        val yCenter = if (abs(s) > 1e-6) (rho - (w / 2.0) * c) / s else h / 2.0
        // Positive tilt = line rises to the right (clockwise camera roll).
        return HorizonLine(tiltDegrees = -theta, yNormalized = (yCenter / h).coerceIn(0.0, 1.0), strength = strength.coerceAtMost(1.0))
    }
}
