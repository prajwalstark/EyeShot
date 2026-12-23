package com.eyeshot.analysis.movement

import com.eyeshot.domain.model.CameraMovement
import org.junit.Assert.*
import org.junit.Test

class TakeWindowTest {
    private val dt = 0.25

    /** One pair per quarter second with the given horizontal speed (fraction of frame per second). */
    private fun pairs(speeds: List<Double>) = speeds.mapIndexed { i, v ->
        PairMotion(((i + 1) * dt * 1_000_000).toLong(), dt, GlobalMotion(v * dt, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 40), 10.0)
    }
    // 2 s still, 3 s pan, 2 s still.
    private val take = pairs(List(8) { 0.0 } + List(12) { -0.2 } + List(8) { 0.0 })

    @Test fun `finds the move between the handles and measures its real speed`() {
        val w = TakeWindow.select(take, moving = true, targetUs = 3_000_000)!!
        assertEquals(2_000_000L..5_000_000L, w)
        assertEquals(-0.2, MovementClassifier.classify(TakeWindow.within(take, w)).stats.dxPerSec, 0.001)
        // Averaged over the whole take the same move reads less than half as fast.
        assertTrue(MovementClassifier.classify(take).stats.dxPerSec > -0.1)
    }

    @Test fun `trims handles when there is no original length`() {
        val w = TakeWindow.select(take, moving = true, targetUs = null)!!
        assertTrue(w.first in 1_500_000L..2_000_000L)
        assertTrue(w.last in 5_000_000L..5_500_000L)
        assertEquals(CameraMovement.PAN_RIGHT, MovementClassifier.classify(TakeWindow.within(take, w)).movement)
    }

    @Test fun `shake is not mistaken for the move`() {
        val shaky = pairs(List(12) { if (it % 2 == 0) 0.4 else -0.4 } + List(12) { 0.2 })
        val w = TakeWindow.select(shaky, moving = true, targetUs = 3_000_000)!!
        assertEquals(3_000_000L, w.first)
    }

    @Test fun `a locked-off shot uses the middle of the take`() {
        assertEquals(2_000_000L..5_000_000L, TakeWindow.select(take, moving = false, targetUs = 3_000_000))
    }

    @Test fun `a take shorter than the original, or without movement, is used whole`() {
        assertEquals(0L..7_000_000L, TakeWindow.select(take, moving = true, targetUs = 10_000_000))
        assertEquals(0L..2_000_000L, TakeWindow.select(pairs(List(8) { 0.0 }), moving = true, targetUs = null))
        assertNull(TakeWindow.select(emptyList(), moving = true, targetUs = null))
    }
}
