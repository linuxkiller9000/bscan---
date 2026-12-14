package com.bscan.app.processing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Cutting an open book into two pages: the cut is down the middle and both halves are usable crops. */
class QuadSplitTest {

    @Test
    fun theCutRunsFromTheTopMiddleToTheBottomMiddle() {
        val page = Quad(floatArrayOf(0.1f, 0.1f, 0.9f, 0.1f, 0.9f, 0.9f, 0.1f, 0.9f))
        val (left, right) = page.splitVertically()
        assertEquals(0.1f, left.x(0), 0.0001f)   // top left stays
        assertEquals(0.5f, left.x(1), 0.0001f)   // top edge cut at the middle
        assertEquals(0.5f, right.x(0), 0.0001f)
        assertEquals(0.9f, right.x(1), 0.0001f)
        assertEquals(0.5f, left.x(2), 0.0001f)   // bottom edge cut at the middle too
        assertEquals(0.1f, left.x(3), 0.0001f)   // bottom left stays
        assertEquals(0.5f, right.x(3), 0.0001f)
    }

    @Test
    fun bothHalvesAreValidCropsAndKeepTheirShareOfThePage() {
        val page = Quad(floatArrayOf(0.05f, 0.08f, 0.95f, 0.12f, 0.93f, 0.9f, 0.07f, 0.88f))
        val (left, right) = page.splitVertically()
        assertTrue(left.isValid())
        assertTrue(right.isValid())
        assertEquals(page.area(), left.area() + right.area(), 0.005f)
    }

    @Test
    fun aPageAlreadyCroppedToItsLeftHalfCutsAgainWithoutBreaking() {
        // Splitting twice must not produce an inverted quad: the halves stay ordered TL, TR, BR, BL.
        val page = Quad(floatArrayOf(0.2f, 0.2f, 0.6f, 0.2f, 0.6f, 0.8f, 0.2f, 0.8f))
        val (left, right) = page.splitVertically()
        assertTrue(left.x(0) < left.x(1))
        assertTrue(right.x(0) < right.x(1))
        assertTrue(left.y(0) < left.y(3))
        assertTrue(right.y(1) < right.y(2))
    }

    @Test
    fun aTiltedPhotoIsCutAlongItsOwnMiddle() {
        val tilted = Quad(floatArrayOf(0.2f, 0.1f, 0.85f, 0.2f, 0.8f, 0.9f, 0.15f, 0.85f))
        val (left, right) = tilted.splitVertically()
        // The cut follows the photo's own edges, so the mid points sit between the corners.
        assertEquals((tilted.x(0) + tilted.x(1)) / 2f, left.x(1), 0.0001f)
        assertEquals((tilted.y(0) + tilted.y(1)) / 2f, left.y(1), 0.0001f)
        assertTrue(left.area() > 0.2f && right.area() > 0.2f)
    }
}
