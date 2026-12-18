package com.eyeshot.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class ReferenceSource { LOCAL_FILE, DIRECT_URL, PLATFORM_LINK, DEMO }

@Serializable
enum class AnalysisStatus { IMPORTED, QUEUED, DOWNLOADING, ANALYZING, ANALYZED, FAILED, CANCELLED, LINK_ONLY }

data class ReferenceVideo(
    val id: Long,
    val displayName: String,
    val uri: String?,
    val source: ReferenceSource,
    val sourceUrl: String?,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val frameRate: Float?,
    val sizeBytes: Long?,
    val status: AnalysisStatus,
    val progress: Float,
    val progressMessage: String?,
    val errorMessage: String?,
    val analysisEngine: String?,
    val posterPath: String?,
    val createdAt: Long,
    val analyzedAt: Long?,
) {
    val isDemo: Boolean get() = source == ReferenceSource.DEMO
    val aspectLabel: String get() = if (width > 0 && height > 0) Resolution("", width, height).aspect else "?"
}

@Serializable
data class MotionStats(
    /** Mean horizontal image motion, fraction of frame width per second (+ = content moves right). */
    val dxPerSec: Double = 0.0,
    /** Mean vertical image motion, fraction of frame height per second (+ = content moves down). */
    val dyPerSec: Double = 0.0,
    /** Zoom/scale rate per second (0.1 = content grows 10%/s). */
    val scalePerSec: Double = 0.0,
    /** Roll rate in degrees per second. */
    val rotationDegPerSec: Double = 0.0,
    /** High-frequency shake (fraction of frame). */
    val jitter: Double = 0.0,
    /** Difference between centre and edge motion (depth cue). */
    val parallax: Double = 0.0,
    val centerResidualDx: Double = 0.0,
    val centerResidualDy: Double = 0.0,
    val meanSharpness: Double = 0.0,
    val horizonTiltDeg: Double? = null,
)

@Serializable
data class Confidence(
    val boundary: Float = 0f,
    val movement: Float = 0f,
    val framing: Float = 0f,
    val angle: Float = 0f,
    val transition: Float = 0f,
) {
    val overall: Float get() = (boundary + movement + framing + angle + transition) / 5f
}

data class DetectedShot(
    val id: Long,
    val videoId: Long,
    val index: Int,
    val startMs: Long,
    val endMs: Long,
    val thumbnailPath: String?,
    val framing: Framing,
    val angle: CameraAngle,
    val movement: CameraMovement,
    val movementAlternatives: List<CameraMovement>,
    val subjectMovement: SubjectMovement,
    val transitionIn: TransitionType,
    val confidence: Confidence,
    val motion: MotionStats?,
    val palette: List<Int>,
    val lightingNote: String?,
    val origin: DataOrigin,
    val notes: String,
) {
    val durationMs: Long get() = endMs - startMs
}

/** Lifecycle progress reported by the analysis pipeline. */
data class AnalysisProgress(val fraction: Float, val stage: String)
