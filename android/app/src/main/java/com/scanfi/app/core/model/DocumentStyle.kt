package com.scanfi.app.core.model

enum class PageTemplate { PLAIN, RULED, GRID }

enum class PageMargin(val fraction: Float) { SMALL(0.05f), MEDIUM(0.08f), LARGE(0.12f) }

/**
 * How the recognised text is put on the page.
 * [SAME_LAYOUT] keeps every line where it was on the scan, on clean paper: his ask, and the default.
 * [FLOW] reflows the text as one paragraph block, which is what the document did before v0.5.
 */
enum class TextLayoutMode { SAME_LAYOUT, FLOW }

/** How extracted text is laid out on its page, on screen and in the exported PDF. Persisted as a setting. */
data class DocumentStyle(
    val template: PageTemplate = PageTemplate.RULED,
    val fontSize: Float = 18f,
    val lineSpacing: Float = 1.6f,
    val margin: PageMargin = PageMargin.MEDIUM,
    val layoutMode: TextLayoutMode = TextLayoutMode.SAME_LAYOUT,
) {
    companion object {
        const val MIN_FONT = 12f
        const val MAX_FONT = 32f
        const val MIN_SPACING = 1.1f
        const val MAX_SPACING = 2.4f
    }
}

/**
 * The one grid the ruled and grid templates are built on, shared by the screen preview and the PDF export
 * so the two can never disagree. A rule is the bottom of a text line box: line i's bottom is rule i, the
 * rules carry on past the last line at the same pitch, and the pitch is the line height for the current
 * text size and spacing. Paragraph breaks are ordinary empty lines, so they keep the rhythm.
 */
object DocumentGrid {
    /** Height of one text line box: the line height for this size and spacing. */
    fun lineStep(fontSize: Float, lineSpacing: Float): Float =
        (fontSize * lineSpacing).coerceAtLeast(1f)

    /**
     * y of every rule, measured from the top of the text block. [lineBottoms] are the measured bottoms of
     * the real text lines; after the last one the same pitch continues to [pageHeight].
     */
    fun rulePositions(lineBottoms: IntArray, step: Float, pageHeight: Float): FloatArray {
        val pitch = if (step.isFinite() && step > 0.5f) step else 1f
        val out = ArrayList<Float>(lineBottoms.size + 32)
        for (b in lineBottoms) out += b.toFloat()
        var y = if (lineBottoms.isEmpty()) pitch else lineBottoms[lineBottoms.size - 1] + pitch
        while (y < pageHeight) {
            out += y
            y += pitch
        }
        return out.toFloatArray()
    }
}

/** Splits laid-out text lines across fixed-height pages. Input: the bottom y of every line. */
object Paginator {
    /** Returns the line index ranges (inclusive) that go on each page. A line taller than a page gets its own page. */
    fun split(lineBottoms: IntArray, pageHeight: Int): List<IntRange> {
        if (lineBottoms.isEmpty()) return listOf(IntRange.EMPTY)
        val pages = ArrayList<IntRange>()
        var first = 0
        var pageTop = 0
        for (i in lineBottoms.indices) {
            if (lineBottoms[i] - pageTop > pageHeight && i > first) {
                pages += first until i
                first = i
                pageTop = lineBottoms[i - 1]
            }
        }
        pages += first..lineBottoms.lastIndex
        return pages
    }
}
