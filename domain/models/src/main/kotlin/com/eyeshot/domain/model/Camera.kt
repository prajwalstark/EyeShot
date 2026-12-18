package com.eyeshot.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class FocusSystem(val label: String) { AUTOFOCUS("Autofocus (PDAF + CDAF)"), FIXED_FOCUS("Fixed focus") }

@Serializable
enum class StabilizationType(val label: String) { MECHANICAL_3_AXIS("Mechanical 3-axis gimbal"), ELECTRONIC("Electronic image stabilization") }

@Serializable
data class Resolution(val label: String, val width: Int, val height: Int) {
    val aspect: String get() = when {
        width * 9 == height * 16 -> "16:9"
        width * 3 == height * 4 -> "4:3"
        height * 9 == width * 16 -> "9:16"
        width == height -> "1:1"
        else -> "%.2f:1".format(width.toDouble() / height)
    }
}

/** A supported resolution with the frame rates the hardware offers in that resolution. */
@Serializable
data class VideoMode(
    val resolution: Resolution,
    val frameRates: List<Int>,
    /** Frame rates above this require the camera's Slow Motion mode. */
    val slowMotionFrom: Int? = null,
)

@Serializable
data class NdFilter(val name: String, val stops: Double)

@Serializable
data class StabilizationMode(
    val id: String,
    val name: String,
    val description: String,
    /** Optional limitations, e.g. "1080p/2.7K 16:9 up to 60fps". */
    val limitation: String? = null,
)

@Serializable
data class FovOption(val id: String, val name: String, val description: String)

@Serializable
data class IntegrationSupport(
    /** Whether an official, publicly documented third-party interface exists. */
    val officialProtocolAvailable: Boolean,
    val summary: String,
    val sources: List<String>,
    val supportsStatus: Boolean = false,
    val supportsRecordControl: Boolean = false,
    val supportsLiveFeed: Boolean = false,
)

/**
 * Hardware capabilities. Aperture is fixed on all supported cameras and is
 * intentionally modelled as a read-only spec ([fixedAperture]), never as a setting.
 */
@Serializable
data class CameraProfile(
    val id: String,
    val name: String,
    val manufacturer: String,
    val sensor: String,
    val fixedAperture: Double,
    val equivalentFocalLengthMm: Double?,
    /** Horizontal field of view in degrees for the default 16:9 mode. */
    val horizontalFovDegrees: Double,
    val focusSystem: FocusSystem,
    val minimumFocusDistanceM: Double?,
    val stabilization: StabilizationType,
    val videoModes: List<VideoMode>,
    val isoMin: Int,
    val isoMax: Int,
    /** Highest ISO EyeShot will recommend before suggesting alternatives (noise). */
    val isoComfortMax: Int,
    val shutterSlowestDenominatorLimit: String,
    val evMin: Double,
    val evMax: Double,
    val evStep: Double,
    val whiteBalanceMinK: Int,
    val whiteBalanceMaxK: Int,
    val colorProfiles: List<String>,
    val stabilizationModes: List<StabilizationMode>,
    val fovOptions: List<FovOption>,
    val ndFilters: List<NdFilter>,
    val ndFilterProductName: String,
    val highlights: List<String>,
    val integration: IntegrationSupport,
    val specNote: String,
) {
    val supportsAutofocus: Boolean get() = focusSystem == FocusSystem.AUTOFOCUS
    val maxFrameRate: Int get() = videoModes.maxOf { it.frameRates.max() }
    fun modeFor(fps: Int): VideoMode? = videoModes.firstOrNull { fps in it.frameRates }
}
