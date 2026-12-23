package com.scanfi.app.core

import com.scanfi.app.core.model.SameLayout
import com.scanfi.app.ocr.OcrLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A line goes back where it was on the scan, at the size it was, without stretching the page. */
class SameLayoutTest {

    @Test
    fun aLineKeepsItsPlaceOnTheSameAspectPage() {
        // A4-ish text area, a page with the same aspect: boxes map straight onto the area.
        val area = 500f to 707f
        val line = OcrLine("Chapter 5", 0.10f, 0.20f, 0.50f, 0.23f, 0)
        val placed = SameLayout.place(listOf(line), area.first, area.second, 500f / 707f, 48f).single()
        assertEquals(0.10f * 500f, placed.x, 0.6f)
        assertEquals(0.20f * 707f, placed.y, 0.6f)
        assertEquals(0.40f * 500f, placed.width, 0.6f)
        assertEquals(0.03f * 707f, placed.height, 0.6f)
    }

    @Test
    fun aTallerScanIsFittedNotStretched() {
        // A portrait scan on a wider page: the rectangle shrinks and is centred, so nothing is squashed.
        val placed = SameLayout.place(
            listOf(OcrLine("x", 0f, 0f, 1f, 1f, 0)),
            areaWidth = 600f, areaHeight = 600f, pageAspect = 0.5f, maxTextSize = 48f,
        ).single()
        assertEquals(300f, placed.width, 0.5f)   // 600 tall at aspect 0.5 is 300 wide
        assertEquals(600f, placed.height, 0.5f)
        assertEquals(150f, placed.x, 0.5f)       // centred horizontally
        assertEquals(0f, placed.y, 0.5f)
    }

    @Test
    fun textSizeFollowsTheBoxHeight() {
        val small = SameLayout.place(listOf(OcrLine("caption", 0f, 0f, 0.3f, 0.01f, 0)), 500f, 700f, 500f / 700f, 48f).single()
        val big = SameLayout.place(listOf(OcrLine("TITLE", 0f, 0f, 0.9f, 0.08f, 0)), 500f, 700f, 500f / 700f, 48f).single()
        assertTrue("a caption must stay small", small.textSize < 8f)
        assertTrue("a title must be much bigger", big.textSize > small.textSize * 3)
        assertTrue("and never past the cap", big.textSize <= 48f)
    }

    @Test
    fun aSidewaysLineIsSizedByItsWidthAndStaysTurned() {
        val vertical = OcrLine("CHEMISTRY", 0.10f, 0.10f, 0.18f, 0.55f, 90)
        val placed = SameLayout.place(listOf(vertical), 500f, 700f, 500f / 700f, 48f).single()
        assertEquals(90, placed.rotationDegrees)
        // Turned text: its height on the page is what the font has to fit inside.
        assertEquals(0.08f * 500f * 0.78f, placed.textSize, 0.5f)
    }

    @Test
    fun nothingToPlaceIsNotACrash() {
        assertTrue(SameLayout.place(emptyList(), 500f, 700f, 0.7f, 48f).isEmpty())
        assertTrue(SameLayout.place(listOf(OcrLine("x", 0f, 0f, 1f, 1f, 0)), 0f, 700f, 0.7f, 48f).isEmpty())
    }
}
