package com.bscan.app.feature.editor

import com.bscan.app.processing.Quad
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The line on the preview and the cut that is actually made have to agree, including when the page is letterboxed
 * inside the preview box or the crop is not the full frame. The first version drew the line at a fraction of the
 * box, which put it in the margin beside the page.
 */
class CutLineMathTest {

    private fun fractionOf(x: Float, boxWidth: Float, boxHeight: Float, w: Int, h: Int): Float {
        val scale = minOf(boxWidth / w, boxHeight / h)
        val drawn = w * scale
        val left = (boxWidth - drawn) / 2f
        return (x - left) / drawn
    }

    @Test
    fun theLineSitsOnTheDrawnPageWhenItIsLetterboxed() {
        // A tall photo in a wide box: the page is centred with margins on both sides.
        val x = cutLineX(boxWidth = 900f, boxHeight = 400f, imageWidth = 300, imageHeight = 400, cutAt = 0.78f)
        assertEquals(0.78f, fractionOf(x, 900f, 400f, 300, 400), 0.0005f)
    }

    @Test
    fun theLineFollowsTheSliderAcrossItsWholeRange() {
        for (cut in listOf(0.15f, 0.3f, 0.5f, 0.78f, 0.85f)) {
            val x = cutLineX(600f, 600f, 480, 640, cut)
            assertEquals(cut, fractionOf(x, 600f, 600f, 480, 640), 0.0005f)
        }
    }

    @Test
    fun theLineAndTheSplitAgreeOnASkewedPage() {
        // A page photographed at an angle, cropped to something that is not the full frame.
        val crop = Quad(floatArrayOf(0.18f, 0.09f, 0.82f, 0.13f, 0.90f, 0.88f, 0.10f, 0.85f))
        val cut = 0.78f
        val (left, right) = crop.splitVertically(cut)
        // The cut point on each edge is the same fraction along that edge as the line's fraction across the preview.
        val topFraction = (left.x(1) - crop.x(0)) / (crop.x(1) - crop.x(0))
        val bottomFraction = (left.x(2) - crop.x(3)) / (crop.x(2) - crop.x(3))
        assertEquals(cut, topFraction, 0.0005f)
        assertEquals(cut, bottomFraction, 0.0005f)
        // And both halves start exactly where the other ends, so no column of the page is lost or doubled.
        assertEquals(left.x(1), right.x(0), 0.00001f)
        assertEquals(left.x(2), right.x(3), 0.00001f)
    }
}
