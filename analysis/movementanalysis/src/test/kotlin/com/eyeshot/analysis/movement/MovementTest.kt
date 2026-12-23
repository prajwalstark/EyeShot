package com.eyeshot.analysis.movement

import com.eyeshot.analysis.scene.SyntheticScene
import com.eyeshot.analysis.scene.Sharpness
import com.eyeshot.domain.model.CameraMovement
import com.eyeshot.domain.model.TransitionType
import com.eyeshot.domain.model.analysis.FrameSample
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class MovementTest {
    private val scene = SyntheticScene(7)
    private val est = BlockMatchingEstimator()
    private val dt = 0.25

    private fun analyse(frames: List<FrameSample>): MovementResult {
        val pairs = frames.zipWithNext { p, n ->
            PairMotion(n.timeUs, dt, GlobalMotionFitter.fit(est.vectors(p, n), n.width, n.height), Sharpness.of(n))
        }
        return MovementClassifier.classify(pairs)
    }

    @Test fun `global motion recovers a known translation`() {
        val a = scene.view(0, 200.0, 135.0); val b = scene.view(1, 206.0, 135.0) // camera moves right 6 canvas px = 3 output px
        val m = GlobalMotionFitter.fit(est.vectors(a, b), 160, 90)
        assertEquals(-3.0 / 160, m.tx, 0.004)
        assertEquals(0.0, m.ty, 0.004)
        assertTrue(m.inlierRatio > 0.7)
    }

    @Test fun `camera moving right is a pan right`() {
        val r = analyse((0 until 12).map { scene.view(it * 250_000L, 150 + it * 6.0, 135.0) })
        assertEquals(CameraMovement.PAN_RIGHT, r.movement)
        assertTrue(r.confidence > 0.5f)
        assertTrue(r.stats.dxPerSec < 0)
    }

    @Test fun `camera moving left is a pan left`() {
        val r = analyse((0 until 12).map { scene.view(it * 250_000L, 300 - it * 6.0, 135.0) })
        assertEquals(CameraMovement.PAN_LEFT, r.movement)
    }

    @Test fun `upward camera motion is a tilt up`() {
        val r = analyse((0 until 10).map { scene.view(it * 250_000L, 240.0, 170 - it * 4.0) })
        assertEquals(CameraMovement.TILT_UP, r.movement)
    }

    @Test fun `zooming in is classified as push in`() {
        val r = analyse((0 until 10).map { scene.view(it * 250_000L, 240.0, 135.0, zoom = 1.0 + it * 0.03) })
        assertEquals(CameraMovement.PUSH_IN, r.movement)
        assertTrue(r.stats.scalePerSec > 0.05)
        assertTrue(CameraMovement.DOLLY_IN in r.alternatives)
    }

    @Test fun `zooming out is classified as pull out`() {
        val r = analyse((0 until 10).map { scene.view(it * 250_000L, 240.0, 135.0, zoom = 1.4 - it * 0.03) })
        assertEquals(CameraMovement.PULL_OUT, r.movement)
    }

    @Test fun `still camera is static and shaky camera is handheld`() {
        val still = analyse((0 until 10).map { scene.view(it * 250_000L, 240.0, 135.0) })
        assertEquals(CameraMovement.STATIC, still.movement)
        val rnd = Random(3)
        val shaky = analyse((0 until 16).map { scene.view(it * 250_000L, 240.0 + rnd.nextInt(-5, 6), 135.0 + rnd.nextInt(-5, 6)) })
        assertEquals(CameraMovement.HANDHELD, shaky.movement)
    }

    @Test fun `horizon detector measures tilt and flags dutch angle`() {
        // Sky over ground with a tilted boundary.
        fun frame(tiltPxPerCol: Double) = FrameSample(0, 160, 90, IntArray(160 * 90) { i ->
            val x = i % 160; val y = i / 160
            if (y < 45 + (x - 80) * tiltPxPerCol) 0xFF87CEEB.toInt() else 0xFF2E4A1E.toInt()
        })
        val level = HorizonDetector.detect(frame(0.0))!!
        assertEquals(0.0, level.tiltDegrees, 2.0)
        assertEquals(0.5, level.yNormalized, 0.05)
        val tilted = HorizonDetector.detect(frame(-0.27))!! // rises to the right ≈ 15°
        assertEquals(15.0, tilted.tiltDegrees, 3.0)
        assertEquals(com.eyeshot.domain.model.CameraAngle.DUTCH_ANGLE, AngleEstimator.classify(tilted, null).value)
    }

    @Test fun `framing from face size`() {
        fun face(h: Float) = com.eyeshot.domain.model.analysis.SubjectRegion(0.5f, 0.4f, h * 0.75f, h, com.eyeshot.domain.model.analysis.SubjectRegion.Kind.FACE, 0.8f)
        assertEquals(com.eyeshot.domain.model.Framing.CLOSE_UP, FramingClassifier.classify(face(0.4f), null, null, null).value)
        assertEquals(com.eyeshot.domain.model.Framing.MEDIUM, FramingClassifier.classify(face(0.12f), null, null, null).value)
        assertEquals(com.eyeshot.domain.model.Framing.UNKNOWN, FramingClassifier.classify(null, null, null, null).value)
    }

    @Test fun `palette finds dominant colours`() {
        val f = FrameSample(0, 40, 20, IntArray(800) { if (it % 40 < 30) 0xFFFF0000.toInt() else 0xFF0000FF.toInt() })
        val p = PaletteExtractor.extract(f, k = 3)
        assertEquals(0xFFFF0000.toInt(), p.first())
        assertTrue(p.contains(0xFF0000FF.toInt()))
    }

    @Test fun `composition matcher scores identical frames highest`() {
        val ref = scene.view(0, 240.0, 135.0)
        val same = CompositionMatcher.compare(ref, scene.view(0, 240.0, 135.0))
        val shifted = CompositionMatcher.compare(ref, scene.view(0, 270.0, 135.0))
        val other = CompositionMatcher.compare(ref, SyntheticScene(99).view(0, 240.0, 135.0))
        assertTrue(same.score > shifted.score)
        assertTrue(shifted.score > other.score)
        assertTrue(shifted.advice.any { "left" in it })
    }

    @Test fun `fast blurry motion at a cut reads as whip pan`() {
        fun pm(tx: Double, sharp: Double) = PairMotion(0, 0.25, GlobalMotion(tx, 0.0, 0.0, 0.0, 0.9, 0.0, 0.0, 0.0, 30), sharp)
        val r = TransitionClassifier.classify(com.eyeshot.analysis.scene.BoundaryKind.CUT, listOf(pm(0.4, 0.01)), listOf(pm(0.35, 0.02)), null)
        assertEquals(TransitionType.WHIP_PAN, r.value)
        val plain = TransitionClassifier.classify(com.eyeshot.analysis.scene.BoundaryKind.CUT, listOf(pm(0.0, 0.3)), listOf(pm(0.0, 0.3)), 0.1)
        assertEquals(TransitionType.CUT, plain.value)
    }

    @Test fun `the pair spanning a hard cut is ignored when classifying the transition`() {
        // Samples every 0.1 s; hard cut between the frames at 2.967 s and 3.000 s (refined to frame accuracy).
        val step = 100_000L
        fun pm(endUs: Long, scale: Double) = PairMotion(endUs, step / 1e6, GlobalMotion(0.0, 0.0, scale, 0.0, 0.9, 0.0, 0.0, 0.0, 30), 0.3)
        val pairs = (1..60).map { i ->
            val end = i * step
            // The pair from 2.9 s to 3.0 s compares two unrelated shots: its fitted "scale" is garbage.
            pm(end, if (end == 3_000_000L) 0.9 else 0.004)
        }
        val (before, after) = TransitionClassifier.pairsAround(pairs, transitionStartUs = 2_966_667L, transitionEndUs = 3_000_000L, windowUs = 3 * step)
        assertTrue(before.isNotEmpty() && after.isNotEmpty())
        assertTrue(before.none { it.timeUs == 3_000_000L } && after.none { it.timeUs == 3_000_000L })
        assertEquals(listOf(2_700_000L, 2_800_000L, 2_900_000L), before.map { it.timeUs })
        assertEquals(listOf(3_100_000L, 3_200_000L, 3_300_000L), after.map { it.timeUs })
        val r = TransitionClassifier.classify(com.eyeshot.analysis.scene.BoundaryKind.CUT, before, after, 0.1)
        assertEquals(TransitionType.CUT, r.value)
    }
}
