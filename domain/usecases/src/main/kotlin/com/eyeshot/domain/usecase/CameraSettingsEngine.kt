package com.eyeshot.domain.usecase

import com.eyeshot.domain.model.*
import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.pow

/**
 * Produces camera settings that respect a camera's real hardware limits.
 * Aperture is fixed on supported cameras, so exposure is solved with shutter, ISO and ND only.
 */
class CameraSettingsEngine {

    fun recommend(definition: CameraDefinition, conditions: ShootingConditions): CameraSettings {
        val profile = definition.profile
        val rules = definition.rules
        val notes = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        // 1. Frame rate — clamp to what the camera actually offers.
        val desiredFps = desiredFps(conditions)
        val allRates = profile.videoModes.flatMap { it.frameRates }.distinct().sorted()
        val fps = allRates.lastOrNull { it <= desiredFps } ?: allRates.first()
        if (fps != desiredFps) warnings += "${profile.name} doesn't offer $desiredFps fps here; using $fps fps."

        // 2. Resolution compatible with that frame rate.
        var resolution = rules.preferredResolution(conditions.intent, fps)
        val mode = profile.videoModes.firstOrNull { it.resolution == resolution && fps in it.frameRates }
            ?: profile.videoModes.first { fps in it.frameRates }.also { resolution = it.resolution }
        val slowMo = mode.slowMotionFrom?.let { fps >= it } ?: false
        if (slowMo) notes += "$fps fps is recorded in Slow Motion mode on the ${profile.name}."

        // 3. Shutter from the shutter-angle rule (flicker-safe under artificial light).
        val flicker = if (conditions.artificialLight) conditions.mains else null
        var shutterDen = ShutterAngle.denominatorFor(fps, 180.0, flicker)
        if (flicker != null) notes += "Artificial light: shutter snapped to 1/$shutterDen to avoid ${conditions.mains.hz} Hz flicker."

        // 4. Solve ISO for the scene, then ND if we're below base ISO.
        val aperture = profile.fixedAperture
        val ev = conditions.lighting.ev100
        val requiredIso = ExposureMath.isoFor(aperture, 1.0 / shutterDen, ev)
        var nd: NdFilter? = null
        var ndReason: String
        var isoTarget = requiredIso

        if (requiredIso < profile.isoMin) {
            val stopsNeeded = log2(profile.isoMin / requiredIso)
            nd = chooseNd(profile.ndFilters, stopsNeeded)
            isoTarget = requiredIso * 2.0.pow(nd?.stops ?: 0.0)
            ndReason = if (nd != null) {
                "Scene is ~%.1f stops too bright at 1/%d and ISO %d. Fit %s (−%.0f stops) to keep a 180° shutter."
                    .format(stopsNeeded, shutterDen, profile.isoMin, nd.name, nd.stops)
            } else "No ND needed."
            // Remaining over-exposure after ND → speed up the shutter.
            if (isoTarget < profile.isoMin) {
                val over = log2(profile.isoMin / isoTarget)
                if (over > 0.4) {
                    val faster = ShutterAngle.nearestStandard(shutterDen * 2.0.pow(over))
                    notes += "Even with ${nd?.name ?: "ND"} the scene is bright — shutter raised to 1/$faster (crisper motion)."
                    isoTarget *= faster.toDouble() / shutterDen
                    shutterDen = faster
                }
            }
            val withoutNd = ShutterAngle.nearestStandard(shutterDen * 2.0.pow(nd?.stops ?: 0.0)
                .coerceAtMost(8000.0))
            notes += "No ND filter? Use ISO ${profile.isoMin} and about 1/$withoutNd — motion will look sharper and choppier."
        } else {
            ndReason = "No ND needed in this light."
        }

        if (isoTarget > profile.isoComfortMax) {
            // Try opening the shutter to 1/fps (360°) before pushing ISO further.
            val slowest = fps
            if (shutterDen > slowest && conditions.intent != ShotIntent.ACTION && conditions.intent != ShotIntent.SLOW_MOTION) {
                val gain = shutterDen.toDouble() / slowest
                val alt = isoTarget / gain
                if (alt < isoTarget) {
                    notes += "Low light: shutter opened to 1/$slowest (360°) to keep ISO lower; expect softer motion."
                    isoTarget = alt
                    shutterDen = slowest
                }
            }
            if (isoTarget > profile.isoComfortMax) {
                warnings += "Needs ISO ~%d which is above the clean limit (~%d) for this sensor. Add light, use a lower frame rate, or accept noise."
                    .format(isoTarget.toInt(), profile.isoComfortMax)
            }
        }

        val iso = ExposureMath.nearestIsoStop(isoTarget.coerceIn(profile.isoMin.toDouble(), profile.isoMax.toDouble()), profile.isoMin, profile.isoMax)
        val finalRequired = ExposureMath.isoFor(aperture, 1.0 / shutterDen, ev) * 2.0.pow(nd?.stops ?: 0.0)
        val error = ExposureMath.errorStops(finalRequired, iso.toDouble())
        if (error < -1.0) warnings += "Image will be about %.1f stops underexposed at the camera's limits.".format(-error)
        if (error > 1.0) warnings += "Image will be about %.1f stops overexposed — use a stronger ND filter.".format(error)

        // 5. White balance.
        val wb = when {
            conditions.artificialLight && conditions.lighting in setOf(LightingCondition.INDOOR, LightingCondition.LOW_LIGHT) -> 3200
            else -> conditions.lighting.defaultKelvin
        }.coerceIn(profile.whiteBalanceMinK, profile.whiteBalanceMaxK)
        if (conditions.lighting == LightingCondition.GOLDEN_HOUR) notes += "Keep WB at ~5600K to preserve the warm golden tones (Auto WB will neutralise them)."
        if (conditions.lighting == LightingCondition.BLUE_HOUR) notes += "5600K keeps blue hour blue; lower to ~4500K for an even cooler look."

        // 6. Exposure compensation (only applies when the camera is in Auto exposure).
        val evComp = when (conditions.lighting) {
            LightingCondition.BRIGHT_SUN, LightingCondition.GOLDEN_HOUR -> -0.3
            LightingCondition.NIGHT_STREET, LightingCondition.LOW_LIGHT, LightingCondition.BLUE_HOUR -> -0.7
            else -> 0.0
        }.coerceIn(profile.evMin, profile.evMax)
        notes += "Exposure compensation (${if (evComp >= 0) "+" else ""}$evComp EV) only applies if you shoot in Auto exposure; in Manual, use the shutter/ISO above."

        val stab = rules.stabilization(conditions, fps, resolution)
        notes += stab.notes
        warnings += stab.warnings

        val fit = (1.0 - (abs(error) / 3.0)).coerceIn(0.0, 1.0)

        return CameraSettings(
            cameraId = profile.id,
            resolution = resolution,
            frameRate = fps,
            shutterDenominator = shutterDen,
            iso = iso,
            whiteBalanceK = wb,
            exposureCompensation = evComp,
            nd = NdRecommendation(nd, ndReason),
            stabilization = stab.mode,
            fov = rules.fov(conditions),
            focus = rules.focus(conditions),
            colorProfile = rules.colorProfile(conditions),
            requiresSlowMotionMode = slowMo,
            notes = notes,
            warnings = warnings,
            exposureFit = fit,
        )
    }

    private fun desiredFps(c: ShootingConditions): Int {
        val pal = c.artificialLight && c.mains == MainsFrequency.HZ_50
        return when (c.intent) {
            ShotIntent.CINEMATIC, ShotIntent.PRODUCT -> if (pal) 25 else 24
            ShotIntent.STANDARD, ShotIntent.VLOG -> if (pal) 25 else 30
            ShotIntent.SMOOTH -> if (pal) 50 else 60
            ShotIntent.SLOW_MOTION -> if (c.lighting.ev100 >= 9) 120 else 60
            ShotIntent.ACTION -> if (c.lighting.ev100 >= 11) 120 else 60
        }
    }

    /** Pick the ND whose strength best matches the need, preferring slightly weaker over stronger. */
    internal fun chooseNd(filters: List<NdFilter>, stopsNeeded: Double): NdFilter? {
        if (stopsNeeded < 0.7 || filters.isEmpty()) return null
        val notStronger = filters.filter { it.stops <= stopsNeeded + 0.5 }
        return (notStronger.maxByOrNull { it.stops }) ?: filters.minBy { it.stops }
    }
}
