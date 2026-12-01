package com.bscan.app.core.model

enum class PageTemplate { PLAIN, RULED, GRID }

enum class PageMargin(val fraction: Float) { SMALL(0.05f), MEDIUM(0.08f), LARGE(0.12f) }

/** How extracted text is laid out on its page, on screen and in the exported PDF. Persisted as a setting. */
data class DocumentStyle(
    val template: PageTemplate = PageTemplate.RULED,
    val fontSize: Float = 18f,
    val lineSpacing: Float = 1.6f,
    val margin: PageMargin = PageMargin.MEDIUM,
) {
    companion object {
        const val MIN_FONT = 12f
        const val MAX_FONT = 32f
        const val MIN_SPACING = 1.1f
        const val MAX_SPACING = 2.4f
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
