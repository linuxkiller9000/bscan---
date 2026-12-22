package com.scanfi.app.core

import com.scanfi.app.core.model.SameLayoutAppend
import com.scanfi.app.core.model.SameLayout
import com.scanfi.app.core.model.SameLayoutSource
import com.scanfi.app.ocr.OcrLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Which words same layout is allowed to draw. The rule under test: a page he corrected in flow mode must
 * never show the pre-correction words, in either mode.
 */
class SameLayoutSourceTest {

    private val engineLines = listOf(
        OcrLine("Chapter 5", 0.1f, 0.2f, 0.5f, 0.24f, 0),
        OcrLine("Organic Chemistry", 0.1f, 0.3f, 0.7f, 0.35f, 0),
    )
    private val engineText = "Chapter 5\nOrganic Chemistry"

    @Test
    fun anUneditedPageDrawsItsBoxes() {
        val lines = SameLayoutSource.lines(engineLines, emptyList(), null, engineText)
        assertEquals(engineLines, lines)
    }

    @Test
    fun aPageCorrectedInFlowModeFallsBackToFlowText() {
        // He fixed "Chapter" to "Chapters" in flow mode: the boxes still say the old words.
        val corrected = "Chapters 5\nOrganic Chemistry"
        assertNull("stale boxes must never be drawn", SameLayoutSource.lines(engineLines, emptyList(), corrected, engineText))
        assertEquals(corrected, SameLayoutSource.flowText(corrected, engineText))
    }

    @Test
    fun aCorrectionThatMatchesTheEngineTextIsNotAConflict() {
        val same = engineText
        assertEquals(engineLines, SameLayoutSource.lines(engineLines, emptyList(), same, engineText))
    }

    @Test
    fun perLineCorrectionsWinAndKeepTheirBoxes() {
        val edited = listOf(engineLines[0].copy(text = "Chapters 5"), engineLines[1])
        val lines = SameLayoutSource.lines(engineLines, edited, "Chapters 5\nOrganic Chemistry", engineText)
        assertEquals(edited, lines)
        assertEquals(0.2f, lines!![0].top, 0.0001f)
    }

    @Test
    fun aPageWithNoBoxesHasNothingToPlace() {
        assertNull(SameLayoutSource.lines(emptyList(), emptyList(), null, "some text"))
        assertNull(SameLayoutSource.lines(emptyList(), emptyList(), "some text", "some text"))
    }

    @Test
    fun anAddedLineGoesBelowTheLastOneAndStaysOnThePage() {
        val added = SameLayoutAppend.line(engineLines, "a new line")
        assertTrue("below the last line", added.top > engineLines.last().bottom)
        assertTrue("inside the page", added.bottom <= 1f)
        assertEquals(engineLines.minOf { it.left }, added.left, 0.0001f)
        assertEquals(engineLines.maxOf { it.right }, added.right, 0.0001f)
        assertNotNull(added.text)
    }

    @Test
    fun addingALineToAnEmptyPageStillLandsOnThePage() {
        val added = SameLayoutAppend.line(emptyList(), "first line")
        assertTrue(added.top >= 0f && added.bottom <= 1f)
    }
}


class SameLayoutWidthTest {

    @Test
    fun `a line may only be as wide as what is left of the sheet`() {
        // His screenshot: a line whose box starts at a quarter of the sheet and whose text is far longer than
        // the box ran off the right edge. The limit is what is left, never a negative number.
        assertEquals(750f, SameLayout.lineWidthLimit(1000f, 250f), 0.01f)
        assertEquals(1f, SameLayout.lineWidthLimit(1000f, 1200f), 0.01f)
        assertEquals(1f, SameLayout.lineWidthLimit(1000f, 1000f), 0.01f)
    }

    @Test
    fun `placed lines are always inside the page`() {
        val lines = listOf(
            OcrLine("short", 0.05f, 0.10f, 0.30f, 0.13f, 0),
            OcrLine("a much longer line of text", 0.50f, 0.20f, 0.90f, 0.23f, 0),
        )
        val placed = SameLayout.place(lines, 400f, 560f, 1000f / 1414f, maxTextSize = 40f)

        placed.forEach { line ->
            val limit = SameLayout.lineWidthLimit(400f, line.x)
            assertTrue("line starts off the sheet", limit > 1f)
        }
    }
}
