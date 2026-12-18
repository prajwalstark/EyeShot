package com.eyeshot.domain.model

enum class AnalysisQuality(val label: String, val samplesPerSecond: Double, val description: String) {
    FAST("Fast", 2.0, "2 frames/s — quickest, may miss very short shots"),
    BALANCED("Balanced", 4.0, "4 frames/s — good for most edits"),
    PRECISE("Precise", 8.0, "8 frames/s — catches rapid cuts, slower"),
}

enum class DistanceUnit { METERS, FEET }

data class UserPreferences(
    val defaultCameraId: String = "dji_osmo_pocket_3",
    val analysisQuality: AnalysisQuality = AnalysisQuality.BALANCED,
    /** 0 (fewer cuts) .. 1 (more cuts). */
    val cutSensitivity: Float = 0.5f,
    val distanceUnit: DistanceUnit = DistanceUnit.METERS,
    val voiceGuidance: Boolean = true,
    val keepScreenOn: Boolean = true,
    val haptics: Boolean = true,
    val mains: MainsFrequency = MainsFrequency.HZ_50,
    val showSampleProject: Boolean = true,
    val allowNetworkDownloads: Boolean = false,
)
