package com.scanfi.app.boundary

import com.scanfi.app.processing.CropReason
import com.scanfi.app.processing.Quad
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The router's job is not to be clever, it is to be honest: a weak answer must never reach the crop.
 */
class BoundaryRouterTest {

    private fun quad(inset: Float) = Quad(floatArrayOf(inset, inset, 1f - inset, inset, 1f - inset, 1f - inset, inset, 1f - inset))

    private class Fake(
        override val source: BoundarySource,
        override val isAvailable: Boolean,
        private val answer: BoundaryResult,
    ) : PageBoundaryProvider {
        var calls = 0
            private set

        override fun detect(gray: ByteArray, width: Int, height: Int): BoundaryResult {
            calls++
            return answer
        }
    }

    private val frame = ByteArray(16 * 16)

    @Test
    fun `model wins when it is sure`() {
        val model = Fake(BoundarySource.MODEL, true, BoundaryResult.Found(listOf(PageBoundary(quad(0.1f), BoundarySource.MODEL, 0.9f))))
        val local = Fake(BoundarySource.LOCAL, true, BoundaryResult.Found(listOf(PageBoundary(quad(0.2f), BoundarySource.LOCAL, 0.9f))))
        val result = BoundaryRouter(model, local).detect(frame, 16, 16) as BoundaryResult.Found
        assertEquals(BoundarySource.MODEL, result.pages.single().source)
        assertEquals(0, local.calls)
    }

    @Test
    fun `an unsure model falls back to the detector, and keeps its own reason when the detector is blind`() {
        val model = Fake(BoundarySource.MODEL, true, BoundaryResult.Unsure(CropReason.TOO_DARK, BoundarySource.MODEL))
        val blind = Fake(BoundarySource.LOCAL, true, BoundaryResult.Unsure(CropReason.MOVE_CLOSER, BoundarySource.LOCAL))
        val result = BoundaryRouter(model, blind).detect(frame, 16, 16)
        assertTrue(result is BoundaryResult.Unsure)
        assertEquals(CropReason.TOO_DARK, (result as BoundaryResult.Unsure).reason)
        assertEquals(1, blind.calls)
    }

    @Test
    fun `a low peak is not a reason to throw the model's answer away`() {
        // Measured: a good page scored 0.11 while a photograph of a phone screen scored 0.78, so the peak does not
        // separate good from bad. The router takes the answer and lets the decoder's geometry be the judge.
        val quiet = Fake(BoundarySource.MODEL, true, BoundaryResult.Found(listOf(PageBoundary(quad(0.1f), BoundarySource.MODEL, 0.11f))))
        val local = Fake(BoundarySource.LOCAL, true, BoundaryResult.Found(listOf(PageBoundary(quad(0.15f), BoundarySource.LOCAL, 0.8f))))
        val result = BoundaryRouter(quiet, local).detect(frame, 16, 16) as BoundaryResult.Found
        assertEquals(BoundarySource.MODEL, result.pages.single().source)
        assertEquals(0, local.calls)
    }

    @Test
    fun `no model installed means the detector answers and nothing else happens`() {
        val model = Fake(BoundarySource.MODEL, false, BoundaryResult.Unavailable)
        val local = Fake(BoundarySource.LOCAL, true, BoundaryResult.Found(listOf(PageBoundary(quad(0.1f), BoundarySource.LOCAL, 0.8f))))
        val router = BoundaryRouter(model, local)
        assertEquals(BoundaryRouter.Mode.LOCAL_ONLY, router.mode)
        assertTrue(router.detect(frame, 16, 16) is BoundaryResult.Found)
        assertEquals(0, model.calls)
    }

    @Test
    fun `both blind is an honest refusal, never a guess`() {
        val model = Fake(BoundarySource.MODEL, true, BoundaryResult.Unavailable)
        val local = Fake(BoundarySource.LOCAL, true, BoundaryResult.Unsure(CropReason.PAGE_OUT_OF_FRAME, BoundarySource.LOCAL))
        val result = BoundaryRouter(model, local).detect(frame, 16, 16)
        assertEquals(CropReason.PAGE_OUT_OF_FRAME, (result as BoundaryResult.Unsure).reason)
    }

    @Test
    fun `a spread is refused with the facing-page line instead of being cropped`() {
        // One wide quad covering both pages: exactly what a single-page corner model returns for an open book.
        val spread = Quad(floatArrayOf(0.02f, 0.2f, 0.98f, 0.2f, 0.98f, 0.8f, 0.02f, 0.8f))
        val model = Fake(BoundarySource.MODEL, true, BoundaryResult.Found(listOf(PageBoundary(spread, BoundarySource.MODEL, 0.95f))))
        val local = Fake(BoundarySource.LOCAL, true, BoundaryResult.Found(listOf(PageBoundary(quad(0.2f), BoundarySource.LOCAL, 0.9f))))
        val result = BoundaryRouter(model, local).detect(frame, 64, 64)
        assertEquals(CropReason.FACING_PAGE, (result as BoundaryResult.Unsure).reason)
    }
}
