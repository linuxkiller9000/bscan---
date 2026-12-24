package com.scanfi.app.core.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ProjectDao {

    @Transaction
    @Query("SELECT * FROM projects ORDER BY updated_at_epoch_ms DESC")
    fun observeAllProjectsWithPages(): Flow<List<ProjectWithPages>>

    @Transaction
    @Query("SELECT * FROM projects ORDER BY updated_at_epoch_ms DESC LIMIT :limit")
    fun observeRecentProjectsWithPages(limit: Int): Flow<List<ProjectWithPages>>

    @Transaction
    @Query("SELECT * FROM projects WHERE id = :projectId LIMIT 1")
    fun observeProjectWithPages(projectId: String): Flow<ProjectWithPages?>

    @Transaction
    @Query("SELECT * FROM projects WHERE id = :projectId LIMIT 1")
    suspend fun getProjectWithPages(projectId: String): ProjectWithPages?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertProject(project: ProjectEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPages(pages: List<PageEntity>)

    /**
     * Pages whose text contains [query], wherever they live.
     *
     * A substring match rather than a word index on purpose: a student types "محاضرة" and the page says
     * "المحاضرة", and a word tokenizer would not find it. At the size of a student's library - hundreds of
     * pages of a few kilobytes each - scanning is a few milliseconds, and it needs no index to fall out of
     * step with the text.
     */
    @Query(
        """
        SELECT p.id AS pageId, p.project_id AS projectId, pr.name AS projectName,
               p.display_name AS pageName, p.page_order AS pageOrder,
               COALESCE(NULLIF(p.edited_text, ''), p.ocr_text) AS text
        FROM pages p JOIN projects pr ON pr.id = p.project_id
        WHERE p.search_text LIKE '%' || :query || '%' ESCAPE '\' 
        ORDER BY pr.updated_at_epoch_ms DESC, p.page_order ASC
        LIMIT :limit
        """
    )
    suspend fun searchPages(query: String, limit: Int = 100): List<PageSearchRow>

    /** Keeps the normalised search copy in step with the text it was made from. */
    @Query("UPDATE pages SET search_text = :searchable WHERE id = :pageId")
    suspend fun updateSearchText(pageId: String, searchable: String?)

    @Query("SELECT COUNT(*) FROM projects")
    suspend fun countProjects(): Int

    @Query("SELECT COUNT(*) FROM pages")
    suspend fun countPages(): Int

    @Query("SELECT COUNT(*) FROM pages WHERE ocr_text IS NULL AND edited_text IS NULL")
    suspend fun countPagesNotRead(): Int

    @Query("SELECT COALESCE(MAX(page_order), -1) FROM pages WHERE project_id = :projectId")
    suspend fun getMaxPageOrder(projectId: String): Int

    @Query("UPDATE projects SET name = :newName, updated_at_epoch_ms = :updatedAtEpochMs WHERE id = :projectId")
    suspend fun renameProject(projectId: String, newName: String, updatedAtEpochMs: Long)

    @Query("UPDATE projects SET updated_at_epoch_ms = :updatedAtEpochMs WHERE id = :projectId")
    suspend fun touchProject(projectId: String, updatedAtEpochMs: Long)

    @Query("DELETE FROM projects WHERE id = :projectId")
    suspend fun deleteProjectById(projectId: String)

    @Query("SELECT * FROM pages WHERE id = :pageId LIMIT 1")
    suspend fun getPage(pageId: String): PageEntity?

    @Query("SELECT * FROM pages WHERE project_id = :projectId ORDER BY page_order")
    suspend fun getPages(projectId: String): List<PageEntity>

    @Query("UPDATE pages SET rotation_degrees = :rotation, filter = :filter, brightness = :brightness, contrast = :contrast, crop_quad = :cropQuad, ai_dewarp = :aiDewarp WHERE id = :pageId")
    suspend fun updateEdits(pageId: String, rotation: Int, filter: String, brightness: Float, contrast: Float, cropQuad: String?, aiDewarp: Boolean)

    /** New engine output. The user's corrections are never touched; the previous engine text is kept. */
    @Query("UPDATE pages SET ocr_previous_text = ocr_text, ocr_text = :text, ocr_language = :language, ocr_confidence = :confidence, ocr_lines = :lines WHERE id = :pageId")
    suspend fun updateOcr(pageId: String, text: String?, language: String?, confidence: Int?, lines: String?)

    @Query("UPDATE pages SET ocr_text = ocr_previous_text, ocr_previous_text = ocr_text WHERE id = :pageId AND ocr_previous_text IS NOT NULL")
    suspend fun restorePreviousOcr(pageId: String)

    /**
     * Clears a page's text in one write, keeping the old engine text (or the user's correction) in
     * `ocr_previous_text` where "restore previous OCR" can bring it back. Used when a page is cut in two: the
     * whole-photo text describes neither half.
     */
    @Query(
        "UPDATE pages SET ocr_text = :ocrText, ocr_language = :ocrLanguage, ocr_confidence = :ocrConfidence, " +
            "ocr_previous_text = :ocrPreviousText, ocr_lines = :ocrLines, edited_text = :editedText, " +
            "edited_lines = :editedLines, search_text = :searchText WHERE id = :pageId",
    )
    suspend fun updateTextColumns(
        pageId: String,
        ocrText: String?,
        ocrLanguage: String?,
        ocrConfidence: Int?,
        ocrPreviousText: String?,
        ocrLines: String?,
        editedText: String?,
        editedLines: String?,
        searchText: String?,
    )

    @Query("UPDATE pages SET edited_text = :text, edited_lines = NULL WHERE id = :pageId")
    suspend fun updateEditedText(pageId: String, text: String?)

    /**
     * A correction made in same layout: the lines keep their boxes, and the flow text follows them so both
     * modes show the same words.
     */
    @Query("UPDATE pages SET edited_lines = :lines, edited_text = :text WHERE id = :pageId")
    suspend fun updateEditedLines(pageId: String, lines: String?, text: String?)

    @Query("UPDATE pages SET split_snapshot = :snapshot WHERE id = :pageId")
    suspend fun setSplitSnapshot(pageId: String, snapshot: String?)

    /** How many pages still point at this photo: a cut leaves two pages sharing one file. */
    @Query("SELECT COUNT(*) FROM pages WHERE original_file_path = :path AND id != :exceptPageId")
    suspend fun countPagesUsingFile(path: String, exceptPageId: String): Int

    @Query("UPDATE pages SET thumbnail_file_path = :path WHERE id = :pageId")
    suspend fun updateThumbnail(pageId: String, path: String?)

    @Query("UPDATE pages SET page_order = :order WHERE id = :pageId")
    suspend fun setPageOrder(pageId: String, order: Int)

    @Query("DELETE FROM pages WHERE id = :pageId")
    suspend fun deletePage(pageId: String)

    @Query("UPDATE pages SET original_file_path = :path, thumbnail_file_path = :thumb, width_px = :w, height_px = :h, file_size_bytes = :size, mime_type = :mime, rotation_degrees = 0, filter = 'ORIGINAL', brightness = 0, contrast = 1, crop_quad = NULL, ai_dewarp = 0, ocr_text = NULL, ocr_language = NULL, edited_text = NULL, ocr_confidence = NULL, ocr_previous_text = NULL WHERE id = :pageId")
    suspend fun replaceOriginal(pageId: String, path: String, thumb: String?, w: Int, h: Int, size: Long, mime: String)

    @Transaction
    suspend fun reorder(projectId: String, orderedIds: List<String>, now: Long) {
        orderedIds.forEachIndexed { index, id -> setPageOrder(id, index) }
        touchProject(projectId, now)
    }
}
