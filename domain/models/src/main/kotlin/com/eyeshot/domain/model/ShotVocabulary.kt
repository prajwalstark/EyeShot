package com.eyeshot.domain.model

import kotlinx.serialization.Serializable

/** Camera movements EyeShot can teach and (approximately) detect. */
@Serializable
enum class CameraMovement(val label: String) {
    STATIC("Static / Locked-off"),
    PAN_LEFT("Pan Left"),
    PAN_RIGHT("Pan Right"),
    TILT_UP("Tilt Up"),
    TILT_DOWN("Tilt Down"),
    DOLLY_IN("Dolly In"),
    DOLLY_OUT("Dolly Out"),
    PUSH_IN("Push In"),
    PULL_OUT("Pull Out"),
    ORBIT_LEFT("Orbit Left"),
    ORBIT_RIGHT("Orbit Right"),
    TRACKING("Tracking"),
    CRANE_UP("Crane Up"),
    CRANE_DOWN("Crane Down"),
    HANDHELD("Handheld"),
    PARALLAX("Parallax Slide"),
    ROLL("Roll / Barrel"),
    ZOOM_IN("Zoom In"),
    ZOOM_OUT("Zoom Out"),
    UNKNOWN("Unknown");
}

@Serializable
enum class CameraAngle(val label: String) {
    EYE_LEVEL("Eye Level"),
    LOW_ANGLE("Low Angle"),
    HIGH_ANGLE("High Angle"),
    DUTCH_ANGLE("Dutch Angle"),
    BIRDS_EYE("Bird's Eye"),
    WORMS_EYE("Worm's Eye"),
    OVER_THE_SHOULDER("Over-the-Shoulder"),
    POV("POV"),
    UNKNOWN("Unknown");
}

/** Shot size / framing. */
@Serializable
enum class Framing(val label: String, val short: String) {
    EXTREME_WIDE("Extreme Wide", "EWS"),
    WIDE("Wide", "WS"),
    MEDIUM("Medium", "MS"),
    MEDIUM_CLOSE_UP("Medium Close-Up", "MCU"),
    CLOSE_UP("Close-Up", "CU"),
    EXTREME_CLOSE_UP("Extreme Close-Up", "ECU"),
    MACRO("Macro", "MAC"),
    TOP_DOWN("Top Down", "TOP"),
    UNKNOWN("Unknown", "?");

    /**
     * Approximate vertical extent of the scene visible in frame (metres) when framing an
     * adult (~1.7 m). Used to estimate camera-to-subject distance.
     */
    val visibleHeightMeters: Double?
        get() = when (this) {
            EXTREME_WIDE -> 8.0
            WIDE -> 2.2
            MEDIUM -> 1.0
            MEDIUM_CLOSE_UP -> 0.6
            CLOSE_UP -> 0.35
            EXTREME_CLOSE_UP -> 0.15
            MACRO -> 0.06
            TOP_DOWN -> 0.6
            UNKNOWN -> null
        }
}

@Serializable
enum class TransitionType(val label: String) {
    NONE("Start of video"),
    CUT("Hard Cut"),
    FADE("Fade / Dip to Black"),
    DISSOLVE("Dissolve"),
    WHIP_PAN("Whip Pan"),
    MATCH_CUT("Match Cut"),
    MOVEMENT_CUT("Movement Cut"),
    SPEED_RAMP("Speed Ramp"),
    MASKING("Masking Transition"),
    OBJECT_WIPE("Object Wipe"),
    ZOOM_TRANSITION("Zoom Transition"),
    UNKNOWN("Unknown");
}

@Serializable
enum class SubjectMovement(val label: String) {
    NONE("No subject motion"),
    MOVING_LEFT("Subject moves left"),
    MOVING_RIGHT("Subject moves right"),
    MOVING_UP("Subject moves up"),
    MOVING_DOWN("Subject moves down"),
    TOWARD_CAMERA("Subject approaches camera"),
    AWAY_FROM_CAMERA("Subject moves away"),
    UNKNOWN("Unknown");
}

@Serializable
enum class Difficulty(val label: String) { BEGINNER("Beginner"), INTERMEDIATE("Intermediate"), ADVANCED("Advanced") }

@Serializable
enum class TechniqueCategory(val label: String) {
    CAMERA_MOVEMENT("Camera Movements"),
    CAMERA_ANGLE("Camera Angles"),
    FRAMING("Framing"),
    TRANSITION("Transitions"),
    SHOOTING_STYLE("Shooting Styles");
}

/** Where a piece of analysis came from. Never present demo data as detected data. */
@Serializable
enum class DataOrigin(val label: String) {
    DETECTED("Detected"),
    USER_EDITED("Edited by you"),
    MANUAL("Added manually"),
    DEMO("Sample data");
}

/** Key used by the UI to choose the procedural animation for a technique. */
@Serializable
enum class AnimationKey {
    DOLLY_IN, DOLLY_OUT, PAN, TILT, ORBIT, TRACKING, PUSH_IN, PULL_OUT, CRANE, HANDHELD, PARALLAX,
    ANGLE_EYE, ANGLE_LOW, ANGLE_HIGH, ANGLE_DUTCH, ANGLE_BIRDS, ANGLE_WORMS, ANGLE_OTS, ANGLE_POV,
    FRAME_EWS, FRAME_WS, FRAME_MS, FRAME_MCU, FRAME_CU, FRAME_ECU, FRAME_MACRO, FRAME_TOP,
    TR_WHIP, TR_MATCH, TR_MOVEMENT, TR_SPEED_RAMP, TR_MASK, TR_WIPE, TR_ZOOM,
    STYLE_BROLL, STYLE_TRAVEL, STYLE_LIFESTYLE, STYLE_STREET, STYLE_PRODUCT, STYLE_ACTION, STYLE_SLOWMO, STYLE_NIGHT,
}
