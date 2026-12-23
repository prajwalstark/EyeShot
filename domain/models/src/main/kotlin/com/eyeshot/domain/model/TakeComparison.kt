package com.eyeshot.domain.model

import kotlinx.serialization.Serializable

/** What EyeShot measured in one shot: a detected reference shot, or a recorded take treated as one shot. */
@Serializable
data class ShotProfile(
    /** Length of the shot, or of the whole recording for a take. */
    val durationMs: Long,
    val movement: CameraMovement,
    val movementConfidence: Float,
    val movementAlternatives: List<CameraMovement> = emptyList(),
    val motion: MotionStats?,
    val framing: Framing,
    val framingConfidence: Float,
    val angle: CameraAngle,
    val angleConfidence: Float,
    /** Dominant colours (ARGB), most common first. */
    val palette: List<Int>,
)

fun DetectedShot.toProfile(): ShotProfile {
    // Values the user set or corrected are what they want matched, whatever the detector's confidence was.
    val byUser = origin == DataOrigin.USER_EDITED || origin == DataOrigin.MANUAL
    fun conf(detected: Float) = if (byUser) 1f else detected
    return ShotProfile(
        durationMs = durationMs, movement = movement, movementConfidence = conf(confidence.movement), movementAlternatives = movementAlternatives,
        motion = motion, framing = framing, framingConfidence = conf(confidence.framing), angle = angle, angleConfidence = conf(confidence.angle),
        palette = palette,
    )
}

/** What the take was compared against. The UI always says which, so a technique comparison never passes for a clip comparison. */
enum class ComparisonBasis(val label: String) {
    REFERENCE_SHOT("Compared with the original shot"),
    TECHNIQUE("Compared with what the technique calls for. There's no analysed original clip for this shot"),
}

enum class MatchVerdict(val label: String) { MATCH("Match"), CLOSE("Close"), OFF("Missed"), UNKNOWN("Not measured") }

data class MetricComparison(
    val aspect: String,
    val original: String,
    val take: String,
    val verdict: MatchVerdict,
    val note: String? = null,
)

/** One thing to change on the next take; [priority] 1 is the most important. */
data class Suggestion(val title: String, val detail: String, val priority: Int)

data class TakeComparison(
    val basis: ComparisonBasis,
    /** 0–100, from the aspects that could be measured; null when nothing could be compared. */
    val score: Int?,
    val metrics: List<MetricComparison>,
    val suggestions: List<Suggestion>,
)

/** A recorded take, measured on this phone as a single shot. */
@Serializable
data class MeasuredTake(
    val uri: String,
    val name: String,
    val profile: ShotProfile,
    val thumbnailPath: String?,
    /** The section that was measured: handles before and after the move are left out. */
    val windowStartMs: Long,
    val windowEndMs: Long,
    /** How it was measured, e.g. "MediaCodec · OpenCV flow · ML framing". */
    val engine: String,
    val measuredAt: Long,
)
