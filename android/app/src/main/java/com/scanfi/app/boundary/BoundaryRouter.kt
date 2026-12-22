package com.scanfi.app.boundary

import com.scanfi.app.processing.CropReason

/**
 * Decides which provider answers a frame, and refuses to let a weak answer become a crop.
 *
 * The order is fixed: the on-device model first when it is installed, the shipped detector second, and an
 * honest "I cannot see the page" when neither is sure. The router never invents a quad, never averages two
 * providers' corners into a shape neither of them proposed, and never retries into a provider that just said it
 * could not see: a retry loop on a scanner means the person keeps pointing the phone at a page that will never
 * be found.
 *
 * [modelConfidenceFloor] is the point below which the model's own answer is treated as a guess. It is a
 * deliberate single knob: the research verdict sets it from measured corner error on real photos, not from taste.
 */
class BoundaryRouter(
    private val model: PageBoundaryProvider?,
    private val local: PageBoundaryProvider = LocalQuadBoundaryProvider(),
    private val modelConfidenceFloor: Float = 0.6f,
) {

    enum class Mode { MODEL, LOCAL_FALLBACK, LOCAL_ONLY }

    val mode: Mode
        get() = when {
            model?.isAvailable == true -> Mode.MODEL
            else -> Mode.LOCAL_ONLY
        }

    /** What the camera should say about itself, in one word. Never claims more than it is doing. */
    fun statusLine(): Mode = mode

    fun detect(gray: ByteArray, width: Int, height: Int): BoundaryResult {
        val m = model
        if (m != null && m.isAvailable) {
            when (val fromModel = m.detect(gray, width, height)) {
                is BoundaryResult.Found -> {
                    val strong = fromModel.pages.filter { it.confidence >= modelConfidenceFloor }
                    // A corner model trained on single pages outlines an open book as one wide quad. That is not
                    // a page, and cutting it at the fold would leave a page with no fourth edge, so it is refused
                    // here with the reason that tells the person what to do about it.
                    val onePage = strong.filterNot { SpreadCheck.isSpread(it.quad, width, height) }
                    if (onePage.size != strong.size) {
                        return BoundaryResult.Unsure(CropReason.FACING_PAGE, BoundarySource.MODEL)
                    }
                    if (onePage.isNotEmpty()) return BoundaryResult.Found(onePage)
                    // The model produced corners it does not believe. Fall through to the detector rather than
                    // shipping a confident-looking crop nobody stands behind.
                }
                is BoundaryResult.Unsure -> {
                    // The model saw the frame and said what is wrong with it. That reason is better than the
                    // detector's, so keep it unless the detector is genuinely sure of the page.
                    val fallback = local.detect(gray, width, height)
                    return if (fallback is BoundaryResult.Found) fallback else fromModel
                }
                BoundaryResult.Unavailable -> Unit
            }
        }
        return local.detect(gray, width, height)
    }
}
