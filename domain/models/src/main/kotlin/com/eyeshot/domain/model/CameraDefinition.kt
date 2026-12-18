package com.eyeshot.domain.model

/** A step in a manual on-camera configuration guide. */
data class GuideStep(val title: String, val detail: String)

data class StabilizationAdvice(val mode: String, val notes: List<String> = emptyList(), val warnings: List<String> = emptyList())

/**
 * Device-specific knowledge used by the settings engine. Implement this (plus a [CameraProfile])
 * in a new `camera:<device>` module to add another camera.
 */
interface CameraRules {
    fun preferredResolution(intent: ShotIntent, fps: Int): Resolution
    fun stabilization(conditions: ShootingConditions, fps: Int, resolution: Resolution): StabilizationAdvice
    fun focus(conditions: ShootingConditions): String
    fun fov(conditions: ShootingConditions): String?
    fun colorProfile(conditions: ShootingConditions): String
    fun manualSetupGuide(): List<GuideStep>
    fun checklist(): List<ChecklistItem>
}

data class CameraDefinition(val profile: CameraProfile, val rules: CameraRules)
