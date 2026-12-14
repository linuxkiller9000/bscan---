package com.bscan.app.core.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ProjectEntity::class,
        PageEntity::class,
    ],
    version = 6,
    exportSchema = true,
)
abstract class BscanDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao

    companion object {
        private const val DATABASE_NAME = "bscan_offline.db"

        /** v1 -> v2: adds the non-destructive edit recipe and OCR result columns. Existing pages keep their data. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE pages ADD COLUMN rotation_degrees INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE pages ADD COLUMN filter TEXT NOT NULL DEFAULT 'ORIGINAL'")
                db.execSQL("ALTER TABLE pages ADD COLUMN brightness REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE pages ADD COLUMN contrast REAL NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE pages ADD COLUMN crop_quad TEXT")
                db.execSQL("ALTER TABLE pages ADD COLUMN ai_dewarp INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE pages ADD COLUMN ocr_text TEXT")
                db.execSQL("ALTER TABLE pages ADD COLUMN ocr_language TEXT")
            }
        }

        /** v2 -> v3: separate column for the user's corrected text; the raw OCR text is never overwritten by edits. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE pages ADD COLUMN edited_text TEXT")
                db.execSQL("ALTER TABLE pages ADD COLUMN ocr_confidence INTEGER")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE pages ADD COLUMN ocr_previous_text TEXT")
            }
        }

        /** v4 -> v5: keep the box of every recognised line, for the same-layout text document. Existing pages stay as they are. */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE pages ADD COLUMN ocr_lines TEXT")
            }
        }

        /** v5 -> v6: per-line edited text for the same-layout document. Existing pages keep their words. */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE pages ADD COLUMN edited_lines TEXT")
            }
        }

        fun create(context: Context): BscanDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                BscanDatabase::class.java,
                DATABASE_NAME,
            ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6).build()
        }
    }
}
