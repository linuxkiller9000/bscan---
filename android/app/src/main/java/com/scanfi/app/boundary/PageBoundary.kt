package com.scanfi.app.boundary

import com.scanfi.app.processing.CropReason
import com.scanfi.app.processing.Quad

/**
 * Where a boundary came from.
 *
 * The UI says which one it used, because a model's answer and a brightness threshold's answer are not the same
 * kind of claim, and the person holding the phone deserves to know which one they are looking at.
 */
enum class BoundarySource { MODEL, LOCAL }

/**
 * One page outline the app is willing to act on.
 *
 * [confidence] is the source's own certainty, 0..1. It is never calibrated and it is never shown as a
 * percentage; it exists only to be compared against thresholds inside the app.
 */
data class PageBoundary(
    val quad: Quad,
    val source: BoundarySource,
    val confidence: Float,
)

/**
 * What a boundary provider can say.
 *
 * [Unsure] is a first-class answer, not a failure. A confident wrong crop cuts through text and the person has
 * to notice and redo it; an honest "I cannot see the page" costs one retake. The whole product leans on this.
 */
sealed interface BoundaryResult {
    data class Found(val pages: List<PageBoundary>) : BoundaryResult

    data class Unsure(val reason: CropReason, val source: BoundarySource) : BoundaryResult

    /** The provider cannot run at all here: no model installed, no runtime, or a model whose output did not fit. */
    data object Unavailable : BoundaryResult
}
