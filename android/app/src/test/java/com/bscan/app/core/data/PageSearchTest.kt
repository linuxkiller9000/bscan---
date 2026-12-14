package com.bscan.app.core.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bscan.app.core.data.db.BscanDatabase
import com.bscan.app.core.data.db.PageEntity
import com.bscan.app.core.data.db.ProjectEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Search has to find what a student actually types: Arabic with the article and without it, and a word
 * in the middle of a sentence, not only at a word boundary.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class PageSearchTest {

    private lateinit var db: BscanDatabase

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), BscanDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() = db.close()

    private fun page(id: String, order: Int, ocr: String?, edited: String? = null) = PageEntity(
        id = id, projectId = "p1", pageOrder = order, displayName = "Page ${order + 1}",
        originalFilePath = "/tmp/$id.jpg", thumbnailFilePath = null, widthPx = 100, heightPx = 140,
        fileSizeBytes = 1, mimeType = "image/jpeg", createdAtEpochMs = 0,
        ocrText = ocr, editedText = edited,
    )

    private fun seed() = runBlocking {
        db.projectDao().insertProject(
            ProjectEntity(id = "p1", name = "Chemistry", createdAtEpochMs = 0, updatedAtEpochMs = 0),
        )
        db.projectDao().insertPages(
            listOf(
                page("a", 0, "المحاضرة الأولى في الكيمياء"),
                page("b", 1, "Methane reacts with chlorine"),
                page("c", 2, "nothing here", edited = "محاضرة ثانية عن الذرة"),
            ),
        )
    }

    @Test
    fun findsArabicWithAndWithoutTheArticle() = runBlocking {
        seed()
        val withArticle = db.projectDao().searchPages("المحاضرة")
        val withoutArticle = db.projectDao().searchPages("محاضرة")
        assertTrue("with the article", withArticle.any { it.pageId == "a" })
        assertTrue("without the article, the same page must still be found", withoutArticle.any { it.pageId == "a" })
    }

    @Test
    fun findsHisEditedTextAsWellAsTheOriginal() = runBlocking {
        seed()
        val hits = db.projectDao().searchPages("الذرة")
        assertEquals(listOf("c"), hits.map { it.pageId })
    }

    @Test
    fun findsAWordInTheMiddleOfASentence() = runBlocking {
        seed()
        val hits = db.projectDao().searchPages("with chlorine")
        assertEquals(listOf("b"), hits.map { it.pageId })
        assertEquals("Chemistry", hits.first().projectName)
    }

    @Test
    fun aPercentSignInTheQueryIsNotAWildcard() = runBlocking {
        db.projectDao().insertProject(
            ProjectEntity(id = "p1", name = "Chemistry", createdAtEpochMs = 0, updatedAtEpochMs = 0),
        )
        db.projectDao().insertPages(
            listOf(
                page("x", 0, "scored 100% on the quiz"),
                page("y", 1, "scored 1000 on the quiz"),
            ),
        )
        val hits = db.projectDao().searchPages(com.bscan.app.core.data.search.SearchText.normalize("100%"))
        assertEquals("only the page that actually has a percent sign", listOf("x"), hits.map { it.pageId })
    }

    @Test
    fun aPageThatDoesNotContainItIsNotReturned() = runBlocking {
        seed()
        assertTrue(db.projectDao().searchPages("photosynthesis").isEmpty())
    }
}
