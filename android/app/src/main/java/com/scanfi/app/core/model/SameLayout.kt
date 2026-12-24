package com.scanfi.app.core.model

import com.scanfi.app.ocr.OcrLine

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
     * How wide a placed line may be drawn before it leaves the page.
     *
     * A recognised box is often narrower than the words in it - the engine merges two columns, or a line runs to
     * the edge of the photo - and drawing the text at the box's height let it run off the right side of the sheet.
     * The screen clamps to this and ends the line with an ellipsis instead.
     */
    fun lineWidthLimit(areaWidth: Float, x: Float): Float = (areaWidth - x).coerceAtLeast(1f)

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

/**
 * Decides which lines same layout may draw for a page, or null when it has to fall back to flow text.
 *
 * The rule that matters: a page he corrected in flow mode keeps its old boxes, and those boxes hold the
 * words from before the correction. Drawing them would show him text he never typed, so that page is
 * shown as flow text in both modes until it is read again.
 */
object SameLayoutSource {
    fun lines(
        ocrLines: List<OcrLine>,
        editedLines: List<OcrLine>,
        editedText: String?,
        ocrText: String?,
    ): List<OcrLine>? {
        if (editedLines.isNotEmpty()) return editedLines
        if (!editedText.isNullOrBlank() && editedText != ocrText) return null
        return ocrLines.ifEmpty { null }
    }

    /** The flow text a page shows when same layout has nothing honest to draw. */
    fun flowText(editedText: String?, ocrText: String?): String = editedText ?: ocrText.orEmpty()
}

/** A line he adds in same layout: it has no place on the scan, so it goes below the last one, in flow. */
object SameLayoutAppend {
    fun line(lines: List<OcrLine>, text: String): OcrLine {
        val left = lines.minOfOrNull { it.left } ?: 0.08f
        val right = lines.maxOfOrNull { it.right } ?: 0.92f
        val height = if (lines.isEmpty()) 0.03f else lines.map { it.height }.sorted()[lines.size / 2]
        val gap = height * 0.35f
        val lastBottom = lines.maxOfOrNull { it.bottom } ?: 0.10f
        val top = (lastBottom + gap).coerceAtMost(0.98f - height)
        return OcrLine(text = text, left = left, top = top, right = right, bottom = top + height, rotationDegrees = 0)
    }
}
