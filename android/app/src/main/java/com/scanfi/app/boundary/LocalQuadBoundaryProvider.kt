package com.scanfi.app.boundary

import com.scanfi.app.processing.CropGuidance
import com.scanfi.app.processing.CropReason
import com.scanfi.app.processing.QuadDetector

/**
 * The detector BScan already ships: brightness thresholds, a cleaned mask, the largest plausible region.
 *
 * It is fast, it needs no model, and it fails in ways we already know. It stays for two jobs: it is the
 * fallback whenever the model cannot run or is unsure, and it is the baseline the model has to beat on the same
 * photos before we let the model take over the camera.
 */
class LocalQuadBoundaryProvider : PageBoundaryProvider {

    override val source = BoundarySource.LOCAL

    override val isAvailable = true

    override fun detect(gray: ByteArray, width: Int, height: Int): BoundaryResult {
        val detection = QuadDetector.detectAll(gray, width, height)
        // A proposal is the detector guessing. The camera has always refused to draw those, and it still does:
        // showing a guess as if it were a measurement is how a person learns to distrust the outline.
        if (detection.pages.isEmpty() || detection.isProposal) {
            val reason = CropGuidance.reason(gray, width, height, detection) ?: CropReason.MOVE_CLOSER
            return BoundaryResult.Unsure(reason, source)
        }
        return BoundaryResult.Found(
            detection.pages.map { quad ->
                PageBoundary(
                    quad = quad,
                    source = source,
                    // Area is the only honest number the detector produces. A page filling a fifth of the frame
                    // is a weak detection even when the mask was clean, so it scores below a page filling half.
                    confidence = (quad.area() / 0.5f).coerceIn(0f, 1f),
                )
            },
        )
    }
}
