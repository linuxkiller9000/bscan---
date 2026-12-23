package com.scanfi.app.core.data

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.scanfi.app.core.data.db.BscanDatabase
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The shipped v7 -> v8 migration, run on a real v7 database.
 *
 * The schema below is copied verbatim from the exported v7 schema, so this is the database a phone actually has
 * before the update. What must survive: the projects, both forms of edited text (the single corrected text and the
 * per-line edits), the search copy, and every page's own text.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class MigrationV7ToV8Test {

    private val projectsSql = "CREATE TABLE IF NOT EXISTS `projects` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `created_at_epoch_ms` INTEGER NOT NULL, `updated_at_epoch_ms` INTEGER NOT NULL, PRIMARY KEY(`id`))"
    private val pagesSql = "CREATE TABLE IF NOT EXISTS `pages` (`id` TEXT NOT NULL, `project_id` TEXT NOT NULL, `page_order` INTEGER NOT NULL, `display_name` TEXT NOT NULL, `original_file_path` TEXT NOT NULL, `thumbnail_file_path` TEXT, `width_px` INTEGER NOT NULL, `height_px` INTEGER NOT NULL, `file_size_bytes` INTEGER NOT NULL, `mime_type` TEXT NOT NULL, `created_at_epoch_ms` INTEGER NOT NULL, `rotation_degrees` INTEGER NOT NULL DEFAULT 0, `filter` TEXT NOT NULL DEFAULT 'ORIGINAL', `brightness` REAL NOT NULL DEFAULT 0, `contrast` REAL NOT NULL DEFAULT 1, `crop_quad` TEXT, `ai_dewarp` INTEGER NOT NULL DEFAULT 0, `ocr_text` TEXT, `ocr_language` TEXT, `edited_text` TEXT, `search_text` TEXT, `ocr_confidence` INTEGER, `ocr_previous_text` TEXT, `ocr_lines` TEXT, `edited_lines` TEXT, PRIMARY KEY(`id`), FOREIGN KEY(`project_id`) REFERENCES `projects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"

    private lateinit var helper: SupportSQLiteOpenHelper
    private lateinit var db: SupportSQLiteDatabase

    private fun openV7() {
        val context = RuntimeEnvironment.getApplication()
        context.deleteDatabase("mig-test.db")
        helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name("mig-test.db")
                .callback(object : SupportSQLiteOpenHelper.Callback(7) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(projectsSql)
                        db.execSQL(pagesSql)
                    }
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build(),
        )
        db = helper.writableDatabase
    }

    @After
    fun tearDown() {
        if (::helper.isInitialized) helper.close()
    }

    private fun insertPage(id: String, order: Int, edited: String?, lines: String?, ocr: String?) {
        db.execSQL(
            "INSERT INTO pages (id, project_id, page_order, display_name, original_file_path, thumbnail_file_path, " +
                "width_px, height_px, file_size_bytes, mime_type, created_at_epoch_ms, rotation_degrees, filter, " +
                "brightness, contrast, crop_quad, ai_dewarp, ocr_text, ocr_language, edited_text, search_text, " +
                "ocr_confidence, ocr_previous_text, ocr_lines, edited_lines) VALUES " +
                "(?, 'p1', ?, ?, '/tmp/' || ?, NULL, 100, 140, 1, 'image/jpeg', 0, 0, 'ORIGINAL', 0, 1, NULL, 0, " +
                "?, 'ar', ?, ?, 88, NULL, NULL, ?)",
            arrayOf(id, order, "Page $order", id, ocr, edited, edited?.lowercase(), lines),
        )
    }

    @Test
    fun theMigrationKeepsProjectsBothKindsOfEditedTextAndTheSearchCopy() {
        openV7()
        db.execSQL("INSERT INTO projects (id, name, created_at_epoch_ms, updated_at_epoch_ms) VALUES ('p1', 'Chemistry', 0, 0)")
        insertPage("a", 0, "corrected whole page", null, "engine text")
        insertPage("b", 1, null, "{\"lines\":[{\"text\":\"line one\"}]}", "engine text two")

        BscanDatabase.MIGRATION_7_8.migrate(db)

        db.query("SELECT name FROM projects WHERE id = 'p1'").use { c ->
            assertTrue("the project did not survive", c.moveToFirst())
            assertEquals("Chemistry", c.getString(0))
        }
        db.query("SELECT page_order, ocr_text, edited_text, edited_lines, search_text, ocr_confidence FROM pages ORDER BY page_order").use { c ->
            assertEquals("both pages are still there", 2, c.count)
            assertTrue(c.moveToFirst())
            assertEquals("engine text", c.getString(1))
            assertEquals("corrected whole page", c.getString(2))
            assertNull(c.getString(3))
            assertEquals("corrected whole page", c.getString(4))
            assertEquals(88, c.getInt(5))
            assertTrue(c.moveToNext())
            assertEquals("engine text two", c.getString(1))
            assertNull(c.getString(2))
            assertTrue("per-line edits were lost", c.getString(3).contains("line one"))
        }
        // The new column exists and is empty, which is what the split path expects.
        db.query("SELECT split_snapshot FROM pages").use { c ->
            assertTrue(c.moveToFirst())
            assertNull(c.getString(0))
        }
    }
}
