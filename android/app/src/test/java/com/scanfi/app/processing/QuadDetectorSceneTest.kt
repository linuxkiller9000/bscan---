package com.scanfi.app.processing

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Detector regression on synthetic photos of a printed page (a rendered page perspective-warped onto a
 * desk with noise and blur): portrait, landscape, rotated, skewed, low light, shadow.
 * Corner order is TL, TR, BR, BL; tolerance is about 3 percent of the frame.
 */
class QuadDetectorSceneTest {
    private class Scene(val name: String, val w: Int, val h: Int, val quad: FloatArray)

    private val scenes = listOf(
        Scene("portrait_skewed", 192, 256, floatArrayOf(27.5f, 33.3f, 152.3f, 21.1f, 166.4f, 224.0f, 19.2f, 213.1f)),
        Scene("landscape", 256, 192, floatArrayOf(33.9f, 35.2f, 212.7f, 22.7f, 222.1f, 156.8f, 43.3f, 169.3f)),
        Scene("rotated30", 192, 256, floatArrayOf(83.3f, 28.3f, 188.7f, 89.1f, 108.7f, 227.7f, 3.3f, 166.9f)),
        Scene("low_light", 192, 256, floatArrayOf(27.5f, 33.3f, 152.3f, 21.1f, 166.4f, 224.0f, 19.2f, 213.1f)),
        Scene("shadow_gradient", 192, 256, floatArrayOf(22.4f, 26.9f, 156.8f, 24.3f, 160.0f, 230.4f, 24.3f, 224.0f)),
        Scene("light_desk", 192, 256, floatArrayOf(28.8f, 33.3f, 153.6f, 25.6f, 163.8f, 220.8f, 21.1f, 217.6f)),
    )

    /** Minimal binary PGM (P5) reader, so the test needs no image library. */
    private fun loadPgm(path: String): Triple<ByteArray, Int, Int> {
        val bytes = File(path).readBytes()
        var pos = 0
        fun token(): String {
            while (bytes[pos].toInt().toChar().isWhitespace()) pos++
            val st = pos
            while (!bytes[pos].toInt().toChar().isWhitespace()) pos++
            return String(bytes, st, pos - st)
        }
        check(token() == "P5")
        val w = token().toInt(); val h = token().toInt(); token()
        pos++
        return Triple(bytes.copyOfRange(pos, pos + w * h), w, h)
    }

    private fun resource(name: String) = File(javaClass.getResource("/scenes/$name.pgm")!!.toURI()).path

    @Test fun findsPageInEveryScene() {
        for (s in scenes) {
            val (g, w, h) = loadPgm(resource(s.name))
            assertEquals(s.w, w); assertEquals(s.h, h)
            val q = QuadDetector.detect(g, w, h)
            assertNotNull("no page found in ${s.name}", q)
            val tol = 0.03f * maxOf(w, h)
            for (i in 0 until 4) {
                assertEquals("${s.name} x$i", s.quad[i * 2], q!!.x(i) * (w - 1), tol)
                assertEquals("${s.name} y$i", s.quad[i * 2 + 1], q.y(i) * (h - 1), tol)
            }
        }
    }

    @Test fun noiseIsNotADocument() {
        val (g, w, h) = loadPgm(resource("noise"))
        assertNull(QuadDetector.detect(g, w, h))
    }

    /** Optional: BSCAN_REAL_PGM=/path/photo.pgm (256 px long edge) runs the detector on a real photo and prints the corners. */
    @Test fun realPhotoIfProvided() {
        val p = System.getenv("BSCAN_REAL_PGM") ?: return
        val (g, w, h) = loadPgm(p)
        val q = QuadDetector.detect(g, w, h)
        assertNotNull(q)
        println("REAL_QUAD " + q!!.serialize())
        assertTrue(q.area() > 0.3f)
    }

    /**
     * A bright page on a dark desk with a second bright sheet running off the right edge (his exam photo
     * scene, rebuilt synthetically). The detector must return the page, not the union of the two.
     */
    @Test fun findsPageNextToASecondBrightSheet() {
        val (g, w, h) = loadPgm(resource("two_sheets"))
        assertEquals(192, w); assertEquals(256, h)
        val q = QuadDetector.detect(g, w, h)
        assertNotNull("no page found next to a second bright sheet", q)
        val expected = floatArrayOf(20.6f, 64.6f, 116.1f, 54.6f, 130.4f, 191.4f, 35.0f, 201.4f)
        val tol = 0.03f * maxOf(w, h)
        for (i in 0 until 4) {
            assertEquals("x$i", expected[i * 2], q!!.x(i) * (w - 1), tol)
            assertEquals("y$i", expected[i * 2 + 1], q.y(i) * (h - 1), tol)
        }
    }
}
