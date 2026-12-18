package com.eyeshot.camera.action5pro

import com.eyeshot.domain.model.*

/**
 * DJI Osmo Action 5 Pro — 1/1.3-inch sensor, fixed f/2.8, fixed focus, ultra-wide FOV,
 * electronic stabilization (RockSteady / HorizonBalancing / HorizonSteady).
 */
object Action5Pro {
    const val ID = "dji_osmo_action_5_pro"

    private val R4K43 = Resolution("4K 4:3", 3840, 2880)
    private val R4K = Resolution("4K", 3840, 2160)
    private val R27K = Resolution("2.7K", 2688, 1512)
    private val R1080 = Resolution("1080p", 1920, 1080)

    val profile = CameraProfile(
        id = ID,
        name = "DJI Osmo Action 5 Pro",
        manufacturer = "DJI",
        sensor = "1/1.3-inch CMOS",
        fixedAperture = 2.8,
        equivalentFocalLengthMm = null,
        horizontalFovDegrees = 120.0,
        focusSystem = FocusSystem.FIXED_FOCUS,
        minimumFocusDistanceM = 0.35,
        stabilization = StabilizationType.ELECTRONIC,
        videoModes = listOf(
            VideoMode(R4K43, listOf(24, 25, 30, 48, 50, 60)),
            VideoMode(R4K, listOf(24, 25, 30, 48, 50, 60, 100, 120), slowMotionFrom = 100),
            VideoMode(R27K, listOf(24, 25, 30, 48, 50, 60, 100, 120, 240), slowMotionFrom = 100),
            VideoMode(R1080, listOf(24, 25, 30, 48, 50, 60, 100, 120, 240), slowMotionFrom = 100),
        ),
        isoMin = 100,
        isoMax = 12800,
        isoComfortMax = 1600,
        shutterSlowestDenominatorLimit = "1/frame rate",
        evMin = -3.0, evMax = 3.0, evStep = 0.3,
        whiteBalanceMinK = 2000, whiteBalanceMaxK = 10000,
        colorProfiles = listOf("Normal", "HLG", "D-Log M"),
        stabilizationModes = listOf(
            StabilizationMode("rocksteady", "RockSteady 3.0", "Standard EIS. Best default for walking, vlogging and B-roll."),
            StabilizationMode("rocksteady_plus", "RockSteady 3.0+", "Stronger stabilization with extra crop for intense action."),
            StabilizationMode("horizon_balancing", "HorizonBalancing", "Corrects horizon tilt within roughly ±45°."),
            StabilizationMode("horizon_steady", "HorizonSteady", "Keeps the horizon level through a full 360° rotation.", limitation = "1080p/2.7K 16:9 at up to 60 fps"),
            StabilizationMode("off", "Off", "No EIS. Use for tripod shots or when stabilizing later with gyro data."),
        ),
        fovOptions = listOf(
            FovOption("ultra_wide", "Ultra Wide", "Maximum field of view — immersive POV and action (4:3)."),
            FovOption("wide", "Wide", "Default action-cam look with some edge distortion."),
            FovOption("dewarp", "Dewarp", "Corrects barrel distortion — straighter lines for architecture and lifestyle."),
            FovOption("standard", "Standard", "Narrower, more natural perspective — closest to a 'normal' lens."),
        ),
        ndFilters = listOf(NdFilter("ND8", 3.0), NdFilter("ND16", 4.0), NdFilter("ND32", 5.0)),
        ndFilterProductName = "Osmo Action ND Filters Set (ND8/16/32)",
        highlights = listOf(
            "Fixed f/2.8 aperture — control exposure with shutter, ISO and ND",
            "Fixed focus: everything from ~0.35 m to infinity is sharp; no focus pulls",
            "Electronic stabilization: RockSteady, HorizonBalancing, HorizonSteady",
            "Ultra-wide field of view — get close to subjects for impact",
            "10-bit D-Log M and HLG",
        ),
        integration = IntegrationSupport(
            officialProtocolAvailable = true,
            summary = "DJI publishes the DJI R SDK Bluetooth LE protocol (Osmo-GPS-Controller-Demo) for Osmo Action 4/5 Pro/6 and Osmo 360. " +
                "It supports connection with on-camera approval, camera status push (mode, resolution, fps, stabilization, battery), " +
                "record start/stop and mode switching. It does not provide a live video feed or exposure-setting control.",
            sources = listOf("github.com/dji-sdk/Osmo-GPS-Controller-Demo — docs/protocol.md, docs/protocol_data_segment.md"),
            supportsStatus = true,
            supportsRecordControl = true,
            supportsLiveFeed = false,
        ),
        specNote = "Specifications from DJI's published Osmo Action 5 Pro specs. FOV options and stabilization availability vary by resolution, frame rate and firmware.",
    )

    val rules = object : CameraRules {
        override fun preferredResolution(intent: ShotIntent, fps: Int): Resolution = when {
            fps > 120 -> R27K
            intent == ShotIntent.ACTION && fps <= 60 -> R4K43 // 4:3 gives reframing room for action
            else -> R4K
        }

        override fun stabilization(conditions: ShootingConditions, fps: Int, resolution: Resolution): StabilizationAdvice {
            val notes = mutableListOf<String>()
            val warnings = mutableListOf<String>()
            val mode = when {
                conditions.movement == CameraMovement.ROLL -> {
                    if (fps <= 60 && resolution.width <= 2688 && resolution.aspect == "16:9") {
                        notes += "HorizonSteady keeps the horizon level through full rotations."
                        "HorizonSteady"
                    } else {
                        warnings += "HorizonSteady requires 1080p/2.7K 16:9 at ≤60 fps — switch resolution or use HorizonBalancing."
                        "HorizonBalancing"
                    }
                }
                conditions.intent == ShotIntent.ACTION -> {
                    notes += "RockSteady+ handles heavy vibration at the cost of extra crop."
                    "RockSteady 3.0+"
                }
                conditions.movement == CameraMovement.STATIC -> {
                    notes += "On a tripod, EIS can be turned Off for the widest, sharpest frame."
                    "Off (tripod) or RockSteady 3.0"
                }
                else -> "RockSteady 3.0"
            }
            if (conditions.lighting.ev100 <= 7.0) {
                warnings += "Electronic stabilization in low light can show motion-blur 'smear' when the shutter is slow. Move slowly and keep the camera steady."
            }
            return StabilizationAdvice(mode, notes, warnings)
        }

        override fun focus(conditions: ShootingConditions): String {
            val base = "Fixed focus — no adjustment. Keep the subject at least ~0.35 m from the lens."
            return if (conditions.framing in setOf(Framing.MACRO, Framing.EXTREME_CLOSE_UP))
                "$base A true macro/ECU is not possible with this lens; use Standard FOV and crop in post."
            else base
        }

        override fun fov(conditions: ShootingConditions): String = when {
            conditions.intent == ShotIntent.ACTION -> "Ultra Wide (4:3) or Wide"
            conditions.intent == ShotIntent.PRODUCT || conditions.framing in setOf(Framing.CLOSE_UP, Framing.MEDIUM_CLOSE_UP, Framing.EXTREME_CLOSE_UP) ->
                "Standard — less distortion on faces and products"
            conditions.intent == ShotIntent.CINEMATIC -> "Dewarp or Standard — straighter lines for a cinematic look"
            else -> "Wide"
        }

        override fun colorProfile(conditions: ShootingConditions): String = when {
            conditions.lighting in setOf(LightingCondition.NIGHT_STREET, LightingCondition.LOW_LIGHT) -> "Normal (cleaner in low light)"
            conditions.planToGrade -> "D-Log M (10-bit) — grade in post"
            else -> "Normal"
        }

        override fun manualSetupGuide(): List<GuideStep> = listOf(
            GuideStep("Switch to Video", "Swipe left/right on the front or rear screen to select Video (or Slow Motion for >60 fps)."),
            GuideStep("Set resolution, fps and FOV", "Tap the resolution/fps indicator on the rear screen and choose the values EyeShot recommends, then pick the FOV."),
            GuideStep("Enable manual exposure", "Open the Pro parameters (swipe up on the rear screen) and switch exposure to Manual (M). Menu names may differ by firmware."),
            GuideStep("Set shutter and ISO", "Set shutter speed first, then ISO. Keep ISO at or below 1600 when possible."),
            GuideStep("Lock white balance", "Set a fixed Kelvin value rather than Auto WB."),
            GuideStep("Choose stabilization", "Swipe down → select RockSteady / RockSteady+ / HorizonBalancing / HorizonSteady."),
            GuideStep("Fit ND filter", "Attach the ND filter EyeShot recommends to keep a cinematic shutter in bright light."),
        )

        override fun checklist(): List<ChecklistItem> = listOf(
            ChecklistItem("Lens cover clean (no fingerprints / water drops)", category = "Prep"),
            ChecklistItem("Battery charged; spare batteries packed", category = "Prep"),
            ChecklistItem("microSD card has space", category = "Prep"),
            ChecklistItem("Mount secured (quick-release clicked in)", category = "Stabilization"),
            ChecklistItem("Stabilization mode selected", category = "Stabilization"),
            ChecklistItem("Manual exposure set (shutter, ISO, EV)", category = "Exposure"),
            ChecklistItem("White balance locked (Kelvin)", category = "Exposure"),
            ChecklistItem("Subject further than ~0.35 m (fixed focus)", category = "Focus"),
            ChecklistItem("FOV set for the shot", category = "Framing"),
        )
    }

    val definition = CameraDefinition(profile, rules)
}
