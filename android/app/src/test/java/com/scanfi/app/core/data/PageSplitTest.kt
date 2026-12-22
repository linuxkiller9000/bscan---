package com.scanfi.app.core.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.scanfi.app.core.data.db.BscanDatabase
import com.scanfi.app.core.data.db.PageEntity
import com.scanfi.app.core.data.db.ProjectEntity
import com.scanfi.app.core.data.repository.LocalProjectRepository
import com.scanfi.app.core.data.search.SearchText
import com.scanfi.app.core.data.storage.AppFileManager
import com.scanfi.app.core.data.repository.SplitSnapshot
import com.scanfi.app.processing.Quad
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Cutting a page in two, on a page he has already corrected.
 *
 * The whole-photo text does not describe either half, so the rule is: it is kept where "restore previous OCR"
 * can bring it back, neither half presents it as its own, and both halves are left unread so they join the
 * re-read queue. The photo itself is never touched.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class PageSplitTest {

    private lateinit var db: BscanDatabase
    private lateinit var repo: LocalProjectRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), BscanDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = LocalProjectRepository(db.projectDao(), AppFileManager(RuntimeEnvironment.getApplication()))
        runBlocking {
            db.projectDao().insertProject(
                ProjectEntity(id = "p1", name = "Chemistry", createdAtEpochMs = 0, updatedAtEpochMs = 0),
            )
            db.projectDao().insertPages(
                listOf(
                    PageEntity(
                        id = "a", projectId = "p1", pageOrder = 0, displayName = "Page 1",
                        originalFilePath = "/tmp/a.jpg", thumbnailFilePath = null, widthPx = 100, heightPx = 140,
                        fileSizeBytes = 1, mimeType = "image/jpeg", createdAtEpochMs = 0,
                        cropQuad = Quad.FULL.serialize(),
                        ocrText = "whole page engine text",
                        editedText = "whole page, corrected by him",
                        searchText = SearchText.searchable("whole page, corrected by him"),
                    ),
                    PageEntity(
                        id = "b", projectId = "p1", pageOrder = 1, displayName = "Page 2",
                        originalFilePath = "/tmp/b.jpg", thumbnailFilePath = null, widthPx = 100, heightPx = 140,
                        fileSizeBytes = 1, mimeType = "image/jpeg", createdAtEpochMs = 0,
                    ),
                ),
            )
        }
    }

    @After
    fun tearDown() = db.close()

    private fun split(at: Float = 0.78f): String = runBlocking {
        val result = repo.splitPageInTwo("a", at)
        assertTrue("split failed: ${result.exceptionOrNull()}", result.isSuccess)
        result.getOrThrow()
    }

    @Test
    fun bothHalvesAreCropsOfTheSamePhotoAndThePhotoIsUntouched() {
        val newId = split()
        runBlocking {
            val left = db.projectDao().getPage("a")!!
            val right = db.projectDao().getPage(newId)!!
            val leftCrop = Quad.parse(left.cropQuad)!!
            val rightCrop = Quad.parse(right.cropQuad)!!
            // The cut sits where the gutter is, 78% across, on both edges.
            assertEquals(0.78f, leftCrop.x(1), 0.01f)
            assertEquals(0.78f, rightCrop.x(0), 0.01f)
            assertTrue(leftCrop.isValid() && rightCrop.isValid())
            // One photo, two pages: the file is the same one.
            assertEquals(left.originalFilePath, right.originalFilePath)
            // The page after the split moved down to make room.
            assertEquals(1, right.pageOrder)
            assertEquals(2, db.projectDao().getPage("b")!!.pageOrder)
        }
    }

    @Test
    fun neitherHalfPresentsTheWholePhotoTextAsItsOwnButItIsStillRecoverable() {
        val newId = split()
        runBlocking {
            for (id in listOf("a", newId)) {
                val page = db.projectDao().getPage(id)!!
                assertNull("$id still shows text", page.ocrText)
                assertNull("$id still shows a correction", page.editedText)
                assertNull("$id is still searchable by the whole page's words", page.searchText)
                // The spread's text is kept in the rollback snapshot, not in this half's own OCR history.
                assertNull("$id put the whole spread into its own history", page.ocrPreviousText)
            }
            // The rollback copy sits on the page that keeps the id, which is the one an undo restores.
            val snapshot = SplitSnapshot.decode(db.projectDao().getPage("a")!!.splitSnapshot)
            assertNotNull("the rollback copy is gone", snapshot)
            assertEquals("whole page, corrected by him", snapshot!!.editedText)
            assertEquals("whole page engine text", snapshot.ocrText)
            // The words he corrected on the whole page no longer find either half.
            assertTrue(repo.searchPages("corrected").isEmpty())
        }
    }

    @Test
    fun bothHalvesOpenAgainAsRealPages() {
        val newId = split()
        runBlocking {
            val ids = listOf("a", newId)
            for (id in ids) {
                val page = db.projectDao().getPage(id)
                assertNotNull("$id did not come back", page)
                assertNotNull("$id has no usable crop", Quad.parse(page!!.cropQuad))
                assertTrue(page.widthPx > 0 && page.heightPx > 0)
            }
            // Reopening means reading them back through the same query the editor uses.
            val pages = db.projectDao().getPages("p1")
            assertEquals(3, pages.size)
            assertEquals(listOf(0, 1, 2), pages.map { it.pageOrder })
        }
    }

    @Test
    fun theCutCanBeUndoneAndThePageComesBackWholeWithItsText() {
        val newId = split()
        runBlocking {
            val result = repo.undoSplit("a", newId, Quad.FULL.serialize())
            assertTrue("undo failed: ${result.exceptionOrNull()}", result.isSuccess)
            val page = db.projectDao().getPage("a")!!
            assertEquals(Quad.FULL.serialize(), page.cropQuad)
            // The engine text and his correction come back in their own columns, as they were.
            assertEquals("whole page engine text", page.ocrText)
            assertEquals("whole page, corrected by him", page.editedText)
            assertNull(db.projectDao().getPage(newId))
            // The page that was pushed down comes back up.
            assertEquals(1, db.projectDao().getPage("b")!!.pageOrder)
        }
    }

    @Test
    fun aPageWithNoTextSplitsWithoutInventingAny() {
        val newId = runBlocking {
            val result = repo.splitPageInTwo("b", 0.5f)
            assertTrue(result.isSuccess)
            result.getOrThrow()
        }
        runBlocking {
            for (id in listOf("b", newId)) {
                val page = db.projectDao().getPage(id)!!
                assertNull(page.ocrText)
                assertNull(page.ocrPreviousText)
                assertNull(page.searchText)
            }
        }
    }

    @Test
    fun aReReadOfAHalfCannotTakeTheOnlyCopyOfHisWholePageCorrection() {
        val newId = split()
        runBlocking {
            // A re-read of the left half: this is the write that recycles ocr_previous_text.
            db.projectDao().updateOcr("a", "new engine text for the left half", "ar", 88, null)
            val left = db.projectDao().getPage("a")!!
            // ocr_previous_text was null (there was nothing before), which is exactly why the rollback copy
            // cannot live there: his correction has to still be in the snapshot.
            val snapshot = SplitSnapshot.decode(left.splitSnapshot)
            assertNotNull("the rollback snapshot was lost by a re-read", snapshot)
            assertEquals("whole page, corrected by him", snapshot!!.editedText)
            assertEquals("whole page engine text", snapshot.ocrText)
        }
    }

    @Test
    fun undoPutsBackHisCorrectionAndHisPerLineEditsNotJustTheEngineText() {
        // He had corrected the page line by line before cutting it, so the cut has to carry that with it.
        val lines = "{\"lines\":[{\"text\":\"line one\"}]}"
        runBlocking { db.projectDao().updateEditedLines("a", lines, "whole page, corrected by him") }
        val newId = split()
        runBlocking {
            assertTrue(repo.undoSplit("a", newId, null).isSuccess)
            val page = db.projectDao().getPage("a")!!
            assertEquals("whole page engine text", page.ocrText)
            assertEquals("whole page, corrected by him", page.editedText)
            assertEquals(lines, page.editedLines)
            assertNull(page.splitSnapshot)
        }
    }

    @Test
    fun undoIsRefusedWhenAHalfHasBeenReadSinceTheCut() {
        val newId = split()
        runBlocking {
            db.projectDao().updateOcr(newId, "the right half, read", "en", 90, null)
            val result = repo.undoSplit("a", newId, null)
            assertTrue("undo should refuse after a re-read", result.isFailure)
            // Refused means nothing was thrown away: both halves and the new text are still there.
            assertNotNull(db.projectDao().getPage(newId))
            assertEquals("the right half, read", db.projectDao().getPage(newId)!!.ocrText)
            assertEquals(3, db.projectDao().getPages("p1").size)
        }
    }

    @Test
    fun undoIsRefusedWhenAHalfWasReCropped() {
        val newId = split()
        runBlocking {
            // He changed the crop of the right half after the cut.
            db.projectDao().updateEdits(newId, 0, "ORIGINAL", 0f, 1f, Quad(floatArrayOf(0.5f, 0.1f, 0.95f, 0.1f, 0.95f, 0.9f, 0.5f, 0.9f)).serialize(), false)
            val result = repo.undoSplit("a", newId, null)
            assertTrue("undo should refuse after a re-crop", result.isFailure)
            assertNotNull(db.projectDao().getPage(newId))
        }
    }

    @Test
    fun undoIsRefusedWhenThePagesWereReordered() {
        val newId = split()
        runBlocking {
            db.projectDao().setPageOrder(newId, 0)
            db.projectDao().setPageOrder("a", 1)
            val result = repo.undoSplit("a", newId, null)
            assertTrue("undo should refuse after a reorder", result.isFailure)
            assertEquals(3, db.projectDao().getPages("p1").size)
        }
    }

    @Test
    fun normalOcrHistoryDoesNotReachIntoTheWholeSpreadBackup() {
        // "Restore previous OCR" is this half's own history. Pulling the whole-spread text back through it would
        // bring back text and line coordinates that belong to the spread, not to this half.
        val lines = "{\"lines\":[{\"text\":\"line one\"}]}"
        runBlocking { db.projectDao().updateEditedLines("a", lines, "whole page, corrected by him") }
        split()
        runBlocking {
            db.projectDao().updateOcr("a", "left half read", "ar", 80, null)
            repo.restorePreviousOcr("a")
            val page = db.projectDao().getPage("a")!!
            // There was no earlier engine text on this half, so its own history has nothing to swap back and the
            // half keeps the text it just got. What matters is that the spread did not leak in.
            assertEquals("left half read", page.ocrText)
            assertNull("the whole-spread text leaked into this half", page.editedText)
            assertNotNull("the backup was consumed by a normal restore", page.splitSnapshot)
            assertNull("the spread leaked into the half's own history", page.ocrPreviousText)
        }
    }

    @Test
    fun theSpreadComesBackOnlyThroughTheFullUndo() {
        split()
        runBlocking {
            val left = db.projectDao().getPage("a")!!
            val snapshot = SplitSnapshot.decode(left.splitSnapshot)!!
            assertEquals("whole page, corrected by him", snapshot.editedText)
            // The full undo is the one path that puts the spread back, crop and text together.
            assertTrue(repo.undoSplit("a", db.projectDao().getPages("p1").first { it.pageOrder == 1 }.id, null).isSuccess)
            val restored = db.projectDao().getPage("a")!!
            assertEquals("whole page, corrected by him", restored.editedText)
            assertEquals(Quad.FULL.serialize(), restored.cropQuad)
        }
    }

    @Test
    fun deletingOneHalfKeepsThePhotoTheOtherHalfStillNeeds() {
        val file = java.io.File.createTempFile("bscan-split-", ".jpg").apply { writeBytes(ByteArray(32)) }
        runBlocking {
            db.projectDao().replaceOriginal("a", file.absolutePath, null, 100, 140, 32, "image/jpeg")
            val newId = split()
            repo.deletePage(newId)
            assertTrue("deleting one half deleted the shared original", file.exists())
        }
    }
}
