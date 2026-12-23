package com.scanfi.app.processing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The camera's one line of advice has to be the true reason. A wrong instruction is the same failure as a wrong crop,
 * one level up: telling someone to hold the phone flatter when the room is dark sends them the wrong way.
 */
class CropGuidanceTest {

    private fun gray(w: Int = 40, h: Int = 60, value: Int = 200) = ByteArray(w * h) { value.toByte() }

    private fun page(x0: Float, y0: Float, x1: Float, y1: Float) =
        Quad(floatArrayOf(x0, y0, x1, y0, x1, y1, x0, y1))

    private fun detection(vararg pages: Quad, proposal: Boolean = false) =
        QuadDetector.Detection(pages.toList(), isProposal = proposal)

    @Test
    fun aDarkFrameSaysLightBeforeAnythingElse() {
        // Too dark to separate the page from anything: nothing else can be judged, so light comes first.
        val reason = CropGuidance.reason(
            gray(value = 30), 40, 60, detection(page(0.1f, 0.1f, 0.9f, 0.9f), proposal = true),
        )
        assertEquals(CropReason.TOO_DARK, reason)
    }

    @Test
    fun theFrameProposalSaysThePageRunsOutOfFrame() {
        val reason = CropGuidance.reason(
            gray(), 40, 60,
            detection(page(0f, 0f, 1f, 1f), proposal = true),
        )
        assertEquals(CropReason.PAGE_OUT_OF_FRAME, reason)
    }

    @Test
    fun twoPagesSayKeepTheFacingPageOut() {
        val reason = CropGuidance.reason(
            gray(), 40, 60,
            detection(page(0.02f, 0.05f, 0.48f, 0.95f), page(0.52f, 0.05f, 0.98f, 0.95f), proposal = true),
        )
        assertEquals(CropReason.FACING_PAGE, reason)
    }

    @Test
    fun aSmallPageSaysMoveCloser() {
        val reason = CropGuidance.reason(
            gray(), 40, 60, detection(page(0.35f, 0.35f, 0.65f, 0.65f), proposal = true),
        )
        assertEquals(CropReason.MOVE_CLOSER, reason)
    }

    @Test
    fun aSkewedPageSaysHoldFlatter() {
        // A page seen at an angle: the corners are far from a rectangle, so the diagonals do not bisect each other.
        val skewed = Quad(floatArrayOf(0.10f, 0.10f, 0.90f, 0.20f, 0.85f, 0.90f, 0.15f, 0.80f))
        val reason = CropGuidance.reason(gray(), 40, 60, detection(skewed, proposal = true))
        assertEquals(CropReason.HOLD_FLATTER, reason)
    }

    @Test
    fun aPageItIsSureOfSaysNothing() {
        assertNull(CropGuidance.reason(gray(), 40, 60, detection(page(0.05f, 0.05f, 0.95f, 0.95f))))
        // Even a skewed one: the detector found it, so it is not the moment to start giving advice.
        val skewed = Quad(floatArrayOf(0.10f, 0.10f, 0.90f, 0.20f, 0.85f, 0.90f, 0.15f, 0.80f))
        assertNull(CropGuidance.reason(gray(), 40, 60, detection(skewed)))
    }

    @Test
    fun noPageAtAllSaysNothingRatherThanGuessing() {
        assertNull(CropGuidance.reason(gray(), 40, 60, detection(proposal = true)))
    }
}
