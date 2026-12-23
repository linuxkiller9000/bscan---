package com.scanfi.app.boundary

import com.scanfi.app.processing.CropReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The decoder's job: turn four heatmaps into a page, or refuse. Never turn a collapsed or missing corner into a
 * crop, because that is exactly how this model fails on a page it cannot see whole.
 */
class HeatmapDecoderTest {

    private val side = 32

    /** Four blobs at the given normalised centres, all with the same peak. */
    private fun heatmaps(corners: List<Pair<Float, Float>>, peak: Float = 0.8f): FloatArray {
        val out = FloatArray(4 * side * side)
        corners.forEachIndexed { ch, (nx, ny) ->
            val base = ch * side * side
            val cx = (nx * side).toInt().coerceIn(1, side - 2)
            val cy = (ny * side).toInt().coerceIn(1, side - 2)
            for (dy in -1..1) for (dx in -1..1) {
                out[base + (cy + dy) * side + (cx + dx)] = peak
            }
        }
        return out
    }

    private val pageCorners = listOf(
        0.2f to 0.2f,
        0.8f to 0.2f,
        0.8f to 0.8f,
        0.2f to 0.8f,
    )

    @Test
    fun `four clean corners become a page`() {
        val result = HeatmapDecoder.decode(heatmaps(pageCorners))
        assertTrue(result is BoundaryResult.Found)
        val page = (result as BoundaryResult.Found).pages.single()
        assertEquals(BoundarySource.MODEL, page.source)
        assertTrue(page.confidence > 0.7f)
        assertEquals(0.2f, page.quad.x(0), 0.06f)
    }

    @Test
    fun `a missing corner is fit-the-page, not a crop`() {
        val hm = heatmaps(pageCorners)
        val base = 2 * side * side
        for (i in 0 until side * side) hm[base + i] = 0f
        val result = HeatmapDecoder.decode(hm)
        assertEquals(CropReason.FIT_THE_PAGE, (result as BoundaryResult.Unsure).reason)
    }

    @Test
    fun `two corners collapsing together is fit-the-page`() {
        // Measured on his ordinary page photo: BR and BL both landed at the bottom-left, 3% apart.
        val collapsed = listOf(0.2f to 0.05f, 0.8f to 0.05f, 0.2f to 0.9f, 0.22f to 0.9f)
        val result = HeatmapDecoder.decode(heatmaps(collapsed))
        assertEquals(CropReason.FIT_THE_PAGE, (result as BoundaryResult.Unsure).reason)
    }

    @Test
    fun `a shape that is not four square planes is unavailable`() {
        assertEquals(BoundaryResult.Unavailable, HeatmapDecoder.decode(FloatArray(9)))
        assertEquals(BoundaryResult.Unavailable, HeatmapDecoder.decode(FloatArray(4 * 30)))
    }

    @Test
    fun `a wide spread is reported as a page and left to the spread tell`() {
        val spread = listOf(0.05f to 0.2f, 0.95f to 0.2f, 0.95f to 0.8f, 0.05f to 0.8f)
        val result = HeatmapDecoder.decode(heatmaps(spread))
        assertTrue(result is BoundaryResult.Found)
    }

    @Test
    fun `corners closer than a twentieth of the diagonal are refused`() {
        // 0.021 of the diagonal is the collapse case measured on a real photo; 0.05 is the gate.
        val almost = listOf(0.20f to 0.05f, 0.80f to 0.05f, 0.235f to 0.90f, 0.20f to 0.90f)
        assertEquals(CropReason.FIT_THE_PAGE, (HeatmapDecoder.decode(heatmaps(almost)) as BoundaryResult.Unsure).reason)
    }

    @Test
    fun `corners just past the gate are kept`() {
        val ok = listOf(0.20f to 0.05f, 0.80f to 0.05f, 0.30f to 0.90f, 0.20f to 0.90f)
        assertTrue(HeatmapDecoder.decode(heatmaps(ok)) is BoundaryResult.Found)
    }

    @Test
    fun `a sliver smaller than two percent of the frame is refused`() {
        val sliver = listOf(0.02f to 0.48f, 0.98f to 0.48f, 0.98f to 0.52f, 0.02f to 0.52f)
        assertEquals(CropReason.FIT_THE_PAGE, (HeatmapDecoder.decode(heatmaps(sliver)) as BoundaryResult.Unsure).reason)
    }

    @Test
    fun `a quiet but well formed page is kept, because the peak is not a confidence`() {
        val result = HeatmapDecoder.decode(heatmaps(pageCorners, peak = 0.11f))
        assertTrue(result is BoundaryResult.Found)
        assertEquals(0.11f, (result as BoundaryResult.Found).pages.single().confidence, 0.02f)
    }
}
