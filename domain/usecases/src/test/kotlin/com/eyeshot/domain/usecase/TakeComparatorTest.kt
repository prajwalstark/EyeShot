package com.eyeshot.domain.usecase

import com.eyeshot.camera.action5pro.Action5Pro
import com.eyeshot.camera.pocket3.Pocket3
import com.eyeshot.domain.model.*
import org.junit.Assert.*
import org.junit.Test

class TakeComparatorTest {
    private val grey = 0xFF808080.toInt()
    private val warm = 0xFFC08050.toInt()

    private fun profile(
        movement: CameraMovement = CameraMovement.PAN_RIGHT,
        dx: Double = -0.2,
        jitter: Double = 0.003,
        tilt: Double? = 0.5,
        framing: Framing = Framing.MEDIUM,
        angle: CameraAngle = CameraAngle.EYE_LEVEL,
        durationMs: Long = 4000,
        palette: List<Int> = listOf(grey),
        confidence: Float = 0.8f,
    ) = ShotProfile(
        durationMs = durationMs, movement = movement, movementConfidence = confidence,
        motion = MotionStats(dxPerSec = dx, jitter = jitter, horizonTiltDeg = tilt),
        framing = framing, framingConfidence = 0.7f, angle = angle, angleConfidence = 0.7f, palette = palette,
    )

    private fun technique(id: String, movement: CameraMovement? = null) = ShotTechnique(
        id, id, TechniqueCategory.CAMERA_MOVEMENT, "", "", "", "", emptyList(), emptyList(), emptyList(),
        Difficulty.BEGINNER, AnimationKey.entries.first(), relatedMovement = movement,
    )

    @Test fun `an identical take matches everything and needs no changes`() {
        val r = TakeComparator.compare(profile(), profile(), Pocket3.profile)
        assertEquals(ComparisonBasis.REFERENCE_SHOT, r.basis)
        assertEquals(100, r.score)
        assertTrue(r.suggestions.isEmpty())
        assertTrue(r.metrics.all { it.verdict == MatchVerdict.MATCH })
    }

    @Test fun `opposite pan direction is missed and comes first`() {
        val r = TakeComparator.compare(profile(movement = CameraMovement.PAN_LEFT, dx = 0.2), profile(), Pocket3.profile)
        assertEquals(MatchVerdict.OFF, r.metrics.first { it.aspect == "Camera movement" }.verdict)
        assertTrue(r.suggestions.first().title.contains("other way"))
        assertTrue(r.score!! < 80)
    }

    @Test fun `a much faster move asks to slow down`() {
        val r = TakeComparator.compare(profile(dx = -0.6), profile(dx = -0.2), Pocket3.profile)
        assertEquals(MatchVerdict.OFF, r.metrics.first { it.aspect == "Movement speed" }.verdict)
        assertTrue(r.suggestions.any { it.title.contains("slower") })
    }

    @Test fun `shake advice uses the camera's own stabilisation modes`() {
        val gimbal = TakeComparator.compare(profile(jitter = 0.02), profile(), Pocket3.profile)
        val eis = TakeComparator.compare(profile(jitter = 0.02), profile(), Action5Pro.profile)
        val tiltLocked = Pocket3.profile.stabilizationModes.first { it.id == "tilt_locked" }.name
        val rockSteady = Action5Pro.profile.stabilizationModes.first { it.id == "rocksteady_plus" }.name
        assertTrue(gimbal.suggestions.first { it.title == "Steady the shot" }.detail.contains(tiltLocked))
        assertTrue(eis.suggestions.first { it.title == "Steady the shot" }.detail.contains(rockSteady))
    }

    @Test fun `tighter framing asks to step back and never mentions aperture`() {
        val r = TakeComparator.compare(profile(framing = Framing.CLOSE_UP, palette = listOf(0xFF303030.toInt())), profile(framing = Framing.WIDE), Action5Pro.profile)
        val framing = r.suggestions.first { it.title.startsWith("Frame") }
        assertTrue(framing.detail.contains("Step back"))
        assertTrue(r.suggestions.any { it.title.startsWith("Brighten") })
        r.suggestions.forEach { assertFalse(it.detail.contains("open the aperture", ignoreCase = true)) }
        r.suggestions.forEach { assertFalse(it.detail.contains("f/", ignoreCase = true)) }
    }

    @Test fun `a warmer take is told to lower the white balance`() {
        val r = TakeComparator.compare(profile(palette = listOf(warm)), profile(), Pocket3.profile)
        assertTrue(r.suggestions.any { it.title == "Cooler white balance" && it.detail.contains("Lower") })
    }

    @Test fun `a short take is told to record longer`() {
        val r = TakeComparator.compare(profile(durationMs = 2000), profile(durationMs = 5000), Pocket3.profile)
        assertTrue(r.suggestions.any { it.title == "Record longer" })
    }

    @Test fun `unmeasured aspects are reported as not measured, not guessed`() {
        val take = profile(tilt = null, framing = Framing.UNKNOWN, palette = emptyList())
        val r = TakeComparator.compare(take, profile(), Pocket3.profile)
        assertEquals(MatchVerdict.UNKNOWN, r.metrics.first { it.aspect == "Shot size" }.verdict)
        assertEquals(MatchVerdict.UNKNOWN, r.metrics.first { it.aspect == "Horizon" }.verdict)
        assertEquals(MatchVerdict.UNKNOWN, r.metrics.first { it.aspect == "Exposure" }.verdict)
    }

    @Test fun `technique comparison is labelled as such and checks the expected move`() {
        val r = TakeComparator.compareToTechnique(profile(movement = CameraMovement.STATIC, dx = 0.0), technique("dolly_in", CameraMovement.DOLLY_IN), Pocket3.profile)
        assertEquals(ComparisonBasis.TECHNIQUE, r.basis)
        assertEquals(MatchVerdict.OFF, r.metrics.first { it.aspect == "Camera movement" }.verdict)
        assertTrue(r.metrics.none { it.aspect == "Exposure" || it.aspect == "Length" })
    }

    @Test fun `a push-in is close to a zoom on a camera without optical zoom`() {
        val r = TakeComparator.compare(profile(movement = CameraMovement.PUSH_IN, dx = 0.0), profile(movement = CameraMovement.ZOOM_IN, dx = 0.0), Pocket3.profile)
        val m = r.metrics.first { it.aspect == "Camera movement" }
        assertEquals(MatchVerdict.CLOSE, m.verdict)
        assertNotNull(m.note)
    }

    @Test fun `an uncertain movement reading is not scored as a miss`() {
        val r = TakeComparator.compare(profile(movement = CameraMovement.TILT_UP, confidence = 0.2f), profile(), Pocket3.profile)
        val m = r.metrics.first { it.aspect == "Camera movement" }
        assertEquals(MatchVerdict.UNKNOWN, m.verdict)
        assertTrue(r.suggestions.none { it.priority == 1 })
    }
}
