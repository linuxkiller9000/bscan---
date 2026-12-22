package com.scanfi.app.core.model

import com.scanfi.app.processing.Quad

enum class ScanFilter(val label: String) {
    ORIGINAL("Original"),
    GRAYSCALE("Grayscale"),
    BLACK_WHITE("B&W document"),

    /**
     * Paper made white, marks kept in their own colours. Not a threshold: a red pen stays red, a yellow highlighter
     * stays yellow, and faint pencil survives, because nothing is thrown away - the paper colour is divided out.
     */
    CLEAN_PAPER("Clean paper"),
}

/** Non-destructive edit recipe. The original file is never modified; this is applied on render. */
data class PageEdits(
    val rotationDegrees: Int = 0,
    val filter: ScanFilter = ScanFilter.ORIGINAL,
    val brightness: Float = 0f,   // -0.5 .. 0.5
    val contrast: Float = 1f,     // 0.5 .. 2.0
    val crop: Quad? = null,       // null = full frame
    val aiDewarp: Boolean = false, // UVDoc flattening; takes precedence over crop
) {
    val isIdentity: Boolean
        get() = rotationDegrees % 360 == 0 && filter == ScanFilter.ORIGINAL && brightness == 0f &&
            contrast == 1f && (crop == null || crop.isFullFrame) && !aiDewarp

    fun rotatedRight(): PageEdits = copy(rotationDegrees = (rotationDegrees + 90) % 360)
    fun rotatedLeft(): PageEdits = copy(rotationDegrees = (rotationDegrees + 270) % 360)

    companion object {
        val NONE = PageEdits()
    }
}
