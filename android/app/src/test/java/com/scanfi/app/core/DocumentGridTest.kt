package com.scanfi.app.core

import com.scanfi.app.core.model.DocumentGrid
import com.scanfi.app.core.model.DocumentStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ruled and grid templates are one grid: rule i is the bottom of text line i, and the pitch between
 * rules is the line height for the current text size and spacing. Both the screen preview and the PDF
 * export call these functions, so this test is what stops the two from drifting apart again.
 */
class DocumentGridTest {

    @Test
    fun pitchIsTheLineHeightForEverySizeAndSpacing() {
        var size = DocumentStyle.MIN_FONT
        while (size <= DocumentStyle.MAX_FONT) {
            var spacing = DocumentStyle.MIN_SPACING
            while (spacing <= DocumentStyle.MAX_SPACING + 0.001f) {
                val step = DocumentGrid.lineStep(size, spacing)
                assertEquals("size $size spacing $spacing", size * spacing, step, 0.0001f)
                // Two lines laid out on that pitch are one line height apart.
                val bottoms = intArrayOf(0, Math.round(step), Math.round(2 * step))
                val rules = DocumentGrid.rulePositions(bottoms, step, 2000f)
                // The bottoms are whole pixels, so a sub-pixel pitch can only be matched to within one pixel.
                assertEquals(step, rules[1] - rules[0], 1.0f)
                assertEquals(step, rules[2] - rules[1], 1.0f)
                spacing += 0.1f
            }
            size += 1f
        }
    }

    @Test
    fun everyTextLineHasItsRuleDirectlyUnderIt() {
        // Bottoms as a real layout would report them: three lines, then an empty line, then two more.
        val step = 28.8f
        val bottoms = intArrayOf(29, 58, 86, 115, 144, 173)
        val rules = DocumentGrid.rulePositions(bottoms, step, 300f)
        for (i in bottoms.indices) {
            assertEquals("line $i must sit on rule $i", bottoms[i].toFloat(), rules[i], 0.01f)
        }
    }

    @Test
    fun rulesCarryOnPastTheLastLineAtTheSamePitch() {
        val step = 30f
        val bottoms = intArrayOf(30, 60, 90)
        val rules = DocumentGrid.rulePositions(bottoms, step, 200f)
        assertTrue("rules must fill the page", rules.last() > 170f)
        for (i in 1 until rules.size) {
            assertEquals("rule $i pitch", step, rules[i] - rules[i - 1], 0.01f)
        }
        for (y in rules) assertTrue("rule $y outside the page", y < 200f)
    }

    @Test
    fun anEmptyPageStillHasTheGrid() {
        val rules = DocumentGrid.rulePositions(IntArray(0), 24f, 100f)
        assertEquals(24f, rules[0], 0.01f)
        assertEquals(4, rules.size)
    }

    @Test
    fun aBrokenStepNeverProducesAnInfiniteLoop() {
        val rules = DocumentGrid.rulePositions(intArrayOf(10), 0f, 100f)
        assertTrue("a zero pitch must still terminate", rules.size <= 101)
        val negative = DocumentGrid.rulePositions(intArrayOf(10), -5f, 100f)
        assertTrue(negative.size <= 101)
    }
}
