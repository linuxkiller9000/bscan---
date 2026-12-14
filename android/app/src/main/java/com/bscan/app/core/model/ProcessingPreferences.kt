package com.bscan.app.core.model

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
 * A large photo must not be shrunk below 1280 on its long edge. Measured on rendered table pages: the
 * smallest print (18-30 px tall in a 2400-4000 px photo) is found and read with the detector at 1280 and
 * is lost at 960, because the detector needs roughly 9-10 px per text line in its own input. On a page
 * that is already 1280 px or smaller nothing changes, so small imports and gallery photos cost the same
 * as before. The setting still raises the limit above this floor (SHARP) for dense pages.
 */
fun detectionLimit(setting: OcrSpeed, sourceLongEdge: Int): Int =
    maxOf(setting.detLimit, minOf(1280, sourceLongEdge))

data class ProcessingPreferences(
    val sequentialSinglePageProcessing: Boolean = true,
    val previewResolutionCap: PreviewResolutionCap = PreviewResolutionCap.BALANCED,
    val autoCapture: Boolean = true,
    val ocrSpeed: OcrSpeed = OcrSpeed.FAST,
)

data class StorageUsageSummary(
    val originalsBytes: Long = 0L,
    val thumbnailsBytes: Long = 0L,
    val cacheBytes: Long = 0L,
) {
    val totalBytes: Long
        get() = originalsBytes + thumbnailsBytes + cacheBytes
}
