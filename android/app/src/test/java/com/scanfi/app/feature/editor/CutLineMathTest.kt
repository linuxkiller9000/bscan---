package com.scanfi.app.feature.editor

import com.scanfi.app.processing.Quad
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The line on the preview has to be the cut that is actually made, in screen coordinates.
 *
 * A vertical line at a percentage is not that cut: the split takes the point a fraction along the top edge and the
 * point the same fraction along the bottom edge, and on a page photographed at an angle those points are not above
 * one another. These tests compare the drawn segment with the corners the split produces, through the same
 * letterboxing the image gets.
 */
class CutLineMathTest {

    private fun drawnRect(boxWidth: Float, boxHeight: Float, w: Int, h: Int): FloatArray {
        val scale = minOf(boxWidth / w, boxHeight / h)
        val drawnW = w * scale
        val drawnH = h * scale
        return floatArrayOf((boxWidth - drawnW) / 2f, (boxHeight - drawnH) / 2f, drawnW, drawnH)
    }

    @Test
    fun aFullPageCutsWithAVerticalLine() {
        val seg = cutSegment(900f, 400f, 300, 400, Quad.FULL, 0.78f)
        assertEquals("the cut should be vertical on a square-on page", seg[0], seg[2], 0.0005f)
        val rect = drawnRect(900f, 400f, 300, 400)
        assertEquals(rect[0] + rect[2] * 0.78f, seg[0], 0.0005f)
    }

    @Test
    fun aSkewedCropCutsOnASlantedSegmentAndTheEndsMatchTheCrop() {
        // The page is photographed at an angle, so the top edge is shorter and shifted from the bottom one.
        val crop = Quad(floatArrayOf(0.18f, 0.09f, 0.82f, 0.13f, 0.90f, 0.88f, 0.10f, 0.85f))
        val cut = 0.78f
        val seg = cutSegment(600f, 800f, 480, 640, crop, cut)
        val rect = drawnRect(600f, 800f, 480, 640)
        val (leftHalf, _) = crop.splitVertically(cut)
        // The drawn start is the split's top corner, in screen coordinates; the drawn end is its bottom corner.
        assertEquals(rect[0] + rect[2] * leftHalf.x(1), seg[0], 0.0005f)
        assertEquals(rect[1] + rect[3] * leftHalf.y(1), seg[1], 0.0005f)
        assertEquals(rect[0] + rect[2] * leftHalf.x(2), seg[2], 0.0005f)
        assertEquals(rect[1] + rect[3] * leftHalf.y(2), seg[3], 0.0005f)
        // And it really is slanted, which is the whole point.
        assertTrue("the segment should not be vertical on a skewed crop", kotlin.math.abs(seg[0] - seg[2]) > 2f)
    }

    @Test
    fun theSegmentFollowsTheSliderAndStaysInsideTheDrawnPage() {
        val crop = Quad(floatArrayOf(0.12f, 0.07f, 0.88f, 0.10f, 0.91f, 0.92f, 0.09f, 0.90f))
        val rect = drawnRect(500f, 700f, 400, 600)
        for (cut in listOf(0.15f, 0.3f, 0.5f, 0.78f, 0.85f)) {
            val seg = cutSegment(500f, 700f, 400, 600, crop, cut)
            for (i in listOf(0, 2)) {
                assertTrue("the cut left the page at $cut", seg[i] >= rect[0] - 0.5f && seg[i] <= rect[0] + rect[2] + 0.5f)
            }
            for (i in listOf(1, 3)) {
                assertTrue("the cut left the page at $cut", seg[i] >= rect[1] - 0.5f && seg[i] <= rect[1] + rect[3] + 0.5f)
            }
        }
    }
}
