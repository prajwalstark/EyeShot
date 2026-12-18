package com.eyeshot.analysis.scene

import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class SceneDetectorTest {
    private val step = 250_000L // 4 samples per second
    private val a = SyntheticScene(1)
    private val b = SyntheticScene(2, tint = 0x3060C0)
    private val c = SyntheticScene(3, tint = 0xC06020)

    private fun pan(scene: SyntheticScene, startIndex: Int, n: Int, speedPx: Double = 3.0) =
        (0 until n).map { scene.view((startIndex + it) * step, 200 + it * speedPx, 135.0) }

    @Test fun `detects hard cuts between different scenes`() {
        val frames = pan(a, 0, 12) + pan(b, 12, 10) + pan(c, 22, 12)
        val boundaries = SceneDetector().detect(features(frames))
        assertEquals(listOf(BoundaryKind.CUT, BoundaryKind.CUT), boundaries.map { it.kind })
        assertEquals(12 * step, boundaries[0].timeUs)
        assertEquals(22 * step, boundaries[1].timeUs)
        assertTrue(boundaries.all { it.confidence >= 0.55f })
    }

    @Test fun `continuous pan produces no false cuts`() {
        val frames = (0 until 40).map { a.view(it * step, 100 + it * 6.0, 135.0) }
        assertTrue(SceneDetector().detect(features(frames)).isEmpty())
    }

    @Test fun `detects fade to black`() {
        val frames = pan(a, 0, 10) + (10 until 13).map { SyntheticScene.black(it * step) } + pan(b, 13, 10)
        val boundaries = SceneDetector().detect(features(frames))
        assertEquals(1, boundaries.size)
        assertEquals(BoundaryKind.FADE, boundaries[0].kind)
        assertEquals(13 * step, boundaries[0].timeUs)
    }

    @Test fun `detects dissolve as gradual transition`() {
        val first = pan(a, 0, 10)
        val second = pan(b, 18, 10)
        val fromA = a.view(10 * step, 230.0, 135.0); val toB = b.view(17 * step, 200.0, 135.0)
        val mix = (1..7).map { SyntheticScene.blend(fromA, toB, it / 8.0, (10 + it) * step) }
        val boundaries = SceneDetector().detect(features(first + mix + second))
        assertEquals(1, boundaries.size)
        assertEquals(BoundaryKind.DISSOLVE, boundaries[0].kind)
        assertTrue(boundaries[0].timeUs in 11 * step..17 * step)
    }

    @Test fun `segments cover the whole video`() {
        val segs = Segmenter.segments(10_000_000, listOf(SceneBoundary(3_000_000, BoundaryKind.CUT, 1.0, 0.9f), SceneBoundary(7_000_000, BoundaryKind.FADE, 1.0, 0.9f)))
        assertEquals(3, segs.size)
        assertEquals(0L, segs.first().startUs); assertEquals(10_000_000L, segs.last().endUs)
        assertNull(segs.first().boundaryIn)
    }

    @Test fun `refiner narrows a cut to the real frame`() = runTest {
        val realCut = 1_130_000L
        val fetch: suspend (Long) -> com.eyeshot.domain.model.analysis.FrameSample? = { t ->
            if (t < realCut) a.view(t, 200.0, 135.0) else b.view(t, 200.0, 135.0)
        }
        val coarse = SceneBoundary(1_250_000, BoundaryKind.CUT, 0.8, 0.8f, 1_000_000, 1_250_000)
        val refined = BoundaryRefiner(toleranceUs = 20_000).refine(coarse, fetch)
        assertTrue("refined ${refined.timeUs}", refined.timeUs in realCut..realCut + 20_000)
    }

    @Test fun `sensitivity changes detections monotonically`() {
        val frames = pan(a, 0, 10) + pan(SyntheticScene(1, tint = 0x202020), 10, 10)
        val f = features(frames)
        val sensitive = SceneDetector(DetectorConfig(sensitivity = 1f)).detect(f).size
        val conservative = SceneDetector(DetectorConfig(sensitivity = 0f)).detect(f).size
        assertTrue(sensitive >= conservative)
    }
}
