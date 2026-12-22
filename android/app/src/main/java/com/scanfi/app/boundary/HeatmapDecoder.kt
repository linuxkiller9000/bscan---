package com.scanfi.app.boundary

import com.scanfi.app.processing.CropReason
import com.scanfi.app.processing.Quad

/**
 * Turns the corner model's four heatmaps into a page, or into an honest refusal.
 *
 * Split out of the ONNX wrapper so the part that decides can be tested without a device or a 4.8 MB binary: the
 * rules here are the ones that keep a confident wrong crop off the screen.
 *
 * Shapes: four square planes, one per corner, in TL, TR, BR, BL order, values 0..1.
 */
object HeatmapDecoder {

    /** Below this a heatmap cell is background. The vendor ships 0.3; measured on his photos, 0.3 drops two good
     *  pages, so 0.1 is the floor and the geometry below does the real rejecting. */
    const val THRESHOLD = 0.1f

    fun decode(heatmaps: FloatArray, threshold: Float = THRESHOLD): BoundaryResult {
        // 4 planes of square heatmaps; anything else is a model this build does not understand.
        if (heatmaps.size % 4 != 0) return BoundaryResult.Unavailable
        val cells = heatmaps.size / 4
        val side = kotlin.math.sqrt(cells.toFloat()).toInt()
        if (side <= 0 || side * side != cells) return BoundaryResult.Unavailable

        val corners = FloatArray(8)
        var lowestPeak = 1f
        for (ch in 0 until 4) {
            val base = ch * cells
            var peak = 0f
            var any = false
            val mask = BooleanArray(cells)
            for (i in 0 until cells) {
                val v = heatmaps[base + i]
                if (v > peak) peak = v
                if (v >= threshold) { mask[i] = true; any = true }
            }
            // No corner at all for this channel: the model cannot see the whole page. Honest refusal.
            if (!any) return BoundaryResult.Unsure(CropReason.FIT_THE_PAGE, BoundarySource.MODEL)
            val centroid = largestComponentCentroid(mask, side)
                ?: return BoundaryResult.Unsure(CropReason.FIT_THE_PAGE, BoundarySource.MODEL)
            corners[ch * 2] = centroid.first / side
            corners[ch * 2 + 1] = centroid.second / side
            if (peak < lowestPeak) lowestPeak = peak
        }

        val quad = Quad(corners)
        if (!quad.isValid()) return BoundaryResult.Unsure(CropReason.FIT_THE_PAGE, BoundarySource.MODEL)
        // Distinct, non-collapsed corners. Two channels landing on the same place is how the model fails on a page
        // it cannot see whole, and a triangle drawn as a page is exactly the confident wrong crop we refuse.
        val sides = FloatArray(4) { i ->
            val j = (i + 1) % 4
            kotlin.math.hypot(quad.x(j) - quad.x(i), quad.y(j) - quad.y(i))
        }
        val longest = sides.max()
        if (longest <= 0f || sides.min() / longest < 0.10f) {
            return BoundaryResult.Unsure(CropReason.FIT_THE_PAGE, BoundarySource.MODEL)
        }
        val area = quad.area()
        if (area < 0.02f || area > 0.98f) return BoundaryResult.Unsure(CropReason.FIT_THE_PAGE, BoundarySource.MODEL)

        return BoundaryResult.Found(listOf(PageBoundary(quad, BoundarySource.MODEL, lowestPeak)))
    }

    /** Centroid of the largest 4-connected region, in heatmap cells. */
    private fun largestComponentCentroid(mask: BooleanArray, side: Int): Pair<Float, Float>? {
        val seen = BooleanArray(mask.size)
        val stack = IntArray(mask.size)
        var bestSize = 0
        var bestSumX = 0L
        var bestSumY = 0L
        for (start in mask.indices) {
            if (!mask[start] || seen[start]) continue
            var top = 0
            stack[top++] = start
            seen[start] = true
            var size = 0
            var sumX = 0L
            var sumY = 0L
            while (top > 0) {
                val p = stack[--top]
                val x = p % side
                val y = p / side
                size++
                sumX += x
                sumY += y
                if (x > 0) { val n = p - 1; if (mask[n] && !seen[n]) { seen[n] = true; stack[top++] = n } }
                if (x < side - 1) { val n = p + 1; if (mask[n] && !seen[n]) { seen[n] = true; stack[top++] = n } }
                if (y > 0) { val n = p - side; if (mask[n] && !seen[n]) { seen[n] = true; stack[top++] = n } }
                if (y < side - 1) { val n = p + side; if (mask[n] && !seen[n]) { seen[n] = true; stack[top++] = n } }
            }
            if (size > bestSize) { bestSize = size; bestSumX = sumX; bestSumY = sumY }
        }
        if (bestSize == 0) return null
        return (bestSumX.toFloat() / bestSize) to (bestSumY.toFloat() / bestSize)
    }

}
