package com.scanfi.app.processing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrPrepTest {
    private val w = 240
    private val h = 160

    /** Paper with a strong left-to-right shadow and dark "ink" strokes. */
    private fun shadowedPage(): Pair<ByteArray, BooleanArray> {
        val ink = BooleanArray(w * h)
        val g = ByteArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val light = 230 - x * 140 / w            // 230 on the left, ~90 on the right
            val isInk = (y % 20 in 8..10) && x in 20..w - 20
            ink[y * w + x] = isInk
            g[y * w + x] = (if (isInk) light * 40 / 100 else light).toByte()
        }
        return g to ink
    }

    @Test fun flatteningEvensOutShadow() {
        val (g, ink) = shadowedPage()
        val f = OcrPrep.flattenIllumination(g, w, h)
        fun paperAt(x: Int) = f[5 * w + x].toInt() and 0xFF
        assertTrue("left ${paperAt(30)} right ${paperAt(w - 30)}", kotlin.math.abs(paperAt(30) - paperAt(w - 30)) < 25)
        // ink stays clearly darker than paper on both sides of the shadow
        for (x in intArrayOf(40, w - 40)) assertTrue((f[9 * w + x].toInt() and 0xFF) < paperAt(x) - 60)
        assertTrue(ink.any { it })
    }

    @Test fun adaptiveThresholdKeepsInkAcrossShadow() {
        val (g, ink) = shadowedPage()
        val bw = OcrPrep.adaptiveThreshold(g, w, h)
        for (x in intArrayOf(40, 120, w - 40)) {
            assertEquals("ink at $x", 0, bw[9 * w + x].toInt() and 0xFF)
            assertEquals("paper at $x", 255, bw[3 * w + x].toInt() and 0xFF)
        }
        assertTrue(ink.any { it })
    }

    @Test fun medianRemovesSaltNoiseButKeepsStrokes() {
        val g = ByteArray(w * h) { 255.toByte() }
        g[50 * w + 50] = 0                      // single dark speck
        for (x in 20 until 100) for (y in 80..84) g[y * w + x] = 0   // 5 px thick stroke
        val m = OcrPrep.median3x3(g, w, h)
        assertEquals(255, m[50 * w + 50].toInt() and 0xFF)
        assertEquals(0, m[82 * w + 60].toInt() and 0xFF)
    }

    @Test fun stretchMapsPaperToWhite() {
        val g = ByteArray(1000) { if (it < 50) 60 else 200.toByte() }
        val s = OcrPrep.stretch(g)
        assertEquals(255, s[500].toInt() and 0xFF)
        assertTrue((s[0].toInt() and 0xFF) < 40)
    }

    @Test fun asEditedLeavesPixelsAlone() {
        val px = IntArray(16) { 0xFF123456.toInt() }
        assertTrue(OcrPrep.process(px, 4, 4, OcrPrepMode.AS_EDITED) === px)
    }
}
