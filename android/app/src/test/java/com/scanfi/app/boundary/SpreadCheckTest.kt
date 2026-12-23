package com.scanfi.app.boundary

import com.scanfi.app.processing.Quad
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The spread tell, checked against the numbers it was derived from rather than against intuition.
 *
 * Reference measurements on 150 annotated frames: single pages sit at a width/height of 0.92 and top out at 1.14;
 * spreads sit at 1.43. The threshold is 1.15, which catches 97% of spreads with no false alarms.
 */
class SpreadCheckTest {

    private val frameW = 640
    private val frameH = 480

    /** A quad whose width/height in pixels is exactly [ratio], centred in the frame. */
    private fun quadOfRatio(ratio: Float): Quad {
        val h = 0.6f
        val w = h * frameH * ratio / frameW
        val cx = 0.5f
        val cy = 0.5f
        return Quad(
            floatArrayOf(
                cx - w / 2, cy - h / 2,
                cx + w / 2, cy - h / 2,
                cx + w / 2, cy + h / 2,
                cx - w / 2, cy + h / 2,
            ),
        )
    }

    @Test
    fun `a single page is not a spread`() {
        assertFalse(SpreadCheck.isSpread(quadOfRatio(0.92f), frameW, frameH))
    }

    @Test
    fun `the widest single page measured still passes`() {
        assertFalse(SpreadCheck.isSpread(quadOfRatio(1.14f), frameW, frameH))
    }

    @Test
    fun `a typical spread is caught`() {
        assertTrue(SpreadCheck.isSpread(quadOfRatio(1.43f), frameW, frameH))
    }

    @Test
    fun `just above the threshold counts as a spread`() {
        // 1.16 rather than the constant itself: float rounding must not decide whether this test passes.
        assertTrue(SpreadCheck.isSpread(quadOfRatio(SpreadCheck.SPREAD_RATIO + 0.01f), frameW, frameH))
    }

    @Test
    fun `a tall page in a portrait frame is not a spread`() {
        val portrait = Quad(floatArrayOf(0.2f, 0.1f, 0.8f, 0.1f, 0.8f, 0.9f, 0.2f, 0.9f))
        assertFalse(SpreadCheck.isSpread(portrait, frameH, frameW))
    }
}
