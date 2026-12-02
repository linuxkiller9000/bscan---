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

data class ProcessingPreferences(
    val sequentialSinglePageProcessing: Boolean = true,
    val previewResolutionCap: PreviewResolutionCap = PreviewResolutionCap.BALANCED,
    val autoCapture: Boolean = true,
    val ocrSpeed: OcrSpeed = OcrSpeed.BALANCED,
)

data class StorageUsageSummary(
    val originalsBytes: Long = 0L,
    val thumbnailsBytes: Long = 0L,
    val cacheBytes: Long = 0L,
) {
    val totalBytes: Long
        get() = originalsBytes + thumbnailsBytes + cacheBytes
}
