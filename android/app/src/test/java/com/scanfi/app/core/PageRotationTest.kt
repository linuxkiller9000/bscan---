package com.scanfi.app.core

import com.scanfi.app.core.model.PageRotation
import com.scanfi.app.ocr.OcrLine
import org.junit.Assert.assertEquals
import org.junit.Test

/** A line read on the turned page has to land back on the page he photographed, and be drawn turned. */
class PageRotationTest {

    @Test
    fun theTopOfATurnedPageComesBackOnTheRightEdge() {
        // Turned 90 clockwise, the original's top-left corner is the turned image's top-right.
        val (x, y) = PageRotation.back(1f, 0f, 90)
        assertEquals(0f, x, 0.0001f)
        assertEquals(0f, y, 0.0001f)
    }

    @Test
    fun forwardAndBackAreInverses() {
        for (deg in intArrayOf(90, 180, 270)) {
            val (fx, fy) = PageRotation.forward(0.2f, 0.7f, deg)
            val (bx, by) = PageRotation.back(fx, fy, deg)
            assertEquals(0.2f, bx, 0.0001f)
            assertEquals(0.7f, by, 0.0001f)
        }
    }

    @Test
    fun aWideLineOnTheTurnedPageBecomesATallLineOnTheOriginal() {
        // A line across the top third of the turned page.
        val turned = OcrLine("Which of the following", 0.10f, 0.20f, 0.60f, 0.24f, 0)
        val back = PageRotation.back(turned, 90)
        // On the original it is a tall box down the right-hand side, and it must be drawn turned.
        assertEquals(90, back.rotationDegrees)
        assertEquals(0.20f, back.left, 0.0001f)
        assertEquals(0.24f, back.right, 0.0001f)
        assertEquals(0.40f, back.top, 0.0001f)
        assertEquals(0.90f, back.bottom, 0.0001f)
        assertEquals("Which of the following", back.text)
    }

    @Test
    fun zeroDegreesChangesNothing() {
        val line = OcrLine("Chapter 5", 0.1f, 0.2f, 0.5f, 0.24f, 0)
        assertEquals(line, PageRotation.back(line, 0))
    }
}
