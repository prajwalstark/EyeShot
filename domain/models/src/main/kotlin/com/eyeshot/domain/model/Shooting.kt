package com.eyeshot.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class LightingCondition(val label: String, val ev100: Double, val defaultKelvin: Int) {
    BRIGHT_SUN("Bright sun", 15.0, 5600),
    OVERCAST("Overcast / open shade", 12.0, 6500),
    GOLDEN_HOUR("Golden hour", 11.0, 5600),
    BLUE_HOUR("Blue hour", 7.0, 5600),
    INDOOR_BRIGHT("Bright interior / window light", 9.0, 5000),
    INDOOR("Indoor (home lighting)", 7.0, 3200),
    NIGHT_STREET("Night street (lit)", 5.0, 4000),
    LOW_LIGHT("Very low light", 3.0, 3800);
}

@Serializable
enum class ShotIntent(val label: String) {
    CINEMATIC("Cinematic (24 fps)"),
    STANDARD("Standard (30 fps)"),
    SMOOTH("Smooth motion (60 fps)"),
    SLOW_MOTION("Slow motion"),
    ACTION("Action / sports"),
    PRODUCT("Product / detail"),
    VLOG("Vlog / travel"),
}

@Serializable
enum class MainsFrequency(val hz: Int) { HZ_50(50), HZ_60(60) }

@Serializable
data class ShootingConditions(
    val lighting: LightingCondition,
    val intent: ShotIntent,
    val movement: CameraMovement? = null,
    val framing: Framing? = null,
    val artificialLight: Boolean = false,
    val mains: MainsFrequency = MainsFrequency.HZ_50,
    val planToGrade: Boolean = false,
)

@Serializable
data class NdRecommendation(val filter: NdFilter?, val reason: String)

/** A recommended configuration. There is deliberately no aperture field. */
@Serializable
data class CameraSettings(
    val cameraId: String,
    val resolution: Resolution,
    val frameRate: Int,
    val shutterDenominator: Int,
    val iso: Int,
    val whiteBalanceK: Int,
    val exposureCompensation: Double,
    val nd: NdRecommendation,
    val stabilization: String,
    val fov: String?,
    val focus: String,
    val colorProfile: String,
    val requiresSlowMotionMode: Boolean = false,
    val notes: List<String> = emptyList(),
    val warnings: List<String> = emptyList(),
    /** 0..1 — how closely the exposure target is met with these values. */
    val exposureFit: Double = 1.0,
) {
    val shutterLabel: String get() = "1/$shutterDenominator"
    val shutterAngle: Double get() = 360.0 * frameRate / shutterDenominator
}

@Serializable
data class ShootingPreset(
    val id: String,
    val name: String,
    val description: String,
    val lighting: LightingCondition,
    val intent: ShotIntent,
    val iconKey: String,
    val isBuiltIn: Boolean = true,
)

@Serializable
data class ChecklistItem(val text: String, val checked: Boolean = false, val category: String = "General")

@Serializable
data class ShootingChecklist(
    val id: Long = 0,
    val title: String,
    val items: List<ChecklistItem>,
) {
    val progress: Float get() = if (items.isEmpty()) 0f else items.count { it.checked }.toFloat() / items.size
}
