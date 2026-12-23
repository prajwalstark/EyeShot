package com.eyeshot.analysis.movement

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Finds the part of a recorded take to compare. Takes are recorded with still "handles" before and after the move;
 * averaging those in would make every move look slower than it was. The choice depends only on the take's own motion,
 * never on how well a section matches the original, so it can't flatter the result.
 */
object TakeWindow {
    /** Below this (fraction of frame per second) nothing in the take counts as a move. Same threshold as [MovementClassifier]. */
    private const val MOVE_THRESHOLD = 0.025
    private const val MIN_WINDOW_US = 1_000_000L

    /**
     * @param moving whether the original shot moves; for a locked-off shot the middle of the take is used.
     * @param targetUs length of the original shot, or null when there isn't one.
     */
    fun select(pairs: List<PairMotion>, moving: Boolean, targetUs: Long?): LongRange? {
        if (pairs.isEmpty()) return null
        val start = pairs.first().startUs()
        val end = pairs.last().timeUs
        val full = start..end
        if (targetUs != null) {
            if (targetUs >= (end - start) * 0.95) return full
            if (!moving) { val s = start + (end - start - targetUs) / 2; return s..(s + targetUs) }
            // The section with the largest net movement; shake cancels out in a net sum.
            val best = pairs.indices.mapNotNull { i ->
                val s = pairs[i].startUs()
                if (s + targetUs > end + 1_000) return@mapNotNull null
                val inside = pairs.drop(i).takeWhile { it.timeUs <= s + targetUs + 1_000 }
                if (inside.isEmpty()) null else s to net(inside)
            }.maxByOrNull { it.second } ?: return full
            return best.first..(best.first + targetUs)
        }
        if (!moving) return full
        val speeds = pairs.indices.map { i ->
            val near = pairs.subList((i - 1).coerceAtLeast(0), (i + 2).coerceAtMost(pairs.size))
            net(near) / near.sumOf { it.dtSeconds }.coerceAtLeast(1e-6)
        }
        val peak = speeds.max()
        if (peak < MOVE_THRESHOLD) return full
        val first = speeds.indexOfFirst { it >= peak * 0.35 }
        val last = speeds.indexOfLast { it >= peak * 0.35 }
        val s = pairs[first].startUs(); val e = pairs[last].timeUs
        return if (e - s < MIN_WINDOW_US) full else s..e
    }

    fun within(pairs: List<PairMotion>, window: LongRange): List<PairMotion> =
        pairs.filter { it.startUs() >= window.first - 1_000 && it.timeUs <= window.last + 1_000 }

    private fun PairMotion.startUs() = timeUs - (dtSeconds * 1_000_000).toLong()

    private fun net(pairs: List<PairMotion>): Double {
        val valid = pairs.filter { it.motion.vectorCount >= 4 }
        val x = valid.sumOf { it.motion.tx }; val y = valid.sumOf { it.motion.ty }; val s = valid.sumOf { it.motion.scale }
        return sqrt(x * x + y * y + s * s) + abs(valid.sumOf { it.motion.rotationRad }) / 2
    }
}
