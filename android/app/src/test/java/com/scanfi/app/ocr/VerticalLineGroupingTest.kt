package com.scanfi.app.ocr

import com.scanfi.app.ocr.paddle.LineGrouper
import com.scanfi.app.ocr.paddle.TextBox
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Turned text runs down the page, so the words of one line stack vertically. Reading each box alone split
 * a sideways line into fragments; grouping them is what makes a sideways page come back as lines.
 */
class VerticalLineGroupingTest {

    @Test
    fun wordsStackedDownOneLineComeBackTogether() {
        // One turned line: three words in the same horizontal band, stacked vertically.
        val line = listOf(
            TextBox(100f, 400f, 140f, 520f, 0.9f),
            TextBox(102f, 540f, 142f, 600f, 0.9f),
            TextBox(99f, 620f, 139f, 760f, 0.9f),
        )
        val groups = LineGrouper.groupVertical(line)
        assertEquals(1, groups.size)
        assertEquals(listOf(400f, 540f, 620f), groups[0].map { it.y0 })
    }

    @Test
    fun twoTurnedLinesStayApartAndReadLeftToRight() {
        val left = listOf(TextBox(100f, 100f, 140f, 300f, 0.9f), TextBox(101f, 320f, 141f, 500f, 0.9f))
        val right = listOf(TextBox(300f, 100f, 340f, 300f, 0.9f), TextBox(301f, 320f, 341f, 500f, 0.9f))
        val groups = LineGrouper.groupVertical(right + left)
        assertEquals(2, groups.size)
        assertEquals(100f, groups[0].first().x0, 0.001f)
        assertEquals(300f, groups[1].first().x0, 0.001f)
    }

    @Test
    fun noBoxesIsNoLines() {
        assertEquals(0, LineGrouper.groupVertical(emptyList()).size)
    }
}
