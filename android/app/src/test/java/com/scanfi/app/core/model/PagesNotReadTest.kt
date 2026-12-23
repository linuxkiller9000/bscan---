package com.scanfi.app.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

/** Pages nobody read yet are the ones a search will never find, so the count has to be exact. */
class PagesNotReadTest {

    private fun page(id: String, ocr: String? = null, edited: String? = null) = ScanPage(
        id = id, projectId = "p", pageOrder = 0, displayName = id,
        originalFilePath = "/tmp/$id.jpg", thumbnailFilePath = null,
        widthPx = 100, heightPx = 140, fileSizeBytes = 1, mimeType = "image/jpeg", createdAtEpochMs = 0,
        ocrText = ocr, editedText = edited,
    )

    private fun project(vararg pages: ScanPage) = ScanProject(
        id = "p", name = "Chapter", createdAtEpochMs = 0, updatedAtEpochMs = 0,
        pageCount = pages.size, coverThumbnailPath = null, pages = pages.toList(),
    )

    @Test
    fun aPageWithNoReadingAndNoCorrectionIsCounted() {
        assertEquals(2, project(page("a"), page("b", ocr = "text"), page("c")).pagesNotRead)
    }

    @Test
    fun aCorrectionAloneCountsAsRead() {
        assertEquals(0, project(page("a", edited = "his own words")).pagesNotRead)
    }

    @Test
    fun anEmptyStringIsNotAReading() {
        assertEquals(1, project(page("a", ocr = "   ")).pagesNotRead)
    }

    @Test
    fun aFullyReadProjectCountsNone() {
        assertEquals(0, project(page("a", ocr = "x"), page("b", ocr = "y")).pagesNotRead)
    }
}
