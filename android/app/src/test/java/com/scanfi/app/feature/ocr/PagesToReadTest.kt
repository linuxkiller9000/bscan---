package com.scanfi.app.feature.ocr

import com.scanfi.app.core.model.ScanPage
import com.scanfi.app.core.model.ScanProject
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * What a reading run actually reads. Filling the pages nobody read is the point of the line on a project card;
 * re-reading a forty-page chapter to fill three pages is exactly what he should not have to wait for.
 */
class PagesToReadTest {

    private fun page(id: String, ocr: String? = null, edited: String? = null) = ScanPage(
        id = id, projectId = "p", pageOrder = 0, displayName = id,
        originalFilePath = "/tmp/$id.jpg", thumbnailFilePath = null,
        widthPx = 100, heightPx = 140, fileSizeBytes = 1, mimeType = "image/jpeg", createdAtEpochMs = 0,
        ocrText = ocr, editedText = edited,
    )

    private val project = ScanProject(
        id = "p", name = "Chapter", createdAtEpochMs = 0, updatedAtEpochMs = 0, pageCount = 4,
        coverThumbnailPath = null,
        pages = listOf(
            page("a"),
            page("b", ocr = "read already"),
            page("c", edited = "his own words"),
            page("d", ocr = "   "),
        ),
    )

    @Test
    fun readingOnlyWhatIsMissingPicksThePagesWithNoText() {
        val selection = selection(project, unreadOnly = true, onlyPageId = null)
        assertEquals(listOf("a", "d"), selection)
    }

    @Test
    fun aFullRunReadsEverything() {
        val selection = selection(project, unreadOnly = false, onlyPageId = null)
        assertEquals(listOf("a", "b", "c", "d"), selection)
    }

    @Test
    fun onePageInScopeIsStillRespected() {
        assertEquals(listOf("b"), selection(project, unreadOnly = false, onlyPageId = "b"))
        assertEquals(emptyList<String>(), selection(project, unreadOnly = true, onlyPageId = "b"))
    }

    /** The real selection function, not a copy of it. */
    private fun selection(project: ScanProject, unreadOnly: Boolean, onlyPageId: String?): List<String> =
        pagesToRead(project, unreadOnly, onlyPageId).map { it.id }
}
