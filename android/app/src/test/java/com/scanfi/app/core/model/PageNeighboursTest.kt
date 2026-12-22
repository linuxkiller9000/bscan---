package com.scanfi.app.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The pages either side of the one being edited, so a chapter can be walked without going back to the list. */
class PageNeighboursTest {

    private fun page(id: String) = ScanPage(
        id = id, projectId = "p", pageOrder = 0, displayName = id,
        originalFilePath = "/tmp/$id.jpg", thumbnailFilePath = null,
        widthPx = 100, heightPx = 140, fileSizeBytes = 1, mimeType = "image/jpeg", createdAtEpochMs = 0,
    )

    private val pages = listOf(page("a"), page("b"), page("c"))

    @Test
    fun aPageInTheMiddleHasBoth() {
        val n = PageNeighbours.of(pages, "b")
        assertEquals("a", n.previousPageId)
        assertEquals("c", n.nextPageId)
    }

    @Test
    fun theFirstPageHasNoPrevious() {
        val n = PageNeighbours.of(pages, "a")
        assertNull(n.previousPageId)
        assertEquals("b", n.nextPageId)
        assertEquals(false, n.hasPrevious)
    }

    @Test
    fun theLastPageHasNoNext() {
        val n = PageNeighbours.of(pages, "c")
        assertEquals("b", n.previousPageId)
        assertNull(n.nextPageId)
        assertEquals(false, n.hasNext)
    }

    @Test
    fun aSinglePageHasNeither() {
        val n = PageNeighbours.of(listOf(page("only")), "only")
        assertNull(n.previousPageId)
        assertNull(n.nextPageId)
    }

    @Test
    fun anUnknownPageHasNeither() {
        val n = PageNeighbours.of(pages, "zz")
        assertNull(n.previousPageId)
        assertNull(n.nextPageId)
    }
}
