package com.scanfi.app.core.data

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.scanfi.app.core.data.db.BscanDatabase
import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The v6 -> v7 migration, run against the schema v6 actually shipped (read from the exported schema), with real
 * rows. The point is the backfill: a page he scanned before the update must be findable straight away, not
 * after it is read again.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class MigrationSixToSevenTest {

    private fun schemaSix(): List<String> = schema(6)

    private fun schema(version: Int): List<String> {
        val json = File("schemas/com.scanfi.app.core.data.db.BscanDatabase/$version.json").readText()
        val entities = JSONObject(json).getJSONObject("database").getJSONArray("entities")
        return (0 until entities.length()).map { i ->
            val entity = entities.getJSONObject(i)
            entity.getString("createSql").replace("\${TABLE_NAME}", entity.getString("tableName"))
        }
    }

    /** A phone still on schema 5 upgrades through 6 to 7 in one go; the chain has to hold, not just the last hop. */
    @Test
    fun aPhoneTwoVersionsBehindUpgradesThroughTheChain() {
        val file = File.createTempFile("bscan-mig5", ".db").apply { delete() }
        val config = SupportSQLiteOpenHelper.Configuration.builder(RuntimeEnvironment.getApplication())
            .name(file.absolutePath)
            .callback(object : SupportSQLiteOpenHelper.Callback(5) {
                override fun onCreate(db: SupportSQLiteDatabase) = schema(5).forEach { db.execSQL(it) }
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()
        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val raw = helper.writableDatabase
        raw.execSQL(
            "INSERT INTO projects (id, name, created_at_epoch_ms, updated_at_epoch_ms) VALUES ('p1', 'Chemistry', 0, 0)",
        )
        raw.execSQL(
            "INSERT INTO pages (id, project_id, page_order, display_name, original_file_path, thumbnail_file_path, " +
                "width_px, height_px, file_size_bytes, mime_type, created_at_epoch_ms, ocr_text) VALUES " +
                "('a', 'p1', 0, 'Page 1', '/tmp/a.jpg', NULL, 100, 140, 1, 'image/jpeg', 0, 'الدرس الأوّل')",
        )

        BscanDatabase.MIGRATION_5_6.migrate(raw)
        BscanDatabase.MIGRATION_6_7.migrate(raw)

        var found: String? = null
        raw.query("SELECT search_text FROM pages WHERE id = 'a'").use { c ->
            if (c.moveToFirst() && !c.isNull(0)) found = c.getString(0)
        }
        assertEquals("الدرس الأول", found)
        helper.close()
    }

    @Test
    fun aPageScannedBeforeTheUpdateIsStillFindableAfterIt() {
        val file = File.createTempFile("bscan-mig6", ".db").apply { delete() }
        val config = SupportSQLiteOpenHelper.Configuration.builder(RuntimeEnvironment.getApplication())
            .name(file.absolutePath)
            .callback(object : SupportSQLiteOpenHelper.Callback(6) {
                override fun onCreate(db: SupportSQLiteDatabase) = schemaSix().forEach { db.execSQL(it) }
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()
        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val raw = helper.writableDatabase
        raw.execSQL(
            "INSERT INTO projects (id, name, created_at_epoch_ms, updated_at_epoch_ms) VALUES ('p1', 'Chemistry', 0, 0)",
        )
        val columns = "id, project_id, page_order, display_name, original_file_path, thumbnail_file_path, " +
            "width_px, height_px, file_size_bytes, mime_type, created_at_epoch_ms"
        raw.execSQL(
            "INSERT INTO pages ($columns, ocr_text) VALUES " +
                "('a', 'p1', 0, 'Page 1', '/tmp/a.jpg', NULL, 100, 140, 1, 'image/jpeg', 0, 'المُحَاضَرَة الأولى')",
        )
        raw.execSQL(
            "INSERT INTO pages ($columns, edited_text) VALUES " +
                "('b', 'p1', 1, 'Page 2', '/tmp/b.jpg', NULL, 100, 140, 1, 'image/jpeg', 0, 'Methane reacts')",
        )
        raw.execSQL(
            "INSERT INTO pages ($columns) VALUES " +
                "('c', 'p1', 2, 'Page 3', '/tmp/c.jpg', NULL, 100, 140, 1, 'image/jpeg', 0)",
        )

        BscanDatabase.MIGRATION_6_7.migrate(raw)

        val byId = HashMap<String, String?>()
        raw.query("SELECT id, search_text FROM pages").use { c ->
            while (c.moveToNext()) byId[c.getString(0)] = if (c.isNull(1)) null else c.getString(1)
        }
        assertEquals("the marks are gone and it is ready to match", "المحاضرة الأولى", byId["a"])
        assertEquals("his own text is what a search reads", "methane reacts", byId["b"])
        assertTrue("a page with no text has nothing to match", byId["c"] == null)
        helper.close()
    }
}
