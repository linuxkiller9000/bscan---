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

    /**
     * The closest two corners may be, as a fraction of the image diagonal.
     *
     * Measured on 100 held-out frames: real pages never came closer than 0.163 of the diagonal, and the collapse
     * case - two channels landing on the same corner - sits at 0.021. This threshold has roughly three times the
     * margin on both sides, which is why it is a measurement and not a judgement.
     */
    const val MIN_CORNER_SEPARATION = 0.05f

    /** Smallest page worth cropping, as a fraction of the frame. Real pages measured 0.09 to 0.16. */
    const val MIN_AREA = 0.02f

    /** A quad covering almost the whole frame is not a page edge, it is the model giving up. */
    const val MAX_AREA = 0.98f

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
        // Convex, ordered, non-degenerate.
        if (!quad.isValid()) return BoundaryResult.Unsure(CropReason.FIT_THE_PAGE, BoundarySource.MODEL)

        // Four corners that are actually four corners. Two channels landing on the same place is how this model
        // fails on a page it cannot see whole, and a triangle drawn as a page is the confident wrong crop we refuse.
        var closest = Float.MAX_VALUE
        for (i in 0 until 4) {
            for (j in i + 1 until 4) {
                val d = kotlin.math.hypot(quad.x(j) - quad.x(i), quad.y(j) - quad.y(i))
                if (d < closest) closest = d
            }
        }
        val diagonal = kotlin.math.hypot(1f, 1f)
        if (closest < MIN_CORNER_SEPARATION * diagonal) {
            return BoundaryResult.Unsure(CropReason.FIT_THE_PAGE, BoundarySource.MODEL)
        }

        // Big enough to be a page, small enough not to be the whole frame.
        val area = quad.area()
        if (area < MIN_AREA || area > MAX_AREA) {
            return BoundaryResult.Unsure(CropReason.FIT_THE_PAGE, BoundarySource.MODEL)
        }

        // The peak is reported, never gated on: a good page scored 0.11 and a photo of a phone screen scored 0.78,
        // so a peak floor would reject real pages while letting the false positive through.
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
