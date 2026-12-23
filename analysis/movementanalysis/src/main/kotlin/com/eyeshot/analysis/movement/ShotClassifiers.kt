package com.eyeshot.analysis.movement

import com.eyeshot.domain.model.CameraAngle
import com.eyeshot.domain.model.Framing
import com.eyeshot.domain.model.TransitionType
import com.eyeshot.domain.model.analysis.SubjectRegion
import kotlin.math.abs

data class Classified<T>(val value: T, val confidence: Float, val reason: String)

object FramingClassifier {
    /**
     * Estimates shot size from the largest detected face (height relative to frame).
     * Without a face the result is a low-confidence guess based on depth-of-field cues, or UNKNOWN.
     */
    fun classify(face: SubjectRegion?, centerSharpness: Double?, edgeSharpness: Double?, horizon: HorizonLine?): Classified<Framing> {
        if (face != null && face.kind == SubjectRegion.Kind.FACE) {
            val h = face.height
            val f = when {
                h > 0.55f -> Framing.EXTREME_CLOSE_UP
                h > 0.30f -> Framing.CLOSE_UP
                h > 0.17f -> Framing.MEDIUM_CLOSE_UP
                h > 0.09f -> Framing.MEDIUM
                h > 0.035f -> Framing.WIDE
                else -> Framing.EXTREME_WIDE
            }
            return Classified(f, (0.45f + 0.4f * face.confidence).coerceAtMost(0.85f), "Face fills %.0f%% of frame height".format(h * 100))
        }
        if (centerSharpness != null && edgeSharpness != null && centerSharpness > edgeSharpness * 2.5 && centerSharpness > 0.05) {
            return Classified(Framing.CLOSE_UP, 0.3f, "Sharp centre with soft background (shallow depth of field)")
        }
        if (horizon != null && horizon.strength > 0.5) {
            return Classified(Framing.WIDE, 0.3f, "Strong horizon line suggests a wide landscape view")
        }
        return Classified(Framing.UNKNOWN, 0f, "No face or strong cue found — set framing manually")
    }
}

object AngleEstimator {
    fun classify(horizon: HorizonLine?, face: SubjectRegion?): Classified<CameraAngle> {
        if (horizon != null) {
            val tilt = abs(horizon.tiltDegrees)
            if (tilt in 7.0..40.0 && horizon.strength > 0.45) {
                return Classified(CameraAngle.DUTCH_ANGLE, (0.4 + horizon.strength * 0.4).toFloat().coerceAtMost(0.8f), "Horizon tilted %.0f°".format(horizon.tiltDegrees))
            }
            if (horizon.strength > 0.45) {
                if (horizon.yNormalized > 0.78) return Classified(CameraAngle.LOW_ANGLE, 0.35f, "Horizon near the bottom — camera tilted up")
                if (horizon.yNormalized < 0.2) return Classified(CameraAngle.HIGH_ANGLE, 0.35f, "Horizon near the top — camera tilted down")
            }
        }
        if (face != null && face.kind == SubjectRegion.Kind.FACE) {
            if (face.centerY > 0.62f) return Classified(CameraAngle.HIGH_ANGLE, 0.25f, "Subject sits low in frame")
        }
        return Classified(CameraAngle.EYE_LEVEL, 0.2f, "Assumed eye level (no strong angle cue)")
    }
}

object TransitionClassifier {
    /**
     * The motion pairs just before and just after a boundary, within [windowUs]. A pair that spans the
     * boundary is left out of both: it compares frames from two different shots, so its "motion" is
     * meaningless and would read as a whip pan or a zoom.
     *
     * @param transitionStartUs last frame of the outgoing shot; [transitionEndUs] first frame of the incoming one.
     */
    fun pairsAround(
        pairs: List<PairMotion>,
        transitionStartUs: Long,
        transitionEndUs: Long,
        windowUs: Long,
    ): Pair<List<PairMotion>, List<PairMotion>> {
        val tolerance = 1_000L
        fun startOf(p: PairMotion) = p.timeUs - (p.dtSeconds * 1_000_000).toLong()
        val before = pairs.filter { it.timeUs <= transitionStartUs + tolerance && it.timeUs >= transitionStartUs - windowUs }
        val after = pairs.filter { startOf(it) >= transitionEndUs - tolerance && it.timeUs <= transitionEndUs + windowUs }
        return before to after
    }

    /**
     * @param before motion of the last pairs before the boundary; [after] of the first pairs after.
     * @param structuralSimilarity edge-layout similarity of the frames on either side (0..1), if known.
     */
    fun classify(
        kind: com.eyeshot.analysis.scene.BoundaryKind?,
        before: List<PairMotion>,
        after: List<PairMotion>,
        structuralSimilarity: Double?,
    ): Classified<TransitionType> {
        if (kind == null) return Classified(TransitionType.NONE, 1f, "Start of video")
        when (kind) {
            com.eyeshot.analysis.scene.BoundaryKind.FADE -> return Classified(TransitionType.FADE, 0.85f, "Frames dip to black")
            com.eyeshot.analysis.scene.BoundaryKind.DISSOLVE -> return Classified(TransitionType.DISSOLVE, 0.55f, "Gradual blend between shots")
            com.eyeshot.analysis.scene.BoundaryKind.CUT -> Unit
        }
        fun speed(p: List<PairMotion>) = p.map { abs(it.motion.tx) / it.dtSeconds }.maxOrNull() ?: 0.0
        fun zoom(p: List<PairMotion>) = p.map { abs(it.motion.scale) / it.dtSeconds }.maxOrNull() ?: 0.0
        fun blur(p: List<PairMotion>) = p.map { it.sharpness }.minOrNull() ?: 1.0
        val sb = speed(before); val sa = speed(after)
        val blurry = minOf(blur(before), blur(after)) < 0.04
        if ((sb > 0.9 || sa > 0.9) && blurry) return Classified(TransitionType.WHIP_PAN, 0.6f, "Very fast horizontal motion and blur around the cut")
        if (zoom(before) > 0.4 || zoom(after) > 0.4) return Classified(TransitionType.ZOOM_TRANSITION, 0.5f, "Rapid scale change around the cut")
        val dirBefore = before.sumOf { it.motion.tx }; val dirAfter = after.sumOf { it.motion.tx }
        if (sb > 0.12 && sa > 0.12 && dirBefore * dirAfter > 0) return Classified(TransitionType.MOVEMENT_CUT, 0.45f, "Camera motion continues in the same direction across the cut")
        if (structuralSimilarity != null && structuralSimilarity > 0.6) return Classified(TransitionType.MATCH_CUT, 0.35f, "Similar composition on both sides of the cut")
        return Classified(TransitionType.CUT, 0.75f, "Abrupt change between frames")
    }
}
