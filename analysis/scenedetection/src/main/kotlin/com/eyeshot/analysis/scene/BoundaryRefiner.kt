package com.eyeshot.analysis.scene

import com.eyeshot.domain.model.analysis.FrameSample

/**
 * Narrows a hard cut detected between two coarse samples to within [toleranceUs] by bisection,
 * decoding only a handful of extra frames.
 */
class BoundaryRefiner(
    private val toleranceUs: Long = 50_000,
    private val maxIterations: Int = 5,
) {
    suspend fun refine(
        boundary: SceneBoundary,
        frameAt: suspend (Long) -> FrameSample?,
    ): SceneBoundary {
        if (boundary.kind != BoundaryKind.CUT) return boundary
        var lo = boundary.transitionStartUs
        var hi = boundary.transitionEndUs
        if (hi - lo <= toleranceUs) return boundary
        var left = frameAt(lo) ?: return boundary
        var right = frameAt(hi) ?: return boundary
        var leftH = ColorHistogram.of(left)
        var rightH = ColorHistogram.of(right)
        var iter = 0
        while (hi - lo > toleranceUs && iter++ < maxIterations) {
            val mid = (lo + hi) / 2
            val m = frameAt(mid) ?: break
            val mh = ColorHistogram.of(m)
            val dl = ColorHistogram.distance(leftH, mh)
            val dr = ColorHistogram.distance(mh, rightH)
            if (dl > dr) { hi = mid; right = m; rightH = mh } else { lo = mid; left = m; leftH = mh }
        }
        return boundary.copy(timeUs = hi, transitionStartUs = lo, transitionEndUs = hi)
    }
}
