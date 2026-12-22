package com.scanfi.app.processing

/**
 * Why the app is not sure about this shot, in words he can act on.
 *
 * The rule this serves: a bad photo must not fail silently or cut wrong. When the detector cannot decide, the camera
 * says what to change, in one short line, and he retakes. Every reason here comes from a signal the detector already
 * computes, and it has to be the true reason - telling someone to hold the phone flatter when the room is dark is the
 * same failure as a wrong crop, one level up.
 */
enum class CropReason {
    /** Too little light to separate the page from anything. Nothing else can be judged until this is fixed. */
    TOO_DARK,

    /** The page runs past the edge of the picture, so there are no corners to find. */
    PAGE_OUT_OF_FRAME,

    /** Two pages side by side: the facing page is in the frame and will end up inside the crop. */
    FACING_PAGE,

    /**
     * The model found no page at all. Measured on his own photo of a complete page with its facing page beside
     * it, the corner model returned nothing rather than a wide quad, so there is no shape to measure and no
     * ratio to threshold. That is a different state from a spread and it gets a different line: fit one page.
     */
    FIT_THE_PAGE,

    /** A page was found, but it is small in the frame - the text will be tiny. */
    MOVE_CLOSER,

    /** A page was found, but its corners are far from a rectangle: the phone is not parallel to it. */
    HOLD_FLATTER,
}

object CropGuidance {

    /** A page has to cover at least this much of the frame before its text is worth reading at a distance. */
    private const val TOO_SMALL_AREA = 0.35f

    /** Below this median brightness the page and the background stop separating, measured on his own photos. */
    private const val TOO_DARK_MEDIAN = 60

    /** How far from square a page can look before it is worth mentioning: a cosine of 0.15 is about 9 degrees. */
    private const val SKEW_TOLERANCE = 0.15f

    /**
     * The one reason worth saying, or null when the shot is fine. Ordered by what has to be fixed first: light,
     * then framing, then distance, then angle - telling someone to move closer to a page that is not in frame is
     * useless.
     */
    fun reason(gray: ByteArray, w: Int, h: Int, detection: QuadDetector.Detection): CropReason? {
        if (w <= 0 || h <= 0 || gray.size != w * h) return null
        // Only when the detector is not sure. A page it found confidently needs no advice, and advice on a shot that
        // is already fine is the same noise as a wrong crop - it teaches him to ignore the line.
        if (!detection.isProposal) return null

        val histogram = IntArray(256)
        for (b in gray) histogram[b.toInt() and 0xFF]++
        var seen = 0
        var median = 128
        val half = gray.size / 2
        for (v in 0..255) {
            seen += histogram[v]
            if (seen >= half) { median = v; break }
        }
        if (median < TOO_DARK_MEDIAN) return CropReason.TOO_DARK

        // The detector's own last resort: it had to answer with the frame because the page runs past every edge.
        val frameOnly = detection.isProposal && detection.pages.size == 1 &&
            detection.pages[0].let { q ->
                q.x(0) <= 0.001f && q.y(0) <= 0.001f && q.x(1) >= 0.999f && q.y(1) <= 0.001f &&
                    q.x(2) >= 0.999f && q.y(2) >= 0.999f && q.x(3) <= 0.001f && q.y(3) >= 0.999f
            }
        if (frameOnly) return CropReason.PAGE_OUT_OF_FRAME

        if (detection.pages.size >= 2) return CropReason.FACING_PAGE

        val quad = detection.pages.firstOrNull() ?: return null
        val area = quad.area()
        if (area < TOO_SMALL_AREA) return CropReason.MOVE_CLOSER
        if (skew(quad, w, h) > SKEW_TOLERANCE) return CropReason.HOLD_FLATTER
        return null
    }

    /**
     * How far the quad's corners are from square, as the largest cosine of the four interior angles: zero is a
     * rectangle, and a page seen at an angle or turned in the hand gives a large value.
     */
    private fun skew(quad: Quad, w: Int, h: Int): Float {
        val xs = FloatArray(4) { quad.x(it) * w }
        val ys = FloatArray(4) { quad.y(it) * h }
        var worst = 0f
        for (i in 0 until 4) {
            val prev = (i + 3) % 4
            val next = (i + 1) % 4
            val ax = xs[prev] - xs[i]
            val ay = ys[prev] - ys[i]
            val bx = xs[next] - xs[i]
            val by = ys[next] - ys[i]
            val la = kotlin.math.hypot(ax, ay)
            val lb = kotlin.math.hypot(bx, by)
            if (la < 1e-3f || lb < 1e-3f) continue
            val cos = kotlin.math.abs((ax * bx + ay * by) / (la * lb))
            if (cos > worst) worst = cos
        }
        return worst
    }
}
