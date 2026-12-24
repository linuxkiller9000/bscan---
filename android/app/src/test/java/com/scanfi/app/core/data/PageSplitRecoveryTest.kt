package com.scanfi.app.core.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.scanfi.app.core.data.db.BscanDatabase
import com.scanfi.app.core.data.db.PageEntity
import com.scanfi.app.core.data.db.ProjectEntity
import com.scanfi.app.core.data.repository.LocalProjectRepository
import com.scanfi.app.core.data.storage.AppFileManager
import com.scanfi.app.processing.Quad
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Recovery after the editor is gone: the database is closed and opened again, which is what happens when he closes
 * the app between cutting a page and wanting it back.
 *
 * Two paths, both tested here: the cut can be undone, or one half has been worked on and the undo is blocked - in
 * which case both halves stay exactly as they are and the pre-cut text is still his to recover.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class PageSplitRecoveryTest {

    private val dbName = "recovery-test.db"
    private lateinit var db: BscanDatabase
    private lateinit var repo: LocalProjectRepository

    private fun open() {
        val context = RuntimeEnvironment.getApplication()
        db = Room.databaseBuilder(context, BscanDatabase::class.java, dbName).allowMainThreadQueries().build()
        repo = LocalProjectRepository(db.projectDao(), AppFileManager(context))
    }

    private fun close() = db.close()

    @After
    fun tearDown() {
        runCatching { db.close() }
        RuntimeEnvironment.getApplication().deleteDatabase(dbName)
    }

    private fun seed() = runBlocking {
        db.projectDao().insertProject(ProjectEntity(id = "p1", name = "Chemistry", createdAtEpochMs = 0, updatedAtEpochMs = 0))
        db.projectDao().insertPages(
            listOf(
                PageEntity(
                    id = "a", projectId = "p1", pageOrder = 0, displayName = "Page 1",
                    originalFilePath = "/tmp/a.jpg", thumbnailFilePath = null, widthPx = 100, heightPx = 140,
                    fileSizeBytes = 1, mimeType = "image/jpeg", createdAtEpochMs = 0,
                    cropQuad = Quad.FULL.serialize(), ocrText = "engine", editedText = "his correction",
                ),
            ),
        )
    }

    private fun split(): String = runBlocking {
        val id = repo.splitPageInTwo("a", 0.78f).getOrThrow()
        id
    }

    @Test
    fun afterReopeningTheAppTheCutCanStillBeUndone() {
        RuntimeEnvironment.getApplication().deleteDatabase(dbName)
        open(); seed(); split(); close()
        open()

        val recovery = runBlocking { repo.splitRecovery("a") }
        assertNotNull("the cut is not recoverable after a reopen", recovery)
        assertTrue("undo should be offered", recovery!!.canUndo)
        assertNull(recovery.blockedReason)
        assertEquals("his correction", recovery.preCutText)

        val undone = runBlocking { repo.undoSplit("a", recovery.rightPageId!!, null) }
        assertTrue("undo failed after reopen: ${undone.exceptionOrNull()}", undone.isSuccess)
        val page = runBlocking { db.projectDao().getPage("a")!! }
        assertEquals(Quad.FULL.serialize(), page.cropQuad)
        assertEquals("his correction", page.editedText)
    }

    @Test
    fun afterReopeningAChangedHalfBlocksTheUndoAndKeepsEverythingElse() {
        RuntimeEnvironment.getApplication().deleteDatabase(dbName)
        open(); seed(); split(); close()
        open()

        val rightId = runBlocking { repo.splitRecovery("a")!!.rightPageId!! }
        runBlocking { db.projectDao().updateOcr(rightId, "the right half, read", "en", 90, null) }

        val recovery = runBlocking { repo.splitRecovery("a") }!!
        assertFalse("undo should be blocked after a re-read", recovery.canUndo)
        assertTrue(
            "the reason should name what changed, was: ${recovery.blockedReason}",
            recovery.blockedReason!!.contains("right half was read"),
        )
        // The words are still his even when the undo is blocked.
        assertEquals("his correction", recovery.preCutText)

        val attempted = runBlocking { repo.undoSplit("a", rightId, null) }
        assertTrue(attempted.isFailure)
        // And nothing was taken away by the refusal.
        val pages = runBlocking { db.projectDao().getPages("p1") }
        assertEquals(2, pages.size)
        assertEquals("the right half, read", pages.first { it.id == rightId }.ocrText)
    }

    @Test
    fun aPageThatWasNotCutOffersNoRecovery() {
        RuntimeEnvironment.getApplication().deleteDatabase(dbName)
        open(); seed()
        assertNull(runBlocking { repo.splitRecovery("a") })
    }

    @Test
    fun aDeletedRightHalfIsSaidOutLoudNotLeftBlank() {
        RuntimeEnvironment.getApplication().deleteDatabase(dbName)
        open(); seed()
        val rightId = split()
        runBlocking { repo.deletePage(rightId) }

        val recovery = runBlocking { repo.splitRecovery("a") }
        assertNotNull(recovery)
        assertFalse("nothing can be put back together without the other half", recovery!!.canUndo)
        assertTrue(
            "the reason must not be empty when the undo is blocked, was ${recovery.blockedReason}",
            !recovery.blockedReason.isNullOrBlank(),
        )
        assertEquals("his correction", recovery.preCutText)
    }

    @Test
    fun splittingTheLastPageAndThenAHalfAgainKeepsTheOrderSane() {
        RuntimeEnvironment.getApplication().deleteDatabase(dbName)
        open(); seed()
        val rightId = split()
        // Cut the right half again: a page can be a half and still be cut.
        val secondId = runBlocking { repo.splitPageInTwo(rightId, 0.5f).getOrThrow() }
        val pages = runBlocking { db.projectDao().getPages("p1") }
        assertEquals(3, pages.size)
        assertEquals(listOf(0, 1, 2), pages.map { it.pageOrder })
        // Each page keeps a usable crop, and the two from the second cut are crops of the same photo.
        for (page in pages) {
            assertNotNull("${page.id} has no usable crop", Quad.parse(page.cropQuad))
        }
        assertEquals(pages.first { it.id == rightId }.originalFilePath, pages.first { it.id == secondId }.originalFilePath)
    }

    @Test
    fun deletingTheHalfThatHoldsTheBackupHandsItToTheOtherHalf() {
        RuntimeEnvironment.getApplication().deleteDatabase(dbName)
        open(); seed()
        val rightId = split()
        // The left half is the one holding the rollback copy; deleting it must not lose his whole-page text.
        runBlocking { repo.deletePage("a") }

        val survivor = runBlocking { db.projectDao().getPage(rightId) }
        assertNotNull(survivor)
        val recovery = runBlocking { repo.splitRecovery(rightId) }
        assertNotNull("the backup went with the deleted half", recovery)
        assertEquals("his correction", recovery!!.preCutText)
        assertFalse("there is no other half left to put back", recovery.canUndo)
    }

    @Test
    fun aHalfCutAgainDoesNotHandItsBackupToTheFarHalf() {
        RuntimeEnvironment.getApplication().deleteDatabase(dbName)
        open(); seed()
        val rightId = split()
        // Cut the left half again, then delete its right part. The far half of the first cut shares the same photo
        // path, so a lookup by path alone would put this backup on the wrong page.
        val innerRight = runBlocking { repo.splitPageInTwo("a", 0.5f).getOrThrow() }
        runBlocking { repo.deletePage(innerRight) }

        assertNull("the far half of the first cut must not inherit this backup", runBlocking { repo.splitRecovery(rightId) })
        val farHalf = runBlocking { db.projectDao().getPage(rightId) }!!
        assertNull(farHalf.splitSnapshot)
        // The half that was left after the second cut keeps the backup it was given by that cut.
        val survivor = runBlocking { repo.splitRecovery("a") }
        assertNotNull(survivor)
    }

    @Test
    fun undoingTheCutLeavesNoCardBehindAndThePageCanBeCutAgain() {
        RuntimeEnvironment.getApplication().deleteDatabase(dbName)
        open(); seed()
        val rightId = split()
        val recovery = runBlocking { repo.splitRecovery("a") }!!
        assertTrue(recovery.canUndo)
        runBlocking { repo.undoSplit("a", rightId, null).getOrThrow() }

        // The card is gone: there is no cut to recover from any more, and nothing should offer to undo the undo.
        assertNull("the recovery card outlived the undo", runBlocking { repo.splitRecovery("a") })
        // The whole-page text is back where he left it.
        val page = runBlocking { db.projectDao().getPage("a") }!!
        assertEquals("his correction", page.editedText)
        assertNull(page.splitSnapshot)
        assertEquals(Quad.FULL.serialize(), page.cropQuad)

        // Cutting the same page again works and starts a fresh cut, with the restored text as its rollback copy.
        val again = runBlocking { repo.splitPageInTwo("a", 0.4f).getOrThrow() }
        val second = runBlocking { repo.splitRecovery("a") }!!
        assertTrue(second.canUndo)
        assertEquals("his correction", second.preCutText)
        assertEquals(again, second.rightPageId)
        assertEquals(2, runBlocking { db.projectDao().getPages("p1") }.size)
    }
}
