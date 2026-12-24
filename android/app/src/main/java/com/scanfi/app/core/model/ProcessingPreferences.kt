package com.scanfi.app.core.model

enum class PreviewResolutionCap(val maxLongEdgePx: Int) {
    BALANCED(1600),
    CONSERVATIVE(1200),
    HIGH(2048),
}

/**
 * How much of the page the text detector looks at. On a weak phone the detector is the slow part, and a
 * smaller input is several times faster; large print reads the same, small print needs the bigger sizes.
 */
enum class OcrSpeed(val detLimit: Int) {
    FAST(960),
    BALANCED(1280),
    SHARP(1920),
}

/**
 * The detector's input size for one page, given the speed setting and the page's long edge.
 *
 * A page that is already at or near the detector's size is read exactly as before: raising the limit on a
 * 1280 px photo was measured to make it worse (page 2's first line went from a correct sentence to
 * "26 Mthanr wctn."), because the boxes come out tighter and the recogniser loses the tops of letters.
 * Only a genuinely large photo - the camera's own output, several times the detector's size - is allowed a
 * bigger input, and then at most 1280, which is where the small print of a 2400-4000 px page is found.
 */
fun detectionLimit(setting: OcrSpeed, sourceLongEdge: Int): Int =
    maxOf(setting.detLimit, minOf(1280, sourceLongEdge / 2))

data class ProcessingPreferences(
    val previewResolutionCap: PreviewResolutionCap = PreviewResolutionCap.BALANCED,
    val autoCapture: Boolean = true,
    val ocrSpeed: OcrSpeed = OcrSpeed.FAST,
    /**
     * Keeps a reading of one or two letters or digits when the recogniser was at least 60% sure of it. Off by
     * default: the filter was measured against his own pages and drops mostly fragments and noise, and this only
     * adds back the short readings it was sure about. See OcrLineFilter for where the 60% comes from.
     */
    val keepShortReadings: Boolean = false,
)

data class StorageUsageSummary(
    val originalsBytes: Long = 0L,
    val thumbnailsBytes: Long = 0L,
    val cacheBytes: Long = 0L,
) {
    val totalBytes: Long
        get() = originalsBytes + thumbnailsBytes + cacheBytes
}
