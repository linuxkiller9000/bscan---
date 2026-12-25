package com.scanfi.app.boundary

import com.scanfi.app.processing.Quad

/**
 * One second look at the corners, on the captured photo only.
 *
 * The first pass runs the boundary model on the whole photograph shrunk to 256 px, so the page is one region of a
 * frame that also holds the desk, the floor and whatever else was in shot. Measured by the readability harness on 40
 * controlled shots and 24 deliberately hard ones, that first answer is 28.7 px out on average, and on the hard set
 * 52.5 px with a 358 px worst case - worst of all when the page runs out of frame, where it is 147.6 px. A second run
 * of the same model on a crop of the photo, taken around the first answer and 15% larger than it, brings those to
 * 25.5 / 32.8 / 39.8 px, and the same eight corpus pages go from a worst shot of 78.7% character error to 6.0%.
 *
 * Why one pass and not two: a third run measured 26.7 px against this one's 25.5, which is inside the noise, and each
 * extra pass can drift a corner that was already right.
 *
 * Why only on a capture: this doubles the cost of a detection, roughly +0.4-1.0 s on a 665. Once per photograph is
 * worth it; once per camera frame is not, so the live outline still runs the single pass it always ran.
 *
 * What is deliberately absent: any check on the shape of the answer. A gate that refuses quads whose opposite sides
 * disagree was measured across 79 quads and does not separate them - at 8% it refuses 10 quads, 8 of them good, and
 * still misses 3 bad ones. After this second pass only 2 bad quads are left and they look like good ones, so a gate
 * would cost him pages he could have read, and he cannot tell which refusal was real.
 */
object CornerRefine {

    /**
     * How much larger than the first answer the second look's crop is, on each side, as a fraction of the page.
     *
     * 15% a side leaves room for the first answer's own error - the worst case measured on a page that ran out of
     * frame was 147.6 px on a 3000 px edge, about 5% - while still letting the page fill most of the frame the model
     * sees, which is the whole point of the pass.
     */
    const val MARGIN = 0.15f

    /** A rectangle in the same normalised frame as the quad that seeded it: fractions of the whole photograph. */
    data class Crop(val left: Float, val top: Float, val width: Float, val height: Float)

    /** The box around [seed], grown by [margin] of its own size on every side, kept inside the photograph. */
    fun expandedCrop(seed: Quad, margin: Float = MARGIN): Crop {
        var minX = seed.x(0); var maxX = minX
        var minY = seed.y(0); var maxY = minY
        for (i in 1 until 4) {
            minX = minOf(minX, seed.x(i)); maxX = maxOf(maxX, seed.x(i))
            minY = minOf(minY, seed.y(i)); maxY = maxOf(maxY, seed.y(i))
        }
        val padX = (maxX - minX) * margin
        val padY = (maxY - minY) * margin
        val left = (minX - padX).coerceIn(0f, 1f)
        val top = (minY - padY).coerceIn(0f, 1f)
        val right = (maxX + padX).coerceIn(0f, 1f)
        val bottom = (maxY + padY).coerceIn(0f, 1f)
        return Crop(left, top, right - left, bottom - top)
    }

    /**
     * A quad the model found inside [crop], said again in the whole photograph's coordinates.
     *
     * The crop is axis-aligned, so this is a scale and a shift per axis, and the model's own geometry rules carry
     * over unchanged: a convex, correctly ordered quad inside the crop is convex and correctly ordered here.
     */
    fun mapBack(refined: Quad, crop: Crop): Quad = Quad(
        FloatArray(8) { i ->
            if (i % 2 == 0) crop.left + refined.pts[i] * crop.width
            else crop.top + refined.pts[i] * crop.height
        },
    )

    /**
     * Runs [detect] once on the expanded crop and returns the refined answer, or null to keep the first one.
     *
     * Null is the honest answer when the second look cannot see the page or the crop has no area: the first pass did
     * find a page, and throwing it away for a second opinion that failed would refuse a page the app could read.
     */
    fun refine(seed: Quad, margin: Float = MARGIN, detect: (Crop) -> BoundaryResult): BoundaryResult.Found? {
        val crop = expandedCrop(seed, margin)
        if (crop.width <= 0f || crop.height <= 0f) return null
        val second = detect(crop)
        if (second !is BoundaryResult.Found) return null
        val page = second.pages.firstOrNull() ?: return null
        return BoundaryResult.Found(listOf(page.copy(quad = mapBack(page.quad, crop))))
    }
}
