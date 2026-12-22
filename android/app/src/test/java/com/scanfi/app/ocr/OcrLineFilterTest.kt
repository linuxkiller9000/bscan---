package com.scanfi.app.ocr

import com.scanfi.app.ocr.paddle.OcrLineFilter
import com.scanfi.app.ocr.paddle.TextBox
import org.junit.Assert.assertEquals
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

    @Test
    fun theSwitchIsOffUnlessItIsTurnedOn() {
        // The measured cases, from the models run over nine of his pages: a short reading the recogniser was only
        // fairly sure of is dropped by default and kept when he turns the switch on.
        assertFalse(OcrLineFilter.keep("TP", 0.605f))
        assertFalse(OcrLineFilter.keep("EL", 0.600f))
        assertFalse(OcrLineFilter.keep("00", 0.636f))
        assertTrue(OcrLineFilter.keep("TP", 0.605f, keepShortReadings = true))
        assertTrue(OcrLineFilter.keep("EL", 0.600f, keepShortReadings = true))
        assertTrue(OcrLineFilter.keep("00", 0.636f, keepShortReadings = true))
    }

    @Test
    fun theSwitchStillDropsTheNoiseItShould() {
        // Below the measured threshold it stays noise even with the switch on: these are the readings the sweep
        // found at 0.55 and lower, which were `O`, `o`, circled digits and fragments.
        assertFalse(OcrLineFilter.keep("O", 0.569f, keepShortReadings = true))
        assertFalse(OcrLineFilter.keep("o", 0.565f, keepShortReadings = true))
        assertFalse(OcrLineFilter.keep("\u2460", 0.570f, keepShortReadings = true))
        assertFalse(OcrLineFilter.keep("0", 0.111f, keepShortReadings = true))
        // And the rule for punctuation is untouched: no letters or digits, nothing to keep.
        assertFalse(OcrLineFilter.keep("--", 0.99f, keepShortReadings = true))
    }

    @Test
    fun theThresholdIsTheMeasuredOne() {
        assertEquals(0.60f, OcrLineFilter.SHORT_CONFIDENCE, 0.0001f)
        // Exactly on the threshold counts as confident enough; a hair under does not.
        assertTrue(OcrLineFilter.keep("TP", 0.60f, keepShortReadings = true))
        assertFalse(OcrLineFilter.keep("TP", 0.599f, keepShortReadings = true))
    }
}
