package com.scanfi.app.processing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The gate exists to run the corner model once per page, and to never capture a page that is still turning.
 */
class PageTurnGateTest {

    private fun frame(value: Int, size: Int = 64): ByteArray = ByteArray(size * size) { value.toByte() }

    /** A frame that differs from [base] by roughly [delta] per cell, in both directions. */
    private fun frameAround(base: Int, delta: Int): ByteArray =
        ByteArray(64 * 64) { i -> (base + if (i % 2 == 0) delta else -delta).toByte() }

    @Test
    fun `the first frame starts the clock and never captures`() {
        val gate = PageTurnGate()
        val d = gate.sample(frame(120), 64, 64, 0)
        assertEquals(PageTurnGate.State.STARTING, d.state)
        assertFalse(d.captureNow)
    }

    @Test
    fun `a held page fires once after a third of a second, then stays quiet`() {
        val gate = PageTurnGate()
        gate.sample(frame(120), 64, 64, 0)
        assertFalse(gate.sample(frame(120), 64, 64, 100).captureNow)
        assertFalse(gate.sample(frame(120), 64, 64, 300).captureNow)
        assertTrue(gate.sample(frame(120), 64, 64, 340).captureNow)
        assertFalse(gate.sample(frame(120), 64, 64, 900).captureNow)
    }

    @Test
    fun `camera noise under the threshold still counts as steady`() {
        val gate = PageTurnGate()
        gate.sample(frame(120), 64, 64, 0)
        // 4.0 average difference: the worst a held page measured.
        val noisy = frameAround(120, 4)
        assertFalse(gate.sample(noisy, 64, 64, 100).captureNow)
        val d = gate.sample(noisy, 64, 64, 400)
        assertEquals(PageTurnGate.State.STEADY, d.state)
        assertTrue(d.captureNow)
    }

    @Test
    fun `a page turning is never captured and clears the latch`() {
        val gate = PageTurnGate()
        gate.sample(frame(120), 64, 64, 0)
        assertTrue(gate.sample(frame(120), 64, 64, 400).captureNow)
        // 16.0 average difference: a different page.
        val turn = gate.sample(frameAround(120, 16), 64, 64, 500)
        assertEquals(PageTurnGate.State.TURNING, turn.state)
        assertFalse(turn.captureNow)
        assertTrue(turn.difference >= 5f)
    }

    @Test
    fun `the next page that settles fires again`() {
        val gate = PageTurnGate()
        gate.sample(frame(120), 64, 64, 0)
        assertTrue(gate.sample(frame(120), 64, 64, 400).captureNow)
        gate.sample(frameAround(120, 16), 64, 64, 500)   // turning
        // The first frame of the new page still differs from the turning one, so it is a jump too.
        assertEquals(PageTurnGate.State.TURNING, gate.sample(frame(200), 64, 64, 600).state)
        // From here the page is held: the clock starts on this frame, not on the one before it.
        assertFalse(gate.sample(frame(200), 64, 64, 700).captureNow)
        assertFalse(gate.sample(frame(200), 64, 64, 1000).captureNow)
        assertTrue(gate.sample(frame(200), 64, 64, 1040).captureNow)
    }

    @Test
    fun `a manual shot stops the same page from firing again`() {
        val gate = PageTurnGate()
        gate.sample(frame(120), 64, 64, 0)
        gate.markCaptured()
        assertFalse(gate.sample(frame(120), 64, 64, 900).captureNow)
    }
}
