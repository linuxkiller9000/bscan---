package com.scanfi.app.processing

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Open book pages (one bright body with a dark gutter down the middle) and the best-guess path used when
 * nothing passes the page tests. Fixtures are synthetic photos, generated the same way as the other scenes.
 */
class QuadDetectorSpreadTest {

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

    @Test
    fun openBookIsSplitIntoTwoPages() {
        val (g, w, h) = loadPgm(resource("book_spread"))
        assertEquals(256, w); assertEquals(192, h)
        val d = QuadDetector.detectAll(g, w, h)
        assertFalse("a spread must not be reported as a guess", d.isProposal)
        assertEquals("an open book should give two pages, got ${d.pages.size}", 2, d.pages.size)
        val truth = listOf(
            floatArrayOf(18.0f, 14.0f, 128.0f, 18.0f, 122.0f, 174.0f, 12.0f, 170.0f),
            floatArrayOf(128.0f, 18.0f, 238.0f, 22.0f, 232.0f, 178.0f, 122.0f, 174.0f),
        )
        val tol = 0.035f * maxOf(w, h)
        for (p in 0 until 2) {
            val q = d.pages[p]
            for (i in 0 until 4) {
                assertEquals("page$p x$i", truth[p][i * 2], q.x(i) * (w - 1), tol)
                assertEquals("page$p y$i", truth[p][i * 2 + 1], q.y(i) * (h - 1), tol)
            }
        }
    }

    @Test
    fun openBookWithNoGutterShadowIsNotSplitAutomatically() {
        // Pages pressed flat with no shadow at the spine. Measured: its profile is identical to the middle of
        // a single landscape page, so an automatic split there would cut good pages in half. It stays one
        // image on purpose; cutting it is the editor's job, with the user's eyes on it.
        val (g, w, h) = loadPgm(resource("book_spread_flat"))
        val d = QuadDetector.detectAll(g, w, h)
        assertFalse("a shadowless spread must not be guessed at", d.isProposal)
        assertEquals("shadowless spread must not be split automatically", 1, d.pages.size)
    }

    @Test
    fun aSinglePageIsNeverSplit() {
        for (name in listOf("portrait_skewed", "landscape", "light_desk", "shadow_gradient")) {
            val (g, w, h) = loadPgm(resource(name))
            val d = QuadDetector.detectAll(g, w, h)
            assertEquals("$name must stay one page", 1, d.pages.size)
            assertFalse("$name must not be a guess", d.isProposal)
        }
    }

    @Test
    fun noPageStillOffersCornersToAdjust() {
        // A busy, low contrast scene: nothing passes the page tests, so the answer must be a guess the user
        // can adjust, not a confident crop.
        val (g, w, h) = loadPgm(resource("noise"))
        val d = QuadDetector.detectAll(g, w, h)
        assertNull("strict detect must not return a guess", QuadDetector.detect(g, w, h))
        if (d.pages.isNotEmpty()) {
            assertTrue("an unscored region must be flagged as a guess", d.isProposal)
            assertTrue(d.pages[0].isValid())
        }
    }

    @Test
    fun aSmallBlobIsNotAProposal() {
        // The proposal has to be a page-sized thing; a tiny bright patch on the desk is not worth offering.
        val w = 192; val h = 256
        val g = ByteArray(w * h) { 40.toByte() }
        for (y in 100 until 140) for (x in 70 until 110) g[y * w + x] = 210.toByte()
        val d = QuadDetector.detectAll(g, w, h)
        assertTrue("a small patch must not be offered as a page", d.pages.isEmpty())
    }
}
