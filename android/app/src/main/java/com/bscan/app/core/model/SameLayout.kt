package com.bscan.app.core.model

import com.bscan.app.ocr.OcrLine

/**
 * Places recognised lines back where they were on the scan, on a clean page. One implementation for the
 * screen preview and the PDF, so the two cannot disagree about where a line sits or how big it is.
 *
 * The scanned page is fitted, by its own aspect ratio, inside the page's text area and centred, then each
 * normalised box maps into that rectangle. A line's font size comes from its box height, so big print
 * stays big and a caption stays small. Sideways lines keep their box and are drawn turned.
 */
object SameLayout {

    /** A line as it will be drawn, in the page's own units (points on the PDF, pixels on screen). */
    data class Placed(
        val line: OcrLine,
        val x: Float,
        val y: Float,
        val width: Float,
        val height: Float,
        val textSize: Float,
        val rotationDegrees: Int,
    )

    /**
     * @param areaWidth/areaHeight the page's text area.
     * @param pageAspect width/height of the scanned page, so the layout is not stretched.
     * @param maxTextSize the largest a line may be drawn, so one huge box cannot swamp the page.
     */
    fun place(
        lines: List<OcrLine>,
        areaWidth: Float,
        areaHeight: Float,
        pageAspect: Float,
        maxTextSize: Float,
    ): List<Placed> {
        if (lines.isEmpty() || areaWidth <= 0f || areaHeight <= 0f) return emptyList()
        val aspect = if (pageAspect.isFinite() && pageAspect > 0.05f) pageAspect else 1f
        // Fit the scan's rectangle inside the text area.
        var rectW = areaWidth
        var rectH = rectW / aspect
        if (rectH > areaHeight) {
            rectH = areaHeight
            rectW = rectH * aspect
        }
        val offsetX = (areaWidth - rectW) / 2f
        val offsetY = (areaHeight - rectH) / 2f
        return lines.map { l ->
            val x = offsetX + l.left * rectW
            val y = offsetY + l.top * rectH
            val w = (l.right - l.left) * rectW
            val h = (l.bottom - l.top) * rectH
            // Text sits inside its box with a little air: cap height is about 0.72 of the font size.
            val basis = if (l.isSideways) w else h
            val size = (basis * 0.78f).coerceIn(3f, maxTextSize)
            Placed(l, x, y, w, h, size, l.rotationDegrees)
        }
    }
}
