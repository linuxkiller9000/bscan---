package com.scanfi.app.boundary

import com.scanfi.app.processing.Quad
import kotlin.math.hypot

/**
 * Is this quad one page, or an open book?
 *
 * The corner model was trained on single pages, so when two pages are in frame it happily outlines the whole
 * spread: one wide quad with the fold running down the middle. Cutting that at the fold does not rescue it,
 * because a page cut at the fold has no fourth edge, so the honest answer is to ask for one page.
 *
 * The tell is the quad's own shape, measured in pixels rather than normalised units so a portrait frame and a
 * landscape frame agree. Measured on 150 annotated frames: spreads sit at a median width/height of 1.43 and single
 * pages at 0.92, with single pages topping out at 1.14, so [SPREAD_RATIO] catches 97% of spreads with no false
 * alarms. One threshold, no second model, and nothing to train.
 *
 * A model that returns no quad at all is not this case: see [com.scanfi.app.processing.CropReason.FIT_THE_PAGE].
 */
object SpreadCheck {

    /** Width over height above which the outline is two pages rather than one. */
    const val SPREAD_RATIO = 1.15f

    /** Width/height of the quad in pixel space, using the top and left edges as the page's own axes. */
    fun ratio(quad: Quad, frameWidth: Int, frameHeight: Int): Float {
        fun len(a: Int, b: Int) = hypot(
            (quad.x(a) - quad.x(b)) * frameWidth,
            (quad.y(a) - quad.y(b)) * frameHeight,
        )
        val w = (len(0, 1) + len(3, 2)) / 2f
        val h = (len(0, 3) + len(1, 2)) / 2f
        if (h <= 0f) return Float.MAX_VALUE
        return w / h
    }

    fun isSpread(quad: Quad, frameWidth: Int, frameHeight: Int): Boolean =
        ratio(quad, frameWidth, frameHeight) >= SPREAD_RATIO
}
