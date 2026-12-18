package com.eyeshot.camera.pocket3

import com.eyeshot.domain.model.*

/**
 * DJI Osmo Pocket 3 — 1-inch sensor, fixed f/2.0, 20 mm equivalent, PDAF/CDAF autofocus,
 * mechanical 3-axis gimbal. Values follow DJI's published specifications; menu names can
 * change between firmware versions.
 */
object Pocket3 {
    const val ID = "dji_osmo_pocket_3"

    private val R4K = Resolution("4K", 3840, 2160)
    private val R27K = Resolution("2.7K", 2688, 1512)
    private val R1080 = Resolution("1080p", 1920, 1080)

    val profile = CameraProfile(
        id = ID,
        name = "DJI Osmo Pocket 3",
        manufacturer = "DJI",
        sensor = "1-inch CMOS",
        fixedAperture = 2.0,
        equivalentFocalLengthMm = 20.0,
        horizontalFovDegrees = 82.0,
        focusSystem = FocusSystem.AUTOFOCUS,
        minimumFocusDistanceM = 0.2,
        stabilization = StabilizationType.MECHANICAL_3_AXIS,
        videoModes = listOf(
            VideoMode(R4K, listOf(24, 25, 30, 48, 50, 60, 100, 120), slowMotionFrom = 100),
            VideoMode(R27K, listOf(24, 25, 30, 48, 50, 60, 100, 120), slowMotionFrom = 100),
            VideoMode(R1080, listOf(24, 25, 30, 48, 50, 60, 100, 120, 240), slowMotionFrom = 100),
        ),
        isoMin = 50,
        isoMax = 16000,
        isoComfortMax = 3200,
        shutterSlowestDenominatorLimit = "1/frame rate",
        evMin = -3.0, evMax = 3.0, evStep = 0.3,
        whiteBalanceMinK = 2000, whiteBalanceMaxK = 10000,
        colorProfiles = listOf("Normal", "HLG", "D-Log M"),
        stabilizationModes = listOf(
            StabilizationMode("follow", "Follow", "Pan and tilt follow your hand smoothly. Best default for walking and tracking."),
            StabilizationMode("tilt_locked", "Tilt Locked", "Tilt axis holds level; only pan follows. Ideal for clean pans, dolly and orbit moves."),
            StabilizationMode("fpv", "FPV", "All three axes follow, including roll. Use for dynamic, Dutch or barrel-roll style motion."),
        ),
        fovOptions = emptyList(),
        ndFilters = listOf(NdFilter("ND16", 4.0), NdFilter("ND64", 6.0), NdFilter("ND256", 8.0)),
        ndFilterProductName = "Osmo Pocket 3 Magnetic ND Filters Set (ND16/64/256)",
        highlights = listOf(
            "Fixed f/2.0 aperture — control exposure with shutter, ISO and ND filters",
            "1-inch sensor: strong low-light performance up to ~ISO 3200",
            "Mechanical 3-axis gimbal with Follow / Tilt Locked / FPV",
            "Hybrid autofocus with ActiveTrack subject tracking",
            "10-bit D-Log M and HLG for grading",
        ),
        integration = IntegrationSupport(
            officialProtocolAvailable = false,
            summary = "No official third-party SDK or remote-control protocol has been published for Osmo Pocket 3. " +
                "DJI Mobile SDK v5 targets aircraft only, and the DJI R SDK Bluetooth protocol currently lists Osmo Action 4/5 Pro/6 and Osmo 360. " +
                "EyeShot therefore uses guided manual configuration for Pocket 3.",
            sources = listOf(
                "github.com/dji-sdk/Mobile-SDK-Android-V5 (supported products: aircraft)",
                "github.com/dji-sdk/Osmo-GPS-Controller-Demo (supported: Osmo 360, Osmo Action 6/5 Pro/4)",
            ),
        ),
        specNote = "Specifications from DJI's published Osmo Pocket 3 specs. Available frame rates depend on mode and firmware; frame rates of 100 fps and above are recorded in Slow Motion mode.",
    )

    val rules = object : CameraRules {
        override fun preferredResolution(intent: ShotIntent, fps: Int): Resolution =
            if (fps > 120) R1080 else R4K

        override fun stabilization(conditions: ShootingConditions, fps: Int, resolution: Resolution): StabilizationAdvice {
            val notes = mutableListOf<String>()
            val mode = when (conditions.movement) {
                CameraMovement.PAN_LEFT, CameraMovement.PAN_RIGHT, CameraMovement.DOLLY_IN, CameraMovement.DOLLY_OUT,
                CameraMovement.PUSH_IN, CameraMovement.PULL_OUT, CameraMovement.ORBIT_LEFT, CameraMovement.ORBIT_RIGHT,
                CameraMovement.PARALLAX, CameraMovement.STATIC -> {
                    notes += "Tilt Locked keeps the horizon steady while you move the body of the camera."
                    "Gimbal: Tilt Locked"
                }
                CameraMovement.TILT_UP, CameraMovement.TILT_DOWN, CameraMovement.CRANE_UP, CameraMovement.CRANE_DOWN -> {
                    notes += "Follow mode lets the tilt axis follow your wrist; set gimbal speed to Slow for gentle tilts."
                    "Gimbal: Follow (slow speed)"
                }
                CameraMovement.ROLL -> {
                    notes += "FPV mode allows the roll axis to follow your hand for barrel/Dutch moves."
                    "Gimbal: FPV"
                }
                CameraMovement.HANDHELD -> {
                    notes += "To mimic handheld energy, use FPV mode and keep some natural wrist motion."
                    "Gimbal: FPV"
                }
                else -> "Gimbal: Follow"
            }
            notes += "Recenter the gimbal (double-press the joystick button) before each take."
            return StabilizationAdvice(mode, notes)
        }

        override fun focus(conditions: ShootingConditions): String = when {
            conditions.intent == ShotIntent.PRODUCT || conditions.framing in setOf(Framing.MACRO, Framing.EXTREME_CLOSE_UP) ->
                "Manual focus (MF) on the product edge, or tap-to-focus and lock"
            conditions.movement == CameraMovement.TRACKING || conditions.intent == ShotIntent.VLOG ->
                "Continuous AF + ActiveTrack on your subject"
            else -> "Continuous AF (AF-C); tap the subject to set the focus point"
        }

        override fun fov(conditions: ShootingConditions): String? = null

        override fun colorProfile(conditions: ShootingConditions): String = when {
            conditions.lighting in setOf(LightingCondition.NIGHT_STREET, LightingCondition.LOW_LIGHT) ->
                "Normal (D-Log M needs a higher base ISO and adds noise in the dark)"
            conditions.planToGrade -> "D-Log M (10-bit) — grade in post"
            else -> "Normal"
        }

        override fun manualSetupGuide(): List<GuideStep> = listOf(
            GuideStep("Switch to Video", "Swipe left/right on the screen until Video mode is selected."),
            GuideStep("Open Pro settings", "Tap the settings/Pro icon and switch exposure from Auto to Manual (M). Menu names may differ by firmware."),
            GuideStep("Set resolution and frame rate", "Pick the resolution and fps shown in EyeShot. 100/120 fps and above may require Slow Motion mode."),
            GuideStep("Set shutter and ISO", "Enter the shutter speed first (shutter-angle rule), then adjust ISO to expose."),
            GuideStep("Lock white balance", "Set a fixed Kelvin value instead of Auto WB so colour doesn't drift between shots."),
            GuideStep("Attach ND if needed", "If the image is still too bright at minimum ISO, attach the recommended magnetic ND filter."),
            GuideStep("Choose gimbal mode", "Swipe down/up on the screen to open gimbal modes and select the mode EyeShot recommends."),
            GuideStep("Check focus", "Tap the subject; enable ActiveTrack for moving subjects."),
        )

        override fun checklist(): List<ChecklistItem> = listOf(
            ChecklistItem("Lens and screen cleaned", category = "Prep"),
            ChecklistItem("Battery charged / power bank ready", category = "Prep"),
            ChecklistItem("microSD card has space (check remaining time)", category = "Prep"),
            ChecklistItem("Gimbal recentered and calibrated", category = "Stabilization"),
            ChecklistItem("Manual exposure set (shutter, ISO, EV)", category = "Exposure"),
            ChecklistItem("White balance locked (Kelvin)", category = "Exposure"),
            ChecklistItem("Histogram/zebras checked for clipped highlights", category = "Exposure"),
            ChecklistItem("Focus mode set (AF-C / ActiveTrack / MF)", category = "Focus"),
            ChecklistItem("Audio: mic connected and levels checked", category = "Audio"),
        )
    }

    val definition = CameraDefinition(profile, rules)
}
