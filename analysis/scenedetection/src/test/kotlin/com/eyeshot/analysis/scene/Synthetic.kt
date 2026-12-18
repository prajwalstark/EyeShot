package com.eyeshot.analysis.scene

import com.eyeshot.domain.model.analysis.FrameSample
import kotlin.math.sin
import kotlin.random.Random

/** Deterministic synthetic "scenes": a textured canvas we can crop, shift and scale. */
class SyntheticScene(seed: Int, val w: Int = 480, val h: Int = 270, private val tint: Int = 0) {
    private val pixels: IntArray
    init {
        val rnd = Random(seed)
        val blobs = List(60) { Triple(rnd.nextInt(w), rnd.nextInt(h), rnd.nextInt(6, 26)) to rnd.nextInt(0xFFFFFF) }
        val f1 = rnd.nextDouble(0.02, 0.07); val f2 = rnd.nextDouble(0.02, 0.07)
        pixels = IntArray(w * h) { i ->
            val x = i % w; val y = i / w
            var r = (128 + 60 * sin(x * f1) + 40 * sin(y * f2)).toInt()
            var g = (110 + 50 * sin(x * f2 + y * 0.03)).toInt()
            var b = (100 + 50 * sin(y * f1 + 1)).toInt()
            for ((c, col) in blobs) {
                val dx = x - c.first; val dy = y - c.second
                if (dx * dx + dy * dy < c.third * c.third) { r = (col shr 16) and 0xFF; g = (col shr 8) and 0xFF; b = col and 0xFF }
            }
            r = (r + ((tint shr 16) and 0xFF)) / 2 + ((tint shr 16) and 0xFF) / 2
            g = (g + ((tint shr 8) and 0xFF)) / 2 + ((tint shr 8) and 0xFF) / 2
            b = (b + (tint and 0xFF)) / 2 + (tint and 0xFF) / 2
            (0xFF shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)
        }
    }

    /** Crop an outW×outH view centred at (cx, cy) with zoom factor (1 = native). */
    fun view(timeUs: Long, cx: Double, cy: Double, zoom: Double = 1.0, outW: Int = 160, outH: Int = 90, scale: Double = 2.0): FrameSample {
        val argb = IntArray(outW * outH) { i ->
            val ox = i % outW; val oy = i / outW
            val sx = (cx + (ox - outW / 2.0) * scale / zoom).toInt().coerceIn(0, w - 1)
            val sy = (cy + (oy - outH / 2.0) * scale / zoom).toInt().coerceIn(0, h - 1)
            pixels[sy * w + sx]
        }
        return FrameSample(timeUs, outW, outH, argb)
    }

    companion object {
        fun black(timeUs: Long, outW: Int = 160, outH: Int = 90) = FrameSample(timeUs, outW, outH, IntArray(outW * outH) { 0xFF050505.toInt() })
        fun blend(a: FrameSample, b: FrameSample, t: Double, timeUs: Long): FrameSample = FrameSample(timeUs, a.width, a.height, IntArray(a.argb.size) { i ->
            fun ch(p: Int, s: Int) = (p shr s) and 0xFF
            val r = (ch(a.argb[i], 16) * (1 - t) + ch(b.argb[i], 16) * t).toInt()
            val g = (ch(a.argb[i], 8) * (1 - t) + ch(b.argb[i], 8) * t).toInt()
            val bl = (ch(a.argb[i], 0) * (1 - t) + ch(b.argb[i], 0) * t).toInt()
            (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
        })
    }
}

fun features(frames: List<FrameSample>): List<FrameFeatures> {
    val out = ArrayList<FrameFeatures>()
    var prev: FrameSample? = null
    for (f in frames) {
        out += FrameFeatures.compute(f, prev, out.lastOrNull()?.histogram)
        prev = f
    }
    return out
}
