package com.eyeshot.domain.usecase

import com.eyeshot.domain.model.*
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.tan

data class DistanceEstimate(val meters: Double, val warning: String?)

data class ShotGuide(
    val headline: String,
    val steps: List<String>,
    val cameraPosition: String,
    val cameraHeight: String,
    val subjectPosition: String,
    val distance: DistanceEstimate?,
    val recordSeconds: Double,
    val movementSpeed: String,
)

/** Turns an analysed (or hand-entered) shot into step-by-step, camera-aware instructions. */
object ShotGuidance {
    /** Assumed horizontal FOV of the reference footage when converting image motion to degrees. */
    private const val REFERENCE_HFOV = 70.0

    fun verticalFov(horizontalFovDeg: Double, aspectW: Double = 16.0, aspectH: Double = 9.0): Double {
        val h = Math.toRadians(horizontalFovDeg)
        return Math.toDegrees(2 * atan(tan(h / 2) * aspectH / aspectW))
    }

    fun distanceFor(profile: CameraProfile, framing: Framing): DistanceEstimate? {
        val visible = framing.visibleHeightMeters ?: return null
        val vfov = Math.toRadians(verticalFov(profile.horizontalFovDegrees))
        val d = visible / (2 * tan(vfov / 2))
        val minFocus = profile.minimumFocusDistanceM
        val warning = if (minFocus != null && d < minFocus) {
            if (profile.focusSystem == FocusSystem.FIXED_FOCUS)
                "This framing needs ~%.2f m, closer than the fixed-focus limit (~%.2f m). Stay at %.2f m and crop, or use the Standard FOV.".format(d, minFocus, minFocus)
            else "This framing needs ~%.2f m — at the minimum focus distance. Use digital zoom or crop slightly.".format(d)
        } else null
        return DistanceEstimate(d.coerceAtLeast(0.05), warning)
    }

    fun cameraHeight(angle: CameraAngle): String = when (angle) {
        CameraAngle.EYE_LEVEL, CameraAngle.UNKNOWN -> "At the subject's eye line (~1.5 m for a standing adult)"
        CameraAngle.LOW_ANGLE -> "Waist height or lower, lens tilted up 15–30°"
        CameraAngle.HIGH_ANGLE -> "Above head height (arm raised), lens tilted down 15–30°"
        CameraAngle.DUTCH_ANGLE -> "Eye level, camera rolled 10–25° off horizontal"
        CameraAngle.BIRDS_EYE -> "Directly overhead, lens pointing straight down"
        CameraAngle.WORMS_EYE -> "On the ground, lens pointing up steeply"
        CameraAngle.OVER_THE_SHOULDER -> "Behind and slightly to the side of the foreground person's shoulder"
        CameraAngle.POV -> "At the character's eye position, seeing what they see"
    }

    fun subjectPosition(framing: Framing, movement: CameraMovement, subject: SubjectMovement): String {
        val thirds = when (movement) {
            CameraMovement.PAN_RIGHT, CameraMovement.TRACKING -> "Place the subject on the left third so they lead into the space on the right"
            CameraMovement.PAN_LEFT -> "Place the subject on the right third with space to the left"
            CameraMovement.ORBIT_LEFT, CameraMovement.ORBIT_RIGHT -> "Keep the subject dead centre — it's the pivot of the orbit"
            CameraMovement.PUSH_IN, CameraMovement.DOLLY_IN -> "Centre the subject; the push should land on their eyes"
            else -> "Eyes on the upper third line; respect lead room in the direction they face"
        }
        val subj = when (subject) {
            SubjectMovement.MOVING_LEFT, SubjectMovement.MOVING_RIGHT -> " Subject walks across frame — rehearse their start and end marks."
            SubjectMovement.TOWARD_CAMERA -> " Subject walks toward the lens — mark where they stop."
            SubjectMovement.AWAY_FROM_CAMERA -> " Subject walks away from the lens."
            else -> ""
        }
        val size = when (framing) {
            Framing.EXTREME_WIDE -> " Subject small in frame; environment dominates."
            Framing.WIDE -> " Full body visible with headroom."
            Framing.MEDIUM -> " Frame from the waist up."
            Framing.MEDIUM_CLOSE_UP -> " Frame from mid-chest up."
            Framing.CLOSE_UP -> " Face fills most of the frame."
            Framing.EXTREME_CLOSE_UP -> " Isolate a detail — eyes, hands, texture."
            else -> ""
        }
        return thirds + "." + size + subj
    }

    fun movementSpeed(shot: DetectedShot): String {
        val m = shot.motion ?: return "Unknown — match the reference by eye"
        val speed = maxOf(abs(m.dxPerSec), abs(m.dyPerSec), abs(m.scalePerSec) * 2)
        return when {
            speed < 0.02 -> "Very slow / locked off"
            speed < 0.08 -> "Slow and smooth"
            speed < 0.2 -> "Moderate"
            else -> "Fast"
        }
    }

    fun guide(shot: DetectedShot, definition: CameraDefinition): ShotGuide {
        val profile = definition.profile
        val seconds = shot.durationMs / 1000.0
        val steps = mutableListOf<String>()
        val m = shot.motion
        val distance = distanceFor(profile, shot.framing)

        steps += "Set up: ${cameraHeight(shot.angle).lowercase()}."
        distance?.let { steps += "Stand about %.1f m from the subject for a %s.".format(it.meters, shot.framing.label.lowercase()) }
        when (shot.movement) {
            CameraMovement.PAN_LEFT, CameraMovement.PAN_RIGHT -> {
                val dir = if (shot.movement == CameraMovement.PAN_LEFT) "left" else "right"
                val deg = m?.let { abs(it.dxPerSec) * seconds * REFERENCE_HFOV }
                steps += "Rotate the camera $dir${deg?.let { " roughly %.0f°".format(it.coerceAtMost(180.0)) } ?: ""} over %.1f s, turning from your hips, not your wrist.".format(seconds)
            }
            CameraMovement.TILT_UP, CameraMovement.TILT_DOWN -> {
                val dir = if (shot.movement == CameraMovement.TILT_UP) "up" else "down"
                steps += "Tilt $dir smoothly over %.1f s. Start and end on a clean composition.".format(seconds)
            }
            CameraMovement.DOLLY_IN, CameraMovement.PUSH_IN -> steps += "Walk slowly toward the subject (heel-to-toe) over %.1f s, keeping the lens height constant.".format(seconds)
            CameraMovement.DOLLY_OUT, CameraMovement.PULL_OUT -> steps += "Walk backwards away from the subject over %.1f s. Have someone spot you.".format(seconds)
            CameraMovement.ORBIT_LEFT, CameraMovement.ORBIT_RIGHT -> {
                val dir = if (shot.movement == CameraMovement.ORBIT_LEFT) "clockwise (moving left)" else "counter-clockwise (moving right)"
                steps += "Circle the subject $dir at a constant distance, keeping them centred, for %.1f s.".format(seconds)
            }
            CameraMovement.TRACKING -> steps += "Move alongside the subject at their pace, keeping the distance constant for %.1f s.".format(seconds)
            CameraMovement.CRANE_UP, CameraMovement.CRANE_DOWN -> steps += "Raise/lower the camera vertically (squat to stand or reverse) over %.1f s while keeping the subject framed.".format(seconds)
            CameraMovement.HANDHELD -> steps += "Hold the camera loosely with natural motion; breathe and follow the action for %.1f s.".format(seconds)
            CameraMovement.PARALLAX -> steps += "Slide sideways past a foreground object while keeping the background subject framed for %.1f s.".format(seconds)
            CameraMovement.ROLL -> steps += "Rotate the camera around the lens axis smoothly over %.1f s.".format(seconds)
            CameraMovement.ZOOM_IN, CameraMovement.ZOOM_OUT -> steps += if (profile.focusSystem == FocusSystem.FIXED_FOCUS)
                "This camera has no optical zoom — recreate by walking in/out, or digitally zoom in post."
            else "Use digital zoom slowly (or walk in/out for a more natural feel) over %.1f s.".format(seconds)
            CameraMovement.STATIC, CameraMovement.UNKNOWN -> steps += "Keep the camera still (tripod or braced) for %.1f s.".format(seconds)
        }
        if (shot.subjectMovement != SubjectMovement.NONE && shot.subjectMovement != SubjectMovement.UNKNOWN) {
            steps += "Cue the subject: ${shot.subjectMovement.label.lowercase()}."
        }
        if (shot.transitionIn == TransitionType.WHIP_PAN) steps += "This shot starts from a whip pan — begin with a fast pan and settle into the composition."
        steps += "Roll 2 s before the action and hold 2 s after — record about %.0f s.".format(seconds + 4)

        return ShotGuide(
            headline = "${shot.framing.label} · ${shot.angle.label} · ${shot.movement.label}",
            steps = steps,
            cameraPosition = when (shot.movement) {
                CameraMovement.ORBIT_LEFT, CameraMovement.ORBIT_RIGHT -> "Start at a 45° angle to the subject's face"
                CameraMovement.TRACKING -> "Beside or in front of the subject, matching their direction"
                else -> "Facing the subject"
            },
            cameraHeight = cameraHeight(shot.angle),
            subjectPosition = subjectPosition(shot.framing, shot.movement, shot.subjectMovement),
            distance = distance,
            recordSeconds = seconds + 4,
            movementSpeed = movementSpeed(shot),
        )
    }

    fun conditionsFor(shot: DetectedShot, lighting: LightingCondition, mains: MainsFrequency): ShootingConditions {
        val intent = when {
            shot.motion?.let { abs(it.dxPerSec) > 0.3 } == true -> ShotIntent.ACTION
            shot.framing == Framing.MACRO || shot.framing == Framing.EXTREME_CLOSE_UP -> ShotIntent.PRODUCT
            else -> ShotIntent.CINEMATIC
        }
        return ShootingConditions(lighting = lighting, intent = intent, movement = shot.movement, framing = shot.framing, mains = mains)
    }

    fun checklistFor(definition: CameraDefinition, shot: DetectedShot?): List<ChecklistItem> {
        val items = definition.rules.checklist().toMutableList()
        if (shot != null) {
            items += ChecklistItem("Framing matches reference (${shot.framing.label})", category = "Framing")
            items += ChecklistItem("Horizon level${if (shot.angle == CameraAngle.DUTCH_ANGLE) " — or tilted to match the Dutch angle" else ""}", category = "Framing")
            if (shot.movement != CameraMovement.STATIC) items += ChecklistItem("Rehearsed the ${shot.movement.label.lowercase()} twice before recording", category = "Movement")
            items += ChecklistItem("Recorded at least 2 takes", category = "Takes")
        }
        return items
    }
}
