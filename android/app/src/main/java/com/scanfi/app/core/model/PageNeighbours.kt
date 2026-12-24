package com.scanfi.app.core.model

/**
 * The pages either side of the one being edited, in project order. Correcting a chapter means walking it page by
 * page, and going back to the project screen between every page is the slow way to do it.
 */
data class PageNeighbours(val previousPageId: String?, val nextPageId: String?) {
    val hasPrevious: Boolean get() = previousPageId != null
    val hasNext: Boolean get() = nextPageId != null

    companion object {
        fun of(pages: List<ScanPage>, pageId: String): PageNeighbours {
            val index = pages.indexOfFirst { it.id == pageId }
            if (index < 0) return PageNeighbours(null, null)
            return PageNeighbours(
                previousPageId = pages.getOrNull(index - 1)?.id,
                nextPageId = pages.getOrNull(index + 1)?.id,
            )
        }
    }
}
