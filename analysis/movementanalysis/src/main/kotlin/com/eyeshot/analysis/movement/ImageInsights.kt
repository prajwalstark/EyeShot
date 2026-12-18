package com.eyeshot.analysis.movement

import com.eyeshot.domain.model.analysis.FrameSample
import com.eyeshot.domain.model.analysis.SubjectRegion
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random

/** Dominant colours by k-means (deterministic seed) — used for colour palette references. */
object PaletteExtractor {
    fun extract(frame: FrameSample, k: Int = 5, iterations: Int = 8): List<Int> {
        val step = maxOf(1, frame.argb.size / 1500)
        val px = (frame.argb.indices step step).map { frame.argb[it] }
        if (px.isEmpty()) return emptyList()
        val rnd = Random(42)
        fun rgb(p: Int) = Triple((p shr 16) and 0xFF, (p shr 8) and 0xFF, p and 0xFF)
        fun dist(a: Triple<Int, Int, Int>, b: DoubleArray): Double {
            val dr = a.first - b[0]; val dg = a.second - b[1]; val db = a.third - b[2]
            return dr * dr + dg * dg + db * db
        }
        val points = px.map(::rgb)
        val centers = ArrayList<DoubleArray>()
        centers += points[rnd.nextInt(points.size)].let { doubleArrayOf(it.first.toDouble(), it.second.toDouble(), it.third.toDouble()) }
        while (centers.size < k) { // k-means++ seeding
            val d = points.map { p -> centers.minOf { dist(p, it) } }
            val total = d.sum()
            if (total <= 0) break
            var r = rnd.nextDouble() * total
            var idx = 0
            while (idx < d.lastIndex && r > d[idx]) { r -= d[idx]; idx++ }
            centers += points[idx].let { doubleArrayOf(it.first.toDouble(), it.second.toDouble(), it.third.toDouble()) }
        }
        val counts = IntArray(centers.size)
        repeat(iterations) {
            val sums = Array(centers.size) { DoubleArray(3) }
            counts.fill(0)
            for (p in points) {
                val c = centers.indices.minBy { dist(p, centers[it]) }
                sums[c][0] += p.first.toDouble(); sums[c][1] += p.second.toDouble(); sums[c][2] += p.third.toDouble(); counts[c]++
            }
            for (c in centers.indices) if (counts[c] > 0) for (j in 0..2) centers[c][j] = sums[c][j] / counts[c]
        }
        return centers.indices.sortedByDescending { counts[it] }.filter { counts[it] > 0 }.map { c ->
            val r = centers[c][0].toInt().coerceIn(0, 255); val g = centers[c][1].toInt().coerceIn(0, 255); val b = centers[c][2].toInt().coerceIn(0, 255)
            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
    }
}

/** Rough lighting description from brightness distribution (and the face region, when known). */
object LightingEstimator {
    fun describe(frame: FrameSample, face: SubjectRegion?): String {
        val w = frame.width; val h = frame.height; val l = frame.luma
        val x0: Int; val x1: Int; val y0: Int; val y1: Int
        if (face != null) {
            x0 = ((face.centerX - face.width / 2) * w).toInt().coerceIn(0, w - 2)
            x1 = ((face.centerX + face.width / 2) * w).toInt().coerceIn(x0 + 2, w)
            y0 = ((face.centerY - face.height / 2) * h).toInt().coerceIn(0, h - 2)
            y1 = ((face.centerY + face.height / 2) * h).toInt().coerceIn(y0 + 2, h)
        } else { x0 = w / 4; x1 = 3 * w / 4; y0 = h / 4; y1 = 3 * h / 4 }
        val mid = (x0 + x1) / 2
        var left = 0.0; var right = 0.0; var nl = 0; var nr = 0; var subject = 0.0; var ns = 0
        for (y in y0 until y1) for (x in x0 until x1) {
            val v = l[y * w + x].toDouble()
            subject += v; ns++
            if (x < mid) { left += v; nl++ } else { right += v; nr++ }
        }
        left /= nl.coerceAtLeast(1); right /= nr.coerceAtLeast(1); subject /= ns.coerceAtLeast(1)
        val overall = frame.meanLuma
        val key = when {
            overall < 60 -> "Low-key (dark, moody)"
            overall > 170 -> "High-key (bright, airy)"
            else -> "Mid-key"
        }
        val side = when {
            left > right * 1.25 -> "key light from frame-left"
            right > left * 1.25 -> "key light from frame-right"
            else -> "even/frontal light"
        }
        val back = if (face != null && subject < overall * 0.75) ", subject backlit" else ""
        return "$key, $side$back"
    }
}

/** Compares a captured take with the reference frame for the Take Comparison tool. */
object CompositionMatcher {
    data class Match(val score: Int, val offsetX: Double, val offsetY: Double, val advice: List<String>)

    fun compare(reference: FrameSample, take: FrameSample): Match {
        require(reference.width == take.width && reference.height == take.height) { "Frames must share a size" }
        val edgeA = gradient(reference); val edgeB = gradient(take)
        val structure = ncc(edgeA, edgeB).coerceIn(0.0, 1.0)
        val colour = 1.0 - com.eyeshot.analysis.scene.ColorHistogram.distance(
            com.eyeshot.analysis.scene.ColorHistogram.of(reference), com.eyeshot.analysis.scene.ColorHistogram.of(take),
        )
        val brightness = 1.0 - (abs(reference.meanLuma - take.meanLuma) / 255.0)
        val motion = GlobalMotionFitter.fit(BlockMatchingEstimator(block = 8, coarseRadius = 8).vectors(take, reference), take.width, take.height)
        val advice = mutableListOf<String>()
        if (motion.vectorCount >= 4) {
            if (motion.tx > 0.04) advice += "Pan slightly left — the scene sits too far left of the reference"
            if (motion.tx < -0.04) advice += "Pan slightly right"
            if (motion.ty > 0.04) advice += "Tilt up slightly"
            if (motion.ty < -0.04) advice += "Tilt down slightly"
            if (motion.scale > 0.04) advice += "Move closer — the reference is tighter"
            if (motion.scale < -0.04) advice += "Step back — the reference is wider"
        }
        if (take.meanLuma < reference.meanLuma - 25) advice += "Your take is darker — raise ISO or add light"
        if (take.meanLuma > reference.meanLuma + 25) advice += "Your take is brighter — lower ISO or add ND"
        if (advice.isEmpty()) advice += "Composition is close to the reference"
        val score = (100 * (0.55 * structure + 0.3 * colour + 0.15 * brightness)).toInt().coerceIn(0, 100)
        return Match(score, motion.tx, motion.ty, advice)
    }

    /** Edge-layout similarity only (ignores colour) — used to spot match cuts. */
    fun structuralSimilarity(a: FrameSample, b: FrameSample): Double =
        if (a.width != b.width || a.height != b.height) 0.0 else ncc(gradient(a), gradient(b)).coerceIn(0.0, 1.0)

    private fun gradient(f: FrameSample): DoubleArray {
        val w = f.width; val h = f.height; val l = f.luma
        val out = DoubleArray(w * h)
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            val gx = (l[i + 1] - l[i - 1]).toDouble(); val gy = (l[i + w] - l[i - w]).toDouble()
            out[i] = sqrt(gx * gx + gy * gy)
        }
        return out
    }

    fun ncc(a: DoubleArray, b: DoubleArray): Double {
        val ma = a.average(); val mb = b.average()
        var num = 0.0; var da = 0.0; var db = 0.0
        for (i in a.indices) { val x = a[i] - ma; val y = b[i] - mb; num += x * y; da += x * x; db += y * y }
        return if (da == 0.0 || db == 0.0) 0.0 else num / sqrt(da * db)
    }
}
