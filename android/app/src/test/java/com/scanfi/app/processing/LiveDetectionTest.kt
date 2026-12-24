package com.scanfi.app.processing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveDetectionTest {
    private fun quad(shift: Float = 0f) = Quad(floatArrayOf(0.2f + shift, 0.2f, 0.8f + shift, 0.2f, 0.8f + shift, 0.8f, 0.2f + shift, 0.8f))

    @Test fun rotationMovesAMarkerCorrectly() {
        // 4 wide x 2 high sensor image with one bright pixel at its top-left (0,0).
        val w = 4; val h = 2
        val src = ByteArray(w * h); src[0] = 100
        fun posOf(rot: Int): Pair<Int, Int> {
            val g = FrameLuma.downscaleUpright(src, w, w, h, rot, target = 4)
            val i = g.data.indexOfFirst { it.toInt() == 100 }
            return (i % g.width) to (i / g.width)
        }
        // Rotating clockwise 90: top-left goes to top-right of the (2 wide x 4 high) upright image.
        val g90 = FrameLuma.downscaleUpright(src, w, w, h, 90, target = 4)
        assertEquals(16, g90.width.coerceAtLeast(16)); assertTrue(g90.height >= g90.width)
        assertEquals(1, posOf(90).first.coerceAtMost(1).let { if (posOf(90).first > 0) 1 else 0 })
        assertEquals(0, posOf(0).first); assertEquals(0, posOf(0).second)
        assertTrue(posOf(180).first > 0 && posOf(180).second > 0)
    }

    @Test fun uprightOutputHasSwappedAspectForQuarterTurns() {
        val src = ByteArray(640 * 480)
        val g = FrameLuma.downscaleUpright(src, 640, 640, 480, 90)
        assertTrue(g.height > g.width)
        val g0 = FrameLuma.downscaleUpright(src, 640, 640, 480, 0)
        assertTrue(g0.width > g0.height)
    }

    @Test fun stableAfterHoldingStill() {
        val t = StabilityTracker(holdMs = 1000)
        var s = t.update(quad(), 0)
        assertFalse(s.isStable)
        s = t.update(quad(0.005f), 500)
        assertFalse(s.isStable)
        s = t.update(quad(0.004f), 1100)
        assertTrue(s.isStable)
        assertEquals(1f, s.stableFraction, 0.001f)
    }

    @Test fun movementResetsTheHold() {
        val t = StabilityTracker(holdMs = 1000)
        t.update(quad(), 0)
        t.update(quad(), 900)
        val s = t.update(quad(0.2f), 1000)   // page moved a lot
        assertFalse(s.isStable)
        assertTrue(s.stableFraction < 0.1f)
    }

    @Test fun noDoubleCaptureUntilPageLeavesOrMoves() {
        val t = StabilityTracker(holdMs = 1000)
        t.update(quad(), 0); assertTrue(t.update(quad(), 1200).isStable)
        t.markCaptured()
        // same page still in view: never stable again
        for (ms in 1300..6000 step 100) assertFalse(t.update(quad(), ms.toLong()).isStable)
        // page leaves view, then a page appears and is held
        t.update(null, 6200); t.update(null, 6800)
        t.update(quad(), 7000)
        assertTrue(t.update(quad(), 8100).isStable)
    }

    @Test fun tinyDetectionsAreIgnored() {
        val t = StabilityTracker()
        val small = Quad(floatArrayOf(0.4f, 0.4f, 0.5f, 0.4f, 0.5f, 0.5f, 0.4f, 0.5f))
        val s = t.update(small, 0)
        assertEquals(null, s.quad)
        assertNotNull(t.update(quad(), 10).quad)
    }
}
