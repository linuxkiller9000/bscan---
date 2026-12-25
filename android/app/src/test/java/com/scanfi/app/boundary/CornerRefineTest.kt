package com.scanfi.app.boundary

import com.scanfi.app.processing.CropReason
import com.scanfi.app.processing.Quad
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The second look at the corners: what it crops, how it maps the answer back, and when it keeps its mouth shut.
 *
 * The point of the pass is that a corner error measured against the whole photograph shrinks when the model sees
 * only the page. These tests pin the geometry that makes that true, and the rule that a failed second look never
 * costs him the page the first look already found.
 */
class CornerRefineTest {

    private fun quadOf(l: Float, t: Float, r: Float, b: Float) = Quad(floatArrayOf(l, t, r, t, r, b, l, b))

    private fun found(q: Quad) = BoundaryResult.Found(listOf(PageBoundary(q, BoundarySource.MODEL, 0.9f)))

    @Test
    fun `the crop is fifteen percent larger than the first answer on every side`() {
        val crop = CornerRefine.expandedCrop(quadOf(0.2f, 0.2f, 0.8f, 0.8f))
        // The box is 0.6 wide; a fifteenth of it is 0.09 on each side, so 0.11 to 0.89.
        assertEquals(0.11f, crop.left, 1e-6f)
        assertEquals(0.11f, crop.top, 1e-6f)
        assertEquals(0.78f, crop.width, 1e-6f)
        assertEquals(0.78f, crop.height, 1e-6f)
    }

    @Test
    fun `the crop stops at the edge of the photograph instead of running off it`() {
        // A page against the top left corner: there is nothing to take from beyond the frame.
        val crop = CornerRefine.expandedCrop(quadOf(0f, 0f, 0.5f, 0.5f))
        assertEquals(0f, crop.left, 1e-6f)
        assertEquals(0f, crop.top, 1e-6f)
        assertEquals(0.575f, crop.width, 1e-6f)
        assertEquals(0.575f, crop.height, 1e-6f)
    }

    @Test
    fun `the whole first answer is inside the crop, so no corner it found can be cut off`() {
        val seed = Quad(floatArrayOf(0.31f, 0.12f, 0.88f, 0.2f, 0.84f, 0.91f, 0.27f, 0.85f))
        val crop = CornerRefine.expandedCrop(seed)
        for (i in 0 until 4) {
            assertTrue("corner $i x", seed.x(i) >= crop.left - 1e-6f && seed.x(i) <= crop.left + crop.width + 1e-6f)
            assertTrue("corner $i y", seed.y(i) >= crop.top - 1e-6f && seed.y(i) <= crop.top + crop.height + 1e-6f)
        }
    }

    @Test
    fun `a quad given in crop coordinates comes back in photograph coordinates`() {
        val crop = CornerRefine.Crop(left = 0.1f, top = 0.2f, width = 0.5f, height = 0.4f)
        // The crop's own frame, as a quad: the whole crop.
        val mapped = CornerRefine.mapBack(Quad.FULL, crop)
        assertEquals(0.1f, mapped.x(0), 1e-6f)
        assertEquals(0.2f, mapped.y(0), 1e-6f)
        assertEquals(0.6f, mapped.x(1), 1e-6f)
        assertEquals(0.6f, mapped.y(2), 1e-6f)
        assertEquals(0.1f, mapped.x(3), 1e-6f)
    }

    @Test
    fun `a second look that cannot see the page leaves the first answer standing`() {
        val seed = quadOf(0.2f, 0.2f, 0.8f, 0.8f)
        var looks = 0
        val refined = CornerRefine.refine(seed) {
            looks++
            BoundaryResult.Unsure(CropReason.FIT_THE_PAGE, BoundarySource.MODEL)
        }
        assertNull(refined)
        assertEquals(1, looks)
    }

    @Test
    fun `the second look is taken once, not twice`() {
        val seed = quadOf(0.2f, 0.2f, 0.8f, 0.8f)
        var looks = 0
        CornerRefine.refine(seed) {
            looks++
            found(quadOf(0.2f, 0.2f, 0.8f, 0.8f))
        }
        assertEquals(1, looks)
    }

    @Test
    fun `the second look turns a corner error measured against the photo into one measured against the page`() {
        // What the harness measured, in the small: the model's corner error is a fraction of whatever frame it is
        // given, so the same model on a crop of the page is wrong by less of the photograph.
        val truth = quadOf(0.25f, 0.25f, 0.75f, 0.75f)
        val error = 0.05f

        fun look(crop: CornerRefine.Crop): BoundaryResult {
            val inCrop = Quad(
                FloatArray(8) { i ->
                    if (i % 2 == 0) (truth.pts[i] - crop.left) / crop.width
                    else (truth.pts[i] - crop.top) / crop.height
                },
            )
            return found(Quad(FloatArray(8) { i -> inCrop.pts[i] + error }))
        }

        fun worstError(q: Quad): Float {
            var worst = 0f
            for (i in 0 until 4) {
                worst = maxOf(worst, kotlin.math.abs(q.x(i) - truth.x(i)), kotlin.math.abs(q.y(i) - truth.y(i)))
            }
            return worst
        }

        val firstPass = (look(CornerRefine.Crop(0f, 0f, 1f, 1f)) as BoundaryResult.Found).pages.single().quad
        val refined = CornerRefine.refine(firstPass) { crop -> look(crop) }!!
        val after = refined.pages.single().quad

        assertEquals(error, worstError(firstPass), 1e-6f)
        // The crop around a page this size is 0.65 of the photograph, so the same 5% error is 3.25% of the photo.
        assertEquals(0.65f * error, worstError(after), 1e-5f)
        assertTrue(worstError(after) < worstError(firstPass))
    }

    @Test
    fun `the refined answer keeps the confidence the second look had`() {
        val seed = quadOf(0.2f, 0.2f, 0.8f, 0.8f)
        val refined = CornerRefine.refine(seed) {
            BoundaryResult.Found(listOf(PageBoundary(Quad.FULL, BoundarySource.MODEL, 0.42f)))
        }!!
        assertEquals(0.42f, refined.pages.single().confidence, 1e-6f)
        assertEquals(BoundarySource.MODEL, refined.pages.single().source)
    }
}
