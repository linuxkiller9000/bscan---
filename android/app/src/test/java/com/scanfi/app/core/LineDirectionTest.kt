package com.scanfi.app.core

import com.scanfi.app.core.model.LineDirection
import org.junit.Assert.assertEquals
import org.junit.Test

/** A line's direction follows the script that dominates it, not whatever its first character is. */
class LineDirectionTest {

    @Test
    fun aNumberedArabicLineIsRightToLeft() {
        assertEquals(LineDirection.Direction.RTL, LineDirection.of("٣ - عدد النواتج"))
        assertEquals(LineDirection.Direction.RTL, LineDirection.of("12) حدد الفكرة التي"))
        assertEquals(LineDirection.Direction.RTL, LineDirection.of("1. المحاضرة الأولى"))
    }

    @Test
    fun anEnglishLineIsLeftToRight() {
        assertEquals(LineDirection.Direction.LTR, LineDirection.of("Chapter 5"))
        assertEquals(LineDirection.Direction.LTR, LineDirection.of("2) Which of the following"))
    }

    @Test
    fun aMostlyArabicLineWithALatinWordStaysRightToLeft() {
        assertEquals(LineDirection.Direction.RTL, LineDirection.of("الفصل 5 من الكتاب"))
    }

    @Test
    fun aLineOfDigitsOrPunctuationHasNoDirectionOfItsOwn() {
        assertEquals(LineDirection.Direction.NEUTRAL, LineDirection.of("12 - 5"))
        assertEquals(LineDirection.Direction.NEUTRAL, LineDirection.of("..."))
        assertEquals(LineDirection.Direction.NEUTRAL, LineDirection.of(""))
    }
}
