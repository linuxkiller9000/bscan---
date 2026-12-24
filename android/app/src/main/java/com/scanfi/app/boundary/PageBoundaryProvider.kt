package com.scanfi.app.boundary

/**
 * The one seam the scanner talks to when it asks "where is the page".
 *
 * Everything downstream (the live outline, the capture, the crop, the guidance line) works from [BoundaryResult]
 * and knows nothing about how the answer was produced. Swapping the on-device model, or dropping a hosted model
 * in later if he ever wants an account after all, is a new implementation of this interface and one line in
 * AppContainer; it is not a rewrite.
 *
 * Implementations are called from the camera's own analysis thread, one frame at a time, and must not block for
 * longer than a frame budget. [detect] is deliberately not suspend: a suspend call would have to be bridged back
 * with a blocking wait on that thread anyway, and this keeps the contract honest.
 */
interface PageBoundaryProvider {
    val source: BoundarySource

    /** False when the provider cannot run on this device, so the caller goes straight to the fallback. */
    val isAvailable: Boolean

    /**
     * [gray] is the upright luminance frame from [com.scanfi.app.processing.FrameLuma.downscaleUpright],
     * [width] x [height] pixels. Corners come back normalised 0..1 in that frame's coordinates.
     */
    fun detect(gray: ByteArray, width: Int, height: Int): BoundaryResult
}
