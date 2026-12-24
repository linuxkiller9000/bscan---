package com.scanfi.app.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Line boxes survive the trip to the database column and back, whatever the text contains. */
class OcrLinesCodecTest {

    @Test
    fun aPageOfLinesComesBackExactly() {
        val lines = listOf(
            OcrLine("Chapter 5", 0.12f, 0.30f, 0.55f, 0.34f, 0),
            OcrLine("CHEMISTRY", 0.11f, 0.09f, 0.24f, 0.43f, 90),
            OcrLine("الفصل الخامس", 0.40f, 0.70f, 0.85f, 0.75f, 0),
        )
        val back = OcrLinesCodec.decode(OcrLinesCodec.encode(lines))
        assertEquals(lines, back)
    }

    @Test
    fun tabsNewlinesAndBackslashesInTextDoNotBreakTheRecord() {
        val nasty = "a\tb\nc\\d\re"
        val lines = listOf(
            OcrLine(nasty, 0.1f, 0.2f, 0.3f, 0.4f, 0),
            OcrLine("second line", 0.1f, 0.5f, 0.3f, 0.6f, 0),
        )
        val encoded = OcrLinesCodec.encode(lines)!!
        assertEquals("a record must never span rows", 2, encoded.split('\n').size)
        val back = OcrLinesCodec.decode(encoded)
        assertEquals(2, back.size)
        assertEquals(nasty, back[0].text)
        assertEquals("second line", back[1].text)
    }

    @Test
    fun anEmptyOrMissingColumnIsAnEmptyList() {
        assertNull(OcrLinesCodec.encode(emptyList()))
        assertTrue(OcrLinesCodec.decode(null).isEmpty())
        assertTrue(OcrLinesCodec.decode("").isEmpty())
    }

    @Test
    fun aBrokenRecordIsSkippedInsteadOfCrashingThePage() {
        val encoded = "good line\t0.1\t0.2\t0.3\t0.4\t0\nthis one is broken\t0.1\n\ttab\tstarts\n"
        val back = OcrLinesCodec.decode(encoded)
        assertEquals(1, back.size)
        assertEquals("good line", back[0].text)
    }

    @Test
    fun boxesAreKeptInsideThePage() {
        val back = OcrLinesCodec.decode("line\t-0.5\t0.2\t1.7\t2.0\t0")
        assertEquals(1, back.size)
        assertEquals(0f, back[0].left, 0.0001f)
        assertEquals(1f, back[0].right, 0.0001f)
        assertEquals(1f, back[0].bottom, 0.0001f)
    }

    @Test
    fun aSidewaysLineKnowsItIsSideways() {
        val vertical = OcrLine("CHEMISTRY", 0.11f, 0.09f, 0.24f, 0.43f, 90)
        assertTrue(vertical.isSideways)
        assertEquals(0.34f, vertical.uprightWidth, 0.0001f)
        assertEquals(0.13f, vertical.uprightHeight, 0.0001f)
        assertTrue(!OcrLine("x", 0f, 0f, 1f, 1f, 0).isSideways)
    }
}
