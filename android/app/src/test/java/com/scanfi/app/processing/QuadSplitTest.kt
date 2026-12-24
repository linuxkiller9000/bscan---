package com.scanfi.app.processing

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

    @Test
    fun theCutCanSitWhereTheGutterActuallyIs() {
        // His own photos put the gutter at about 78% of the page, not at the middle: a cut at the middle would
        // slice the target page in half and leave the facing page's edge in the right-hand half.
        val page = Quad(floatArrayOf(0.1f, 0.1f, 0.9f, 0.1f, 0.9f, 0.9f, 0.1f, 0.9f))
        val (left, right) = page.splitVertically(0.78f)
        assertEquals(0.724f, left.x(1), 0.001f)   // 0.1 + 0.8 * 0.78
        assertEquals(0.724f, right.x(0), 0.001f)
        assertEquals(0.724f, left.x(2), 0.001f)
        assertEquals(0.1f, left.x(0), 0.001f)
        assertEquals(0.9f, right.x(1), 0.001f)
        assertTrue(left.isValid())
        assertTrue(right.isValid())
        assertEquals(page.area(), left.area() + right.area(), 0.005f)
    }

    @Test
    fun aCutAtTheEdgeIsPulledBackSoNeitherHalfIsASliver() {
        val page = Quad.FULL
        val (left, right) = page.splitVertically(0f)
        assertEquals(0.05f, left.x(1), 0.001f)
        val (left2, right2) = page.splitVertically(1f)
        assertEquals(0.95f, left2.x(1), 0.001f)
        assertEquals(0.95f, right2.x(0), 0.001f)
    }

    @Test
    fun aSlantedPageIsCutAtTheSameFractionOnBothEdges() {
        // A photo taken at an angle: the top edge is shorter than the bottom one. The cut follows both edges at
        // the same fraction, so the two halves stay page-shaped instead of becoming wedges.
        val page = Quad(floatArrayOf(0.20f, 0.10f, 0.80f, 0.14f, 0.92f, 0.90f, 0.08f, 0.86f))
        val (left, right) = page.splitVertically(0.6f)
        val topFrac = (left.x(1) - page.x(0)) / (page.x(1) - page.x(0))
        val bottomFrac = (left.x(2) - page.x(3)) / (page.x(2) - page.x(3))
        assertEquals(0.6f, topFrac, 0.001f)
        assertEquals(0.6f, bottomFrac, 0.001f)
        assertTrue(left.isValid() && right.isValid())
    }
}
