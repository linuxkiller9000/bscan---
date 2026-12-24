package com.scanfi.app.core.data.db

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "created_at_epoch_ms")
    val createdAtEpochMs: Long,
    @ColumnInfo(name = "updated_at_epoch_ms")
    val updatedAtEpochMs: Long,
)

@Entity(
    tableName = "pages",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["project_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["project_id", "page_order"]),
    ],
)
data class PageEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "project_id")
    val projectId: String,
    @ColumnInfo(name = "page_order")
    val pageOrder: Int,
    @ColumnInfo(name = "display_name")
    val displayName: String,
    @ColumnInfo(name = "original_file_path")
    val originalFilePath: String,
    @ColumnInfo(name = "thumbnail_file_path")
    val thumbnailFilePath: String?,
    @ColumnInfo(name = "width_px")
    val widthPx: Int,
    @ColumnInfo(name = "height_px")
    val heightPx: Int,
    @ColumnInfo(name = "file_size_bytes")
    val fileSizeBytes: Long,
    @ColumnInfo(name = "mime_type")
    val mimeType: String,
    @ColumnInfo(name = "created_at_epoch_ms")
    val createdAtEpochMs: Long,
    @ColumnInfo(name = "rotation_degrees", defaultValue = "0")
    val rotationDegrees: Int = 0,
    @ColumnInfo(name = "filter", defaultValue = "'ORIGINAL'")
    val filter: String = "ORIGINAL",
    @ColumnInfo(name = "brightness", defaultValue = "0")
    val brightness: Float = 0f,
    @ColumnInfo(name = "contrast", defaultValue = "1")
    val contrast: Float = 1f,
    @ColumnInfo(name = "crop_quad")
    val cropQuad: String? = null,
    @ColumnInfo(name = "ai_dewarp", defaultValue = "0")
    val aiDewarp: Boolean = false,
    @ColumnInfo(name = "ocr_text")
    val ocrText: String? = null,
    @ColumnInfo(name = "ocr_language")
    val ocrLanguage: String? = null,
    /** The user's corrected copy. ocr_text always stays exactly what the engine returned. */
    @ColumnInfo(name = "edited_text")
    val editedText: String? = null,
    /**
     * The text a search matches against: [editedText] when he corrected the page, otherwise [ocrText], with
     * the Arabic marks and the case stripped. Kept in step by the repository on every write.
     */
    /**
     * A rollback snapshot taken when this page was cut in two: the crop and the text it had as a whole page.
     * Deliberately separate from `ocr_previous_text`, which a re-read recycles - the whole-page correction must
     * survive a re-read of the halves, or the only copy of it would be gone.
     */
    @ColumnInfo(name = "split_snapshot")
    val splitSnapshot: String? = null,
    @ColumnInfo(name = "search_text")
    val searchText: String? = null,
    /** Mean character confidence of the last OCR run, 0-100. Null when the engine gave none. */
    @ColumnInfo(name = "ocr_confidence")
    val ocrConfidence: Int? = null,
    /** The engine text this page had before the last run, kept so a re-run can always be undone. */
    @ColumnInfo(name = "ocr_previous_text")
    val ocrPreviousText: String? = null,
    /**
     * The line boxes of the last engine run (OcrLinesCodec), so the text document can place each line where
     * it was on the scan. Null on pages read before v5, or when the engine reports no boxes.
     */
    @ColumnInfo(name = "ocr_lines")
    val ocrLines: String? = null,
    /**
     * The user's own per-line text for same-layout editing (OcrLinesCodec), each line keeping its box.
     * Null until he edits a line in same layout; a flow-mode correction clears it, because the two would
     * otherwise disagree about the same words.
     */
    @ColumnInfo(name = "edited_lines")
    val editedLines: String? = null,
)

data class ProjectWithPages(
    @Embedded
    val project: ProjectEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "project_id",
    )
    val pages: List<PageEntity>,
)
