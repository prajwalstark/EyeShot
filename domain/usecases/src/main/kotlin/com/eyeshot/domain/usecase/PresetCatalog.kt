package com.eyeshot.domain.usecase

import com.eyeshot.domain.model.LightingCondition
import com.eyeshot.domain.model.ShootingConditions
import com.eyeshot.domain.model.ShootingPreset
import com.eyeshot.domain.model.ShotIntent

object PresetCatalog {
    val builtIn: List<ShootingPreset> = listOf(
        ShootingPreset("daylight", "Daylight", "Midday sun. Expect to need ND for a 180° shutter.", LightingCondition.BRIGHT_SUN, ShotIntent.CINEMATIC, "sun"),
        ShootingPreset("golden_hour", "Golden Hour", "Warm, low sun. Protect highlights and lock WB to keep the warmth.", LightingCondition.GOLDEN_HOUR, ShotIntent.CINEMATIC, "golden"),
        ShootingPreset("blue_hour", "Blue Hour", "Cool twilight just after sunset. Moderate ISO, slow deliberate moves.", LightingCondition.BLUE_HOUR, ShotIntent.CINEMATIC, "twilight"),
        ShootingPreset("night", "Night", "Lit streets and city lights. Prioritise clean ISO and steady motion.", LightingCondition.NIGHT_STREET, ShotIntent.CINEMATIC, "night"),
        ShootingPreset("indoor", "Indoor", "Home/practical lighting with flicker-safe shutter.", LightingCondition.INDOOR, ShotIntent.STANDARD, "indoor"),
        ShootingPreset("low_light", "Low Light", "Very dark scenes. Trade motion blur for cleaner images.", LightingCondition.LOW_LIGHT, ShotIntent.STANDARD, "lowlight"),
        ShootingPreset("cinematic_broll", "Cinematic B-Roll", "24 fps, 180° shutter, log profile for grading.", LightingCondition.OVERCAST, ShotIntent.CINEMATIC, "film"),
        ShootingPreset("slow_motion", "Slow Motion", "High frame rate for 4–5× slow motion on a 24/25 fps timeline.", LightingCondition.BRIGHT_SUN, ShotIntent.SLOW_MOTION, "slowmo"),
        ShootingPreset("action", "Action", "Fast subjects, maximum stabilization, high frame rate.", LightingCondition.BRIGHT_SUN, ShotIntent.ACTION, "action"),
        ShootingPreset("travel", "Travel", "All-round 30 fps settings for walking and vlogging.", LightingCondition.OVERCAST, ShotIntent.VLOG, "travel"),
        ShootingPreset("product", "Product Shots", "Controlled light, close framing, precise focus.", LightingCondition.INDOOR_BRIGHT, ShotIntent.PRODUCT, "product"),
    )

    fun conditionsFor(preset: ShootingPreset, base: ShootingConditions? = null): ShootingConditions =
        ShootingConditions(
            lighting = preset.lighting,
            intent = preset.intent,
            movement = base?.movement,
            framing = base?.framing,
            artificialLight = preset.id in setOf("indoor", "product", "low_light") || (base?.artificialLight ?: false),
            mains = base?.mains ?: com.eyeshot.domain.model.MainsFrequency.HZ_50,
            planToGrade = preset.id == "cinematic_broll" || (base?.planToGrade ?: false),
        )
}
