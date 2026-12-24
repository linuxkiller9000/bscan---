package com.scanfi.app.processing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuadDetectorTest {

    /** Renders a filled convex quad (pixel coords) on a flat background. */
    private fun scene(w: Int, h: Int, bg: Int, fg: Int, q: FloatArray): ByteArray {
        val g = ByteArray(w * h) { bg.toByte() }
        for (y in 0 until h) for (x in 0 until w) {
            var inside = true
            for (i in 0 until 4) {
                val j = (i + 1) % 4
                val cross = (q[j * 2] - q[i * 2]) * (y - q[i * 2 + 1]) - (q[j * 2 + 1] - q[i * 2 + 1]) * (x - q[i * 2])
                if (cross < 0) { inside = false; break }
            }
            if (inside) g[y * w + x] = fg.toByte()
        }
        return g
    }

    private fun assertQuadNear(expected: FloatArray, actual: Quad, w: Int, h: Int, tolPx: Float) {
        for (i in 0 until 4) {
            assertEquals("x$i", expected[i * 2], actual.x(i) * (w - 1), tolPx)
            assertEquals("y$i", expected[i * 2 + 1], actual.y(i) * (h - 1), tolPx)
        }
    }

    @Test fun findsSkewedBrightPageOnDarkTable() {
        val w = 200; val h = 260
        val q = floatArrayOf(30f, 40f, 170f, 25f, 180f, 225f, 20f, 215f)
        val quad = QuadDetector.detect(scene(w, h, 50, 220, q), w, h)
        assertNotNull(quad)
        assertQuadNear(q, quad!!, w, h, 6f)
    }

    @Test fun findsDarkPageOnBrightBackground() {
        val w = 200; val h = 200
        val q = floatArrayOf(40f, 30f, 160f, 40f, 150f, 170f, 35f, 160f)
        val quad = QuadDetector.detect(scene(w, h, 230, 40, q), w, h)
        assertNotNull(quad)
        assertQuadNear(q, quad!!, w, h, 6f)
    }

    @Test fun landscapePageIsFound() {
        val w = 300; val h = 200
        val q = floatArrayOf(20f, 30f, 280f, 20f, 285f, 175f, 25f, 180f)
        val quad = QuadDetector.detect(scene(w, h, 40, 210, q), w, h)
        assertNotNull(quad)
        assertTrue(quad!!.isValid())
        assertQuadNear(q, quad, w, h, 6f)
    }

    @Test fun flatImageIsNotADocument() {
        assertNull(QuadDetector.detect(ByteArray(100 * 100) { 128.toByte() }, 100, 100))
    }

    @Test fun lowLightPageStillFound() {
        val w = 200; val h = 240
        val q = floatArrayOf(30f, 30f, 170f, 30f, 170f, 210f, 30f, 210f)
        val quad = QuadDetector.detect(scene(w, h, 8, 70, q), w, h)
        assertNotNull(quad)
        assertQuadNear(q, quad!!, w, h, 6f)
    }

    @Test fun tinyBlobIsRejected() {
        val w = 200; val h = 200
        val q = floatArrayOf(90f, 90f, 110f, 90f, 110f, 110f, 90f, 110f)
        assertNull(QuadDetector.detect(scene(w, h, 40, 220, q), w, h))
    }
}
