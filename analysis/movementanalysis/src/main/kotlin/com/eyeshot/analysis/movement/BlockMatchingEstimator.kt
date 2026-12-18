package com.eyeshot.analysis.movement

import com.eyeshot.domain.model.analysis.FrameSample
import kotlin.math.abs

/**
 * Two-level pyramid block matching (sum of absolute differences) with parabolic sub-pixel refinement.
 * Pure Kotlin so it is deterministic and unit-testable; used when OpenCV is unavailable.
 */
class BlockMatchingEstimator(
    private val block: Int = 10,
    private val coarseRadius: Int = 7,
    private val fineRadius: Int = 2,
    private val minTextureVariance: Float = 30f,
) : MotionEstimator {
    override val name = "Block matching (pure Kotlin)"

    override fun vectors(prev: FrameSample, next: FrameSample): List<MotionVector> {
        val a0 = GrayImage.from(prev); val b0 = GrayImage.from(next)
        val a1 = a0.half(); val b1 = b0.half()
        val out = ArrayList<MotionVector>()
        val step = block
        val margin = block / 2 + coarseRadius * 2 + fineRadius + 1
        var y = margin
        while (y < a0.height - margin) {
            var x = margin
            while (x < a0.width - margin) {
                val variance = variance(a0, x, y, block)
                if (variance >= minTextureVariance) {
                    // Coarse search at half resolution.
                    val (cx, cy) = search(a1, b1, x / 2, y / 2, block / 2, coarseRadius, 0, 0)
                    // Refine at full resolution around the up-scaled guess.
                    val (fx, fy, sub) = searchSub(a0, b0, x, y, block, fineRadius, cx * 2, cy * 2)
                    val w = (variance / (variance + 200f)) * sub
                    out += MotionVector(x.toFloat(), y.toFloat(), fx, fy, w)
                }
                x += step
            }
            y += step
        }
        return out
    }

    private fun variance(img: GrayImage, cx: Int, cy: Int, size: Int): Float {
        val h = size / 2
        var s = 0f; var s2 = 0f; var n = 0
        for (y in cy - h until cy + h) for (x in cx - h until cx + h) {
            val v = img[x, y]; s += v; s2 += v * v; n++
        }
        val m = s / n
        return s2 / n - m * m
    }

    private fun sad(a: GrayImage, b: GrayImage, cx: Int, cy: Int, size: Int, dx: Int, dy: Int): Float {
        val h = size / 2
        var acc = 0f
        for (y in cy - h until cy + h) {
            val ya = y * a.width
            val yb = (y + dy) * b.width
            for (x in cx - h until cx + h) acc += abs(a.data[ya + x] - b.data[yb + x + dx])
        }
        return acc
    }

    private fun inBounds(img: GrayImage, cx: Int, cy: Int, size: Int, dx: Int, dy: Int): Boolean {
        val h = size / 2
        return cx - h + dx >= 0 && cy - h + dy >= 0 && cx + h + dx <= img.width && cy + h + dy <= img.height &&
            cx - h >= 0 && cy - h >= 0 && cx + h <= img.width && cy + h <= img.height
    }

    private fun search(a: GrayImage, b: GrayImage, cx: Int, cy: Int, size: Int, r: Int, gx: Int, gy: Int): Pair<Int, Int> {
        var best = Float.MAX_VALUE; var bx = gx; var by = gy
        for (dy in gy - r..gy + r) for (dx in gx - r..gx + r) {
            if (!inBounds(a, cx, cy, size, dx, dy)) continue
            val c = sad(a, b, cx, cy, size, dx, dy)
            // Small bias toward zero motion resolves ties on flat regions.
            val biased = c * (1f + 0.002f * (abs(dx) + abs(dy)))
            if (biased < best) { best = biased; bx = dx; by = dy }
        }
        return bx to by
    }

    private data class Sub(val dx: Float, val dy: Float, val quality: Float)

    private fun searchSub(a: GrayImage, b: GrayImage, cx: Int, cy: Int, size: Int, r: Int, gx: Int, gy: Int): Sub {
        val (bx, by) = search(a, b, cx, cy, size, r, gx, gy)
        fun cost(dx: Int, dy: Int) = if (inBounds(a, cx, cy, size, dx, dy)) sad(a, b, cx, cy, size, dx, dy) else Float.NaN
        val c0 = cost(bx, by)
        val cl = cost(bx - 1, by); val cr = cost(bx + 1, by)
        val cu = cost(bx, by - 1); val cd = cost(bx, by + 1)
        fun parabola(m: Float, c: Float, p: Float): Float {
            if (m.isNaN() || p.isNaN()) return 0f
            val den = m - 2 * c + p
            return if (den <= 0f) 0f else (0.5f * (m - p) / den).coerceIn(-0.5f, 0.5f)
        }
        val sx = parabola(cl, c0, cr); val sy = parabola(cu, c0, cd)
        // Distinctiveness: how much worse the neighbours are than the best match.
        val neighbours = listOf(cl, cr, cu, cd).filter { !it.isNaN() }
        val quality = if (neighbours.isEmpty() || c0.isNaN()) 0f
        else ((neighbours.min() - c0) / (neighbours.min() + 1f)).coerceIn(0.05f, 1f)
        return Sub(bx + sx, by + sy, quality)
    }
}
