package com.eyeshot.analysis.movement

import com.eyeshot.analysis.scene.SyntheticScene
import com.eyeshot.domain.model.analysis.FrameSample
import org.junit.Assert.assertTrue
import org.junit.Test

class ParallaxTest {
    @Test fun `layered motion has more parallax than a flat pan`() {
        val near = SyntheticScene(11); val far = SyntheticScene(12, tint = 0x204080)
        // Top half = far layer moving slowly, bottom half = near layer moving fast (a truck/tracking move).
        fun layered(i: Int) = FrameSample(i.toLong(), 160, 90, IntArray(160 * 90) { p ->
            val y = p / 160
            val src = if (y < 45) far.view(0, 200 + i * 2.0, 100.0) else near.view(0, 200 + i * 10.0, 160.0)
            src.argb[p]
        })
        val est = BlockMatchingEstimator()
        val flat = SyntheticScene(7)
        val pFlat = GlobalMotionFitter.fit(est.vectors(flat.view(0, 200.0, 135.0), flat.view(1, 206.0, 135.0)), 160, 90).parallax
        val pLayer = GlobalMotionFitter.fit(est.vectors(layered(0), layered(1)), 160, 90).parallax
        println("parallax flat=$pFlat layered=$pLayer")
        assertTrue(pLayer > pFlat * 3)
        assertTrue(pLayer > 0.006)
        assertTrue(pFlat < 0.006)
    }
}
