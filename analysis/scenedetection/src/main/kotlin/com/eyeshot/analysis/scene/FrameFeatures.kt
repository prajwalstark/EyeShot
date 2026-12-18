package com.eyeshot.analysis.scene

import com.eyeshot.domain.model.analysis.FrameSample
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Compact per-frame features so long videos can be analysed without keeping frames in memory. */
class FrameFeatures(
    val timeUs: Long,
    val histogram: FloatArray,
    val meanLuma: Double,
    /** Mean absolute luma difference to the previous sampled frame, 0..1 (0 for the first frame). */
    val pixelDiffToPrev: Double,
    /** Histogram distance to the previous sampled frame, 0..1. */
    val histDiffToPrev: Double,
    val sharpness: Double,
) {
    val isBlack: Boolean get() = meanLuma < BLACK_LUMA
    /** Combined frame-to-frame change score, 0..1. */
    val changeScore: Double get() = 0.6 * histDiffToPrev + 0.4 * pixelDiffToPrev

    companion object {
        const val BLACK_LUMA = 18.0

        fun compute(frame: FrameSample, previous: FrameSample?, previousHistogram: FloatArray?): FrameFeatures {
            val hist = ColorHistogram.of(frame)
            val pix = if (previous != null && previous.width == frame.width && previous.height == frame.height) {
                val a = frame.luma; val b = previous.luma
                var acc = 0L
                for (i in a.indices) acc += abs(a[i] - b[i])
                acc.toDouble() / a.size / 255.0
            } else 0.0
            val hd = previousHistogram?.let { ColorHistogram.distance(it, hist) } ?: 0.0
            return FrameFeatures(frame.timeUs, hist, frame.meanLuma, pix, hd, Sharpness.of(frame))
        }
    }
}

/** HSV histogram (16 hue × 4 saturation × 4 value), L1-normalised. */
object ColorHistogram {
    const val BINS = 16 * 4 * 4

    fun of(frame: FrameSample): FloatArray {
        val h = FloatArray(BINS)
        for (p in frame.argb) {
            val r = (p shr 16) and 0xFF; val g = (p shr 8) and 0xFF; val b = p and 0xFF
            val mx = max(r, max(g, b)); val mn = min(r, min(g, b))
            val v = mx
            val s = if (mx == 0) 0 else (mx - mn) * 255 / mx
            var hue = 0
            if (mx != mn) {
                val d = (mx - mn).toFloat()
                val hf = when (mx) {
                    r -> ((g - b) / d) % 6f
                    g -> (b - r) / d + 2f
                    else -> (r - g) / d + 4f
                }
                hue = (((hf * 60f) + 360f) % 360f).toInt()
            }
            val hb = (hue * 16 / 360).coerceIn(0, 15)
            val sb = (s * 4 / 256).coerceIn(0, 3)
            val vb = (v * 4 / 256).coerceIn(0, 3)
            // Desaturated pixels: hue is meaningless, collapse to hue bin 0.
            val bin = (if (sb == 0) 0 else hb) * 16 + sb * 4 + vb
            h[bin] += 1f
        }
        val n = frame.argb.size.toFloat()
        for (i in h.indices) h[i] /= n
        return h
    }

    /** Half L1 distance: 0 identical, 1 disjoint. */
    fun distance(a: FloatArray, b: FloatArray): Double {
        var d = 0.0
        for (i in a.indices) d += abs(a[i] - b[i])
        return d / 2.0
    }
}

object Sharpness {
    /** Variance of a 4-neighbour Laplacian on luma — higher is sharper. Normalised to roughly 0..1. */
    fun of(frame: FrameSample): Double {
        val w = frame.width; val h = frame.height; val l = frame.luma
        if (w < 3 || h < 3) return 0.0
        var sum = 0.0; var sumSq = 0.0; var n = 0
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            val lap = (4 * l[i] - l[i - 1] - l[i + 1] - l[i - w] - l[i + w]).toDouble()
            sum += lap; sumSq += lap * lap; n++
        }
        val mean = sum / n
        val variance = sumSq / n - mean * mean
        return (variance / 2000.0).coerceIn(0.0, 1.0)
    }
}
