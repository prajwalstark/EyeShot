package com.eyeshot.analysis.scene

import kotlin.math.max
import kotlin.math.min

enum class BoundaryKind { CUT, FADE, DISSOLVE }

data class SceneBoundary(
    /** The time at which the new shot starts. */
    val timeUs: Long,
    val kind: BoundaryKind,
    val strength: Double,
    val confidence: Float,
    /** For gradual transitions: where the transition begins/ends. */
    val transitionStartUs: Long = timeUs,
    val transitionEndUs: Long = timeUs,
)

data class DetectorConfig(
    /** 0 = fewer cuts (conservative), 1 = more cuts (sensitive). */
    val sensitivity: Float = 0.5f,
    val minShotUs: Long = 400_000,
)

/**
 * Twin-comparison shot-boundary detector (Zhang, Kankanhalli & Smoliar, 1993) on HSV histograms
 * plus pixel differences, with an adaptive upper threshold and explicit fade-to-black handling.
 */
class SceneDetector(private val config: DetectorConfig = DetectorConfig()) {

    fun detect(frames: List<FrameFeatures>): List<SceneBoundary> {
        if (frames.size < 3) return emptyList()
        val scores = DoubleArray(frames.size) { if (it == 0) 0.0 else frames[it].changeScore }

        val s = config.sensitivity.coerceIn(0f, 1f).toDouble()
        val baseHigh = 0.42 - 0.24 * s // 0.42 (conservative) .. 0.18 (sensitive)
        // Adaptive term: busy footage (lots of motion) raises the bar.
        val sorted = scores.drop(1).sorted()
        val median = sorted[sorted.size / 2]
        val p90 = sorted[(sorted.size * 9) / 10]
        val high = max(baseHigh, median + 2.5 * (p90 - median).coerceAtLeast(0.0) * (1.2 - s))
        val low = high * 0.38

        val candidates = mutableListOf<SceneBoundary>()

        // 1. Fades: runs of black frames between content.
        var i = 0
        val blackRuns = mutableListOf<IntRange>()
        while (i < frames.size) {
            if (frames[i].isBlack) {
                val start = i
                while (i < frames.size && frames[i].isBlack) i++
                blackRuns += start until i
            } else i++
        }
        val inBlack = BooleanArray(frames.size)
        for (run in blackRuns) {
            for (k in run) inBlack[k] = true
            val touchesStart = run.first == 0
            val touchesEnd = run.last == frames.lastIndex
            if (!touchesStart && !touchesEnd) {
                val t = frames[run.last + 1].timeUs
                candidates += SceneBoundary(t, BoundaryKind.FADE, 1.0, 0.85f, frames[run.first].timeUs, t)
            }
        }

        // 2. Abrupt cuts and gradual transitions.
        i = 1
        while (i < frames.size) {
            if (inBlack[i] || inBlack[i - 1]) { i++; continue }
            val d = scores[i]
            if (d >= high) {
                val conf = (0.55 + (d - high) / high * 0.6).coerceIn(0.55, 0.95).toFloat()
                candidates += SceneBoundary(frames[i].timeUs, BoundaryKind.CUT, d, conf, frames[i - 1].timeUs, frames[i].timeUs)
                i++
            } else if (d >= low) {
                // Possible gradual transition: accumulate while the change stays above the low threshold.
                val start = i
                var end = i
                var acc = 0.0
                var dips = 0
                while (end < frames.size && !inBlack[end] && scores[end] < high) {
                    if (scores[end] >= low) { acc += scores[end]; dips = 0 }
                    else if (++dips > 1) break
                    end++
                }
                end = (end - dips).coerceAtLeast(start + 1).coerceAtMost(frames.lastIndex)
                val span = ColorHistogram.distance(frames[start - 1].histogram, frames[end].histogram)
                val frameCount = end - start + 1
                if (frameCount >= 3 && span >= high * 0.9 && acc >= high) {
                    val mid = (start + end) / 2
                    candidates += SceneBoundary(
                        frames[mid].timeUs, BoundaryKind.DISSOLVE, span,
                        (0.4 + min(0.3, span - high)).toFloat(), frames[start - 1].timeUs, frames[end].timeUs,
                    )
                }
                i = max(end, start) + 1
            } else i++
        }

        return enforceMinimumGap(candidates.sortedBy { it.timeUs })
    }

    private fun enforceMinimumGap(sorted: List<SceneBoundary>): List<SceneBoundary> {
        val out = ArrayList<SceneBoundary>()
        for (b in sorted) {
            val last = out.lastOrNull()
            if (last != null && b.timeUs - last.timeUs < config.minShotUs) {
                val keepNew = b.kind == BoundaryKind.FADE && last.kind != BoundaryKind.FADE ||
                    (b.kind == last.kind && b.strength > last.strength)
                if (keepNew) out[out.lastIndex] = b
            } else out += b
        }
        return out
    }
}

data class Segment(val startUs: Long, val endUs: Long, val boundaryIn: SceneBoundary?)

object Segmenter {
    fun segments(durationUs: Long, boundaries: List<SceneBoundary>): List<Segment> {
        val sorted = boundaries.filter { it.timeUs in 1 until durationUs }.sortedBy { it.timeUs }
        val out = ArrayList<Segment>()
        var start = 0L
        var prev: SceneBoundary? = null
        for (b in sorted) {
            if (b.timeUs > start) out += Segment(start, b.timeUs, prev)
            start = b.timeUs
            prev = b
        }
        if (durationUs > start) out += Segment(start, durationUs, prev)
        return out
    }
}
