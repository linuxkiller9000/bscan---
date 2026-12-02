package com.bscan.app.ocr

import com.bscan.app.ocr.paddle.OcrLineFilter
import com.bscan.app.ocr.paddle.TextBox
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which boxes get a rotated pass, and which readings are noise from a graphic. */
class OcrLineFilterTest {

    @Test
    fun aSidewaysTitleBoxIsVertical() {
        // The cover of his chemistry book: CHEMISTRY is set down the page, 159 px wide and 429 px tall.
        assertTrue(TextBox(143f, 120f, 302f, 549f, 0.9f).isVertical())
        assertTrue(TextBox(105f, 600f, 162f, 816f, 0.9f).isVertical())
    }

    @Test
    fun aNormalTextLineIsNotVertical() {
        assertFalse(TextBox(40f, 700f, 500f, 740f, 0.9f).isVertical())
        // A single letter is not a sideways line.
        assertFalse(TextBox(100f, 100f, 120f, 140f, 0.9f).isVertical())
    }

    @Test
    fun shortLowConfidenceNoiseIsDropped() {
        // The stray "8" read off the logo mark.
        assertFalse(OcrLineFilter.keep("8", 0.30f))
        assertFalse(OcrLineFilter.keep("-", 0.90f))
        assertFalse(OcrLineFilter.keep("   ", 1.0f))
    }

    @Test
    fun realTextIsKept() {
        assertTrue(OcrLineFilter.keep("Chapter 5", 0.99f))
        assertTrue(OcrLineFilter.keep("PART 2", 0.98f))
        // A confident single character is real text (a page number).
        assertTrue(OcrLineFilter.keep("8", 0.90f))
    }
}
