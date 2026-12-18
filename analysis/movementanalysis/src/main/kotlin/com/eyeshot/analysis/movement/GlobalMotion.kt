package com.eyeshot.analysis.movement

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Similarity motion about the image centre, normalised to the frame:
 *   dx = tx + a·x' − b·y',  dy = ty + b·x' + a·y'   (x', y' centred pixel coords)
 * where (a ≈ scale − 1) and (b ≈ rotation in radians).
 */
data class GlobalMotion(
    /** Translation as a fraction of frame width / height. */
    val tx: Double,
    val ty: Double,
    val scale: Double,
    val rotationRad: Double,
    val inlierRatio: Double,
    /** Mean residual motion of the centre region (fraction of width/height) — subject motion. */
    val centerResidualX: Double,
    val centerResidualY: Double,
    /** Spread of residual magnitudes (fraction of width) — a depth/parallax cue. */
    val parallax: Double,
    val vectorCount: Int,
) {
    companion object {
        val NONE = GlobalMotion(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0)
    }
}

object GlobalMotionFitter {

    fun fit(vectors: List<MotionVector>, width: Int, height: Int): GlobalMotion {
        val usable = vectors.filter { it.weight > 0.01f }
        if (usable.size < 4) return GlobalMotion.NONE
        val cx = width / 2.0; val cy = height / 2.0
        var inliers = usable
        var params = solve(inliers, cx, cy) ?: return GlobalMotion.NONE
        repeat(2) {
            val res = usable.map { residual(it, params, cx, cy) }
            val sortedRes = res.sorted()
            val med = sortedRes[sortedRes.size / 2]
            val thr = maxOf(0.75, med * 2.5)
            val next = usable.filterIndexed { i, _ -> res[i] <= thr }
            if (next.size >= 4) {
                inliers = next
                params = solve(inliers, cx, cy) ?: params
            }
        }
        val (tx, ty, a, b) = params
        // Residual analysis. Parallax = spread of 3×3 region-mean residuals: per-vector noise averages out,
        // while genuine depth differences (near vs far regions moving differently) remain.
        var cxSum = 0.0; var cySum = 0.0; var cw = 0.0
        val rSumX = DoubleArray(9); val rSumY = DoubleArray(9); val rW = DoubleArray(9); val rN = IntArray(9)
        for (v in usable) {
            val px = v.x - cx; val py = v.y - cy
            val rx = v.dx - (tx + a * px - b * py)
            val ry = v.dy - (ty + b * px + a * py)
            val region = (v.y * 3 / height).toInt().coerceIn(0, 2) * 3 + (v.x * 3 / width).toInt().coerceIn(0, 2)
            rSumX[region] += rx * v.weight; rSumY[region] += ry * v.weight; rW[region] += v.weight; rN[region]++
            if (abs(px) < width * 0.22 && abs(py) < height * 0.25) {
                cxSum += rx * v.weight; cySum += ry * v.weight; cw += v.weight
            }
        }
        val means = (0 until 9).filter { rN[it] >= 2 && rW[it] > 0 }.map { rSumX[it] / rW[it] to rSumY[it] / rW[it] }
        val spread = if (means.size < 3) 0.0 else {
            val mx = means.sumOf { it.first } / means.size; val my = means.sumOf { it.second } / means.size
            sqrt(means.sumOf { (it.first - mx) * (it.first - mx) + (it.second - my) * (it.second - my) } / means.size)
        }
        return GlobalMotion(
            tx = tx / width,
            ty = ty / height,
            scale = a,
            rotationRad = b,
            inlierRatio = inliers.size.toDouble() / usable.size,
            centerResidualX = if (cw > 0) cxSum / cw / width else 0.0,
            centerResidualY = if (cw > 0) cySum / cw / height else 0.0,
            parallax = spread / width,
            vectorCount = usable.size,
        )
    }

    private fun residual(v: MotionVector, p: DoubleArray, cx: Double, cy: Double): Double {
        val px = v.x - cx; val py = v.y - cy
        val rx = v.dx - (p[0] + p[2] * px - p[3] * py)
        val ry = v.dy - (p[1] + p[3] * px + p[2] * py)
        return sqrt(rx * rx + ry * ry)
    }

    /** Weighted linear least squares for [tx, ty, a, b]. */
    private fun solve(vs: List<MotionVector>, cx: Double, cy: Double): DoubleArray? {
        val ata = Array(4) { DoubleArray(4) }
        val atb = DoubleArray(4)
        for (v in vs) {
            val w = v.weight.toDouble()
            val px = v.x - cx; val py = v.y - cy
            val r1 = doubleArrayOf(1.0, 0.0, px, -py)
            val r2 = doubleArrayOf(0.0, 1.0, py, px)
            for (i in 0 until 4) {
                for (j in 0 until 4) ata[i][j] += w * (r1[i] * r1[j] + r2[i] * r2[j])
                atb[i] += w * (r1[i] * v.dx + r2[i] * v.dy)
            }
        }
        return gaussSolve(ata, atb)
    }

    private fun gaussSolve(m: Array<DoubleArray>, rhs: DoubleArray): DoubleArray? {
        val n = rhs.size
        val a = Array(n) { i -> DoubleArray(n + 1) { j -> if (j < n) m[i][j] else rhs[i] } }
        for (col in 0 until n) {
            var pivot = col
            for (r in col + 1 until n) if (abs(a[r][col]) > abs(a[pivot][col])) pivot = r
            if (abs(a[pivot][col]) < 1e-9) return null
            val tmp = a[col]; a[col] = a[pivot]; a[pivot] = tmp
            for (r in 0 until n) if (r != col) {
                val f = a[r][col] / a[col][col]
                for (c in col..n) a[r][c] -= f * a[col][c]
            }
        }
        return DoubleArray(n) { a[it][n] / a[it][it] }
    }
}

private operator fun DoubleArray.component1() = this[0]
private operator fun DoubleArray.component2() = this[1]
private operator fun DoubleArray.component3() = this[2]
private operator fun DoubleArray.component4() = this[3]
