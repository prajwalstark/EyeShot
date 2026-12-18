package com.eyeshot.domain.usecase

import com.eyeshot.camera.action5pro.Action5Pro
import com.eyeshot.camera.pocket3.Pocket3
import com.eyeshot.domain.model.*
import org.junit.Assert.*
import org.junit.Test

class ShotGuidanceTest {
    private fun shot(framing: Framing, movement: CameraMovement = CameraMovement.STATIC) = DetectedShot(
        id = 1, videoId = 1, index = 0, startMs = 0, endMs = 3000, thumbnailPath = null,
        framing = framing, angle = CameraAngle.EYE_LEVEL, movement = movement, movementAlternatives = emptyList(),
        subjectMovement = SubjectMovement.NONE, transitionIn = TransitionType.NONE, confidence = Confidence(),
        motion = MotionStats(dxPerSec = -0.1), palette = emptyList(), lightingNote = null, origin = DataOrigin.DETECTED, notes = "",
    )

    @Test fun `vertical fov derived from horizontal`() {
        assertEquals(53.0, ShotGuidance.verticalFov(84.0), 1.5)
    }

    @Test fun `close up on action cam warns about fixed focus`() {
        val d = ShotGuidance.distanceFor(Action5Pro.profile, Framing.EXTREME_CLOSE_UP)!!
        assertNotNull(d.warning)
        val p = ShotGuidance.distanceFor(Pocket3.profile, Framing.MEDIUM)!!
        assertNull(p.warning)
        assertTrue(p.meters in 0.5..1.5)
    }

    @Test fun `wider framing means greater distance`() {
        val m = ShotGuidance.distanceFor(Pocket3.profile, Framing.MEDIUM)!!.meters
        val w = ShotGuidance.distanceFor(Pocket3.profile, Framing.WIDE)!!.meters
        assertTrue(w > m)
    }

    @Test fun `guide contains movement step and record time`() {
        val g = ShotGuidance.guide(shot(Framing.MEDIUM, CameraMovement.PAN_RIGHT), Pocket3.definition)
        assertTrue(g.steps.any { "right" in it })
        assertEquals(7.0, g.recordSeconds, 0.01)
    }

    @Test fun `csv export escapes commas`() {
        val project = Project(1, "Trip, Day 1", "", Pocket3.ID, null, null, "", 0, 0)
        val item = ShotListItem(1, 1, 0, "Pan, slow", null, null, "", false, 2000, null, CameraMovement.PAN_LEFT, Framing.WIDE, null, null, null, null)
        val csv = ShotListExporter.csv(project, listOf(ShotList(1, 1, "Main", listOf(item))), Pocket3.profile)
        assertTrue(csv.contains("\"Trip, Day 1\""))
        assertTrue(csv.contains("\"Pan, slow\""))
        assertTrue(csv.contains("2.0"))
    }
}
