package com.scanfi.app.core.data.repository

import android.net.Uri
import com.scanfi.app.core.data.db.PageEntity
import com.scanfi.app.core.data.db.ProjectDao
import com.scanfi.app.core.data.db.ProjectEntity
import com.scanfi.app.core.data.db.ProjectWithPages
import com.scanfi.app.core.data.storage.AppFileManager
import com.scanfi.app.core.model.PageEdits
import com.scanfi.app.core.model.ScanFilter
import com.scanfi.app.core.model.ScanPage
import com.scanfi.app.ocr.OcrLine
import com.scanfi.app.ocr.OcrLinesCodec
import com.scanfi.app.processing.Quad
import com.scanfi.app.core.model.ScanProject
import com.scanfi.app.core.model.StorageUsageSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

interface ProjectRepository {
    fun observeAllProjects(): Flow<List<ScanProject>>
    fun observeRecentProjects(limit: Int = 5): Flow<List<ScanProject>>
    fun observeProject(projectId: String): Flow<ScanProject?>
    suspend fun importImagesAsNewProject(
        uris: List<Uri>,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): Result<ImportSummary>

    suspend fun addImagesToProject(
        projectId: String,
        uris: List<Uri>,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): Result<ImportSummary>
    suspend fun renameProject(projectId: String, newName: String)
    suspend fun deleteProject(projectId: String)
    /** Pages whose text contains [query], across every project. Substring, so Arabic with or without the article matches. */
    suspend fun searchPages(query: String, limit: Int = 100): List<com.scanfi.app.core.data.db.PageSearchRow>

    /** Counts for the diagnostics report. Numbers only: no names, no paths, no text. */
    suspend fun libraryCounts(): Triple<Int, Int, Int>

    suspend fun getStorageUsage(): StorageUsageSummary
    suspend fun clearPreviewCache()

    /** Adds one camera capture. Creates a new project when [projectId] is null. Returns the project id. */
    suspend fun addCapturedPage(projectId: String?, file: File): Result<String>

    /**
     * The same capture, returning the page id too. The camera needs it at once: it attaches the outline it
     * showed to that exact page, and a capture that is still queued must never be handed the page id of the
     * shot taken after it.
     */
    suspend fun addCapturedPageWithId(projectId: String?, file: File): Result<AddedPage> =
        addCapturedPage(projectId, file).map { AddedPage(it, "") }
    suspend fun retakePage(pageId: String, file: File): Result<Unit>
    suspend fun updateEdits(pageId: String, edits: PageEdits)
    suspend fun updatePageThumbnail(pageId: String, thumbnail: File)
    suspend fun saveOcrResult(
        pageId: String,
        text: String?,
        language: String?,
        confidence: Int? = null,
        lines: List<OcrLine> = emptyList(),
        readToken: Long? = null,
    ): Boolean

    /**
     * Marks the start of one reading of a page. A reading that finishes after a newer one has started is
     * dropped instead of saved: the newer one used the crop the user is looking at, and letting the older
     * result land last would replace the better text with the worse one.
     */
    fun beginOcrRead(pageId: String): Long
    /** Saves the corrected text. Null clears it and goes back to the raw OCR result. */
    suspend fun saveEditedText(pageId: String, text: String?)

    /** A same-layout correction: per-line text with its boxes, and the flow text kept in step. */
    suspend fun saveEditedLines(pageId: String, lines: List<OcrLine>, flowText: String)
    /**
     * Cuts one page into two down the middle (an open book photographed as one page). The original photo is
     * kept and used by both halves; the right half becomes a new page straight after this one.
     */
    /**
     * Cuts one page into two along a vertical line at [atFraction] of its current crop.
     *
     * The photo itself is never touched: the two halves are two crops of the same original file. The whole-photo
     * text does not describe either half, so it is moved aside into `ocr_previous_text` on both halves - recoverable
     * through "restore previous OCR" - and both halves are left with no text, which is what puts them in the
     * re-read queue. Returns the new page's id.
     */
    suspend fun splitPageInTwo(pageId: String, atFraction: Float = 0.5f): Result<String>

    /** Puts a page back together after a cut: deletes the right-hand page and restores the left one. */
    suspend fun undoSplit(leftPageId: String, rightPageId: String, previousCropQuad: String?): Result<Unit>

    /**
     * Whether a page that was cut in two can still be put back together, and what the pre-cut text was.
     *
     * Reachable from outside the editor, so a cut can be undone after the app has been closed and reopened. When
     * undo is not safe, [blockedReason] says why in words the screen can show, and the text can still be recovered
     * or copied on its own.
     */
    suspend fun splitRecovery(pageId: String): SplitRecovery?

    /** Swaps the engine text back to what it was before the last run. */
    suspend fun restorePreviousOcr(pageId: String)
    suspend fun movePage(projectId: String, pageId: String, delta: Int)

    /** Puts one page at a 1-based position, for the page that was shot out of turn. */
    suspend fun movePageTo(projectId: String, pageId: String, position: Int)
    suspend fun deletePage(pageId: String)
}

/**
 * How much of an image import landed. [skipped] counts selected images that could not be read
 * (unreadable or cloud-only files, revoked permissions); those must not cost the whole import.
 */
data class ImportSummary(val imported: Int, val skipped: Int = 0, val projectId: String? = null)

/**
 * What is left to recover after a page was cut in two: whether the cut can be undone, why not when it cannot, and
 * the whole-page text either way, so the words are never stranded behind a blocked undo.
 */
data class SplitRecovery(
    val leftPageId: String,
    val rightPageId: String?,
    val canUndo: Boolean,
    val blockedReason: String?,
    val preCutText: String?,
)

/** Where a finished capture landed: the project it belongs to and the page itself. */
data class AddedPage(val projectId: String, val pageId: String)

class LocalProjectRepository(
    private val projectDao: ProjectDao,
    private val fileManager: AppFileManager,
) : ProjectRepository {

    override fun observeAllProjects(): Flow<List<ScanProject>> {
        return projectDao.observeAllProjectsWithPages().map { list ->
            list.map { it.toDomain() }
        }
    }

    override fun observeRecentProjects(limit: Int): Flow<List<ScanProject>> {
        return projectDao.observeRecentProjectsWithPages(limit).map { list ->
            list.map { it.toDomain() }
        }
    }

    override fun observeProject(projectId: String): Flow<ScanProject?> {
        return projectDao.observeProjectWithPages(projectId).map { it?.toDomain() }
    }

    override suspend fun importImagesAsNewProject(
        uris: List<Uri>,
        onProgress: (done: Int, total: Int) -> Unit,
    ): Result<ImportSummary> =
        withContext(Dispatchers.IO) {
            if (uris.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("No images selected"))
            }

            val projectId = UUID.randomUUID().toString()
            val now = System.currentTimeMillis()
            val importedPages = mutableListOf<PageEntity>()
            var skipped = 0

            try {
                uris.forEachIndexed { index, uri ->
                    // One unreadable pick must not throw away the rest of the selection.
                    val asset = try {
                        fileManager.copyUriToImmutableOriginal(projectId, uri)
                    } catch (t: Throwable) {
                        skipped++
                        onProgress(index + 1, uris.size)
                        return@forEachIndexed
                    }
                    onProgress(index + 1, uris.size)
                    importedPages += PageEntity(
                        id = UUID.randomUUID().toString(),
                        projectId = projectId,
                        pageOrder = importedPages.size,
                        displayName = asset.displayName,
                        originalFilePath = asset.originalFile.absolutePath,
                        thumbnailFilePath = asset.thumbnailFile?.absolutePath,
                        widthPx = asset.widthPx,
                        heightPx = asset.heightPx,
                        fileSizeBytes = asset.fileSizeBytes,
                        mimeType = asset.mimeType,
                        createdAtEpochMs = now,
                    )
                }

                if (importedPages.isEmpty()) {
                    fileManager.deleteProjectFiles(projectId)
                    return@withContext Result.failure(IOException("None of the selected images could be read"))
                }

                val defaultName = buildDefaultProjectName(now)
                val projectEntity = ProjectEntity(
                    id = projectId,
                    name = defaultName,
                    createdAtEpochMs = now,
                    updatedAtEpochMs = now,
                )

                projectDao.insertProject(projectEntity)
                projectDao.insertPages(importedPages)

                val created = ProjectWithPages(projectEntity, importedPages).toDomain()
                Result.success(ImportSummary(importedPages.size, skipped, created.id))
            } catch (t: Throwable) {
                fileManager.deleteProjectFiles(projectId)
                Result.failure(t)
            }
        }

    override suspend fun addImagesToProject(
        projectId: String,
        uris: List<Uri>,
        onProgress: (done: Int, total: Int) -> Unit,
    ): Result<ImportSummary> =
        withContext(Dispatchers.IO) {
            if (uris.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("No images selected"))
            }

            val existing = projectDao.getProjectWithPages(projectId)
                ?: return@withContext Result.failure(IllegalStateException("Project no longer exists"))

            val startOrder = projectDao.getMaxPageOrder(existing.project.id) + 1
            val now = System.currentTimeMillis()
            val newPages = mutableListOf<PageEntity>()
            var skipped = 0

            try {
                uris.forEachIndexed { index, uri ->
                    // One unreadable pick must not throw away the rest of the selection.
                    val asset = try {
                        fileManager.copyUriToImmutableOriginal(projectId, uri)
                    } catch (t: Throwable) {
                        skipped++
                        onProgress(index + 1, uris.size)
                        return@forEachIndexed
                    }
                    onProgress(index + 1, uris.size)
                    newPages += PageEntity(
                        id = UUID.randomUUID().toString(),
                        projectId = projectId,
                        pageOrder = startOrder + newPages.size,
                        displayName = asset.displayName,
                        originalFilePath = asset.originalFile.absolutePath,
                        thumbnailFilePath = asset.thumbnailFile?.absolutePath,
                        widthPx = asset.widthPx,
                        heightPx = asset.heightPx,
                        fileSizeBytes = asset.fileSizeBytes,
                        mimeType = asset.mimeType,
                        createdAtEpochMs = now,
                    )
                }

                if (newPages.isEmpty()) {
                    return@withContext Result.failure(IOException("None of the selected images could be read"))
                }
                projectDao.insertPages(newPages)
                projectDao.touchProject(projectId, now)
                Result.success(ImportSummary(newPages.size, skipped, projectId))
            } catch (t: Throwable) {
                // Copied files whose rows were never written would sit in storage forever.
                newPages.forEach { fileManager.deletePageFiles(it.originalFilePath, it.thumbnailFilePath) }
                Result.failure(t)
            }
        }

    override suspend fun renameProject(projectId: String, newName: String) {
        val cleaned = newName.trim()
        if (cleaned.isEmpty()) return
        projectDao.renameProject(projectId, cleaned, System.currentTimeMillis())
    }

    override suspend fun deleteProject(projectId: String) {
        projectDao.deleteProjectById(projectId)
        fileManager.deleteProjectFiles(projectId)
    }

    override suspend fun searchPages(query: String, limit: Int): List<com.scanfi.app.core.data.db.PageSearchRow> =
        withContext(Dispatchers.IO) {
            val q = com.scanfi.app.core.data.search.SearchText.normalize(query)
            if (q.length < 2) emptyList() else projectDao.searchPages(q, limit)
        }

    override suspend fun libraryCounts(): Triple<Int, Int, Int> = withContext(Dispatchers.IO) {
        Triple(projectDao.countProjects(), projectDao.countPages(), projectDao.countPagesNotRead())
    }

    override suspend fun getStorageUsage(): StorageUsageSummary {
        return fileManager.calculateStorageUsage()
    }

    override suspend fun clearPreviewCache() {
        fileManager.clearPreviewCache()
    }

    override suspend fun addCapturedPage(projectId: String?, file: File): Result<String> =
        addCapturedPageWithId(projectId, file).map { it.projectId }

    override suspend fun addCapturedPageWithId(projectId: String?, file: File): Result<AddedPage> =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val id = projectId ?: UUID.randomUUID().toString()
            try {
                val existing = projectId?.let { projectDao.getProjectWithPages(it) }
                if (projectId != null && existing == null) {
                    file.delete()
                    return@withContext Result.failure(IllegalStateException("Project no longer exists"))
                }
                val order = if (existing != null) projectDao.getMaxPageOrder(id) + 1 else 0
                val asset = fileManager.importLocalFile(id, file, "Scan ${order + 1}")
                val page = asset.toPage(id, order, now)
                if (existing == null) {
                    projectDao.insertProject(ProjectEntity(id, buildDefaultProjectName(now), now, now))
                    projectDao.insertPages(listOf(page))
                } else {
                    projectDao.insertPages(listOf(page))
                    projectDao.touchProject(id, now)
                }
                Result.success(AddedPage(id, page.id))
            } catch (t: Throwable) {
                if (projectId == null) fileManager.deleteProjectFiles(id)
                Result.failure(t)
            }
        }

    override suspend fun retakePage(pageId: String, file: File): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val page = projectDao.getPage(pageId)
                ?: return@withContext Result.failure(IllegalStateException("Page no longer exists"))
            val asset = fileManager.importLocalFile(page.projectId, file, page.displayName)
            projectDao.replaceOriginal(
                pageId, asset.originalFile.absolutePath, asset.thumbnailFile?.absolutePath,
                asset.widthPx, asset.heightPx, asset.fileSizeBytes, asset.mimeType,
            )
            projectDao.touchProject(page.projectId, System.currentTimeMillis())
            fileManager.deletePageFiles(page.originalFilePath, page.thumbnailFilePath)
            Result.success(Unit)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    override suspend fun updateEdits(pageId: String, edits: PageEdits) {
        val page = projectDao.getPage(pageId) ?: return
        projectDao.updateEdits(
            pageId, edits.rotationDegrees, edits.filter.name, edits.brightness, edits.contrast,
            edits.crop?.takeUnless { it.isFullFrame }?.serialize(), edits.aiDewarp,
        )
        projectDao.touchProject(page.projectId, System.currentTimeMillis())
    }

    override suspend fun updatePageThumbnail(pageId: String, thumbnail: File) {
        val page = projectDao.getPage(pageId) ?: return
        val old = page.thumbnailFilePath
        projectDao.updateThumbnail(pageId, thumbnail.absolutePath)
        if (old != null && old != thumbnail.absolutePath) fileManager.deletePageFiles(null, old)
    }

    /**
     * Recomputes the normalised search copy from what a search actually reads: his correction when there is
     * one, the engine text otherwise. Called after every write that can change either.
     */
    private suspend fun refreshSearchText(pageId: String) {
        val page = projectDao.getPage(pageId) ?: return
        val text = page.editedText ?: page.ocrText
        projectDao.updateSearchText(pageId, text?.let(com.scanfi.app.core.data.search.SearchText::searchable))
    }

    override suspend fun saveEditedText(pageId: String, text: String?) {
        textWrites.withLock {
            projectDao.updateEditedText(pageId, text)
            refreshSearchText(pageId)
        }
    }

    override suspend fun saveEditedLines(pageId: String, lines: List<OcrLine>, flowText: String) {
        textWrites.withLock {
            projectDao.updateEditedLines(pageId, OcrLinesCodec.encode(lines), flowText)
            refreshSearchText(pageId)
        }
    }

    override suspend fun splitPageInTwo(pageId: String, atFraction: Float): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val page = projectDao.getPage(pageId) ?: error("page not found")
            val crop = Quad.parse(page.cropQuad) ?: Quad.FULL
            // Never so close to an edge that a half is a sliver: the smallest half here is 15% of the page.
            // The crop is applied before the rotation, so a page he has turned a quarter turn has to be cut across
            // the crop for the cut to land beside the text on screen rather than through it.
            val acrossCrop = page.rotationDegrees % 180 != 0
            val fraction = atFraction.coerceIn(0.15f, 0.85f)
            val (left, right) = if (acrossCrop) crop.splitHorizontally(fraction) else crop.splitVertically(fraction)
            val pages = projectDao.getPages(page.projectId).sortedBy { it.pageOrder }
            // Make room: everything after this page moves down one.
            pages.filter { it.pageOrder > page.pageOrder }.forEach { later ->
                projectDao.setPageOrder(later.id, later.pageOrder + 1)
            }
            // The text on this page describes the whole photo, so it describes neither half. It is kept in
            // ocr_previous_text on both halves - restorable, not silently dropped - and both halves start unread.
            val wholePhotoText = page.editedText ?: page.ocrText
            val cleared = page.copy(
                ocrText = null,
                ocrLanguage = null,
                ocrConfidence = null,
                // The half's own history starts empty; the spread lives in split_snapshot only.
                ocrPreviousText = null,
                ocrLines = null,
                editedText = null,
                editedLines = null,
                searchText = null,
                // Cutting a half again: this page's own rollback copy belongs to the cut being replaced, and the
                // right half below is a copy of this row - without this it would be born holding a backup for a cut
                // it is not part of, and a later delete would hand that stale backup to the wrong page.
                splitSnapshot = null,
            )
            projectDao.updateEdits(
                pageId, cleared.rotationDegrees, cleared.filter, cleared.brightness, cleared.contrast,
                left.serialize(), cleared.aiDewarp,
            )
            projectDao.updateTextColumns(
                pageId,
                ocrText = null,
                ocrLanguage = null,
                ocrConfidence = null,
                // The half's own history starts empty. The spread's text lives only in split_snapshot: leaving it
                // here would let a plain "restore previous OCR" pull the whole spread onto one half.
                ocrPreviousText = null,
                ocrLines = null,
                editedText = null,
                editedLines = null,
                searchText = null,
            )
            // The rollback copy lives in its own column: ocr_previous_text is recycled by the next re-read, and
            // that would take the only copy of his whole-page correction with it.
            projectDao.setSplitSnapshot(
                pageId,
                SplitSnapshot(
                    cropQuad = page.cropQuad,
                    ocrText = page.ocrText,
                    editedText = page.editedText,
                    editedLines = page.editedLines,
                    atFraction = fraction,
                    acrossCrop = acrossCrop,
                ).encode(),
            )
            val newId = java.util.UUID.randomUUID().toString()
            val now = System.currentTimeMillis()
            // Both halves keep the photo, but not the same name: two pages called "Page 1" is a library bug.
            val rightHalfName = rightHalfNameFor(page.displayName)
            projectDao.insertPages(
                listOf(
                    cleared.copy(
                        id = newId,
                        displayName = rightHalfName,
                        pageOrder = page.pageOrder + 1,
                        cropQuad = right.serialize(),
                        createdAtEpochMs = now,
                    ),
                ),
            )
            projectDao.touchProject(page.projectId, now)
            newId
        }
    }

    override suspend fun undoSplit(leftPageId: String, rightPageId: String, previousCropQuad: String?): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val left = projectDao.getPage(leftPageId) ?: error("page not found")
                val right = projectDao.getPage(rightPageId)
                // Undo is only safe while neither half has been worked on since the cut. Reading or correcting
                // either half and then undoing would throw that work away without asking.
                val snapshot = SplitSnapshot.decode(left.splitSnapshot)
                if (snapshot == null && previousCropQuad == null) error("nothing to undo")
                // Anything he did to either half since the cut makes undo unsafe: a re-read, a correction, a
                // crop or preset change, or moving a page around. Undo puts the page back together, so it has to
                // refuse rather than quietly discard that work.
                val blockers = undoBlockers(left, right, snapshot)
                if (blockers.isNotEmpty()) error("changed since the cut: " + blockers.joinToString(", "))
                if (right != null) {
                    // Everything after the right-hand page moves back up one, then the page itself goes.
                    projectDao.getPages(left.projectId)
                        .filter { it.pageOrder > right.pageOrder }
                        .forEach { projectDao.setPageOrder(it.id, it.pageOrder - 1) }
                    projectDao.deletePage(rightPageId)
                }
                projectDao.updateEdits(
                    leftPageId, left.rotationDegrees, left.filter, left.brightness, left.contrast,
                    snapshot?.cropQuad ?: previousCropQuad ?: Quad.FULL.serialize(), left.aiDewarp,
                )
                // The whole-page text comes back exactly as it was, corrections and per-line edits included.
                projectDao.updateTextColumns(
                    leftPageId,
                    ocrText = snapshot?.ocrText,
                    ocrLanguage = left.ocrLanguage,
                    ocrConfidence = left.ocrConfidence,
                    ocrPreviousText = left.ocrPreviousText,
                    ocrLines = left.ocrLines,
                    editedText = snapshot?.editedText,
                    editedLines = snapshot?.editedLines,
                    searchText = null,
                )
                projectDao.setSplitSnapshot(leftPageId, null)
                refreshSearchText(leftPageId)
                projectDao.touchProject(left.projectId, System.currentTimeMillis())
            }
        }

    override suspend fun restorePreviousOcr(pageId: String) {
        textWrites.withLock {
            projectDao.restorePreviousOcr(pageId)
            refreshSearchText(pageId)
        }
    }

    private val readGuard = OcrReadGuard()

    /**
     * Serialises the writes that change page text, so the search copy always ends up matching the text that
     * was written last. Without it, a background reading finishing while he types could leave the copy made
     * from the older text in place.
     */
    private val textWrites = kotlinx.coroutines.sync.Mutex()

    override fun beginOcrRead(pageId: String): Long = readGuard.begin(pageId)

    override suspend fun saveOcrResult(
        pageId: String,
        text: String?,
        language: String?,
        confidence: Int?,
        lines: List<OcrLine>,
        readToken: Long?,
    ): Boolean {
        if (!readGuard.accept(pageId, readToken)) return false
        textWrites.withLock {
            projectDao.updateOcr(pageId, text, language, confidence, OcrLinesCodec.encode(lines))
            refreshSearchText(pageId)
        }
        return true
    }

    override suspend fun movePageTo(projectId: String, pageId: String, position: Int) {
        val ids = projectDao.getPages(projectId).map { it.id }
        val moved = com.scanfi.app.core.model.PageOrder.moveTo(ids, pageId, position)
        if (moved != ids) projectDao.reorder(projectId, moved, System.currentTimeMillis())
    }

    override suspend fun movePage(projectId: String, pageId: String, delta: Int) {
        val ids = projectDao.getPages(projectId).map { it.id }.toMutableList()
        val from = ids.indexOf(pageId)
        val to = (from + delta).coerceIn(0, (ids.size - 1).coerceAtLeast(0))
        if (from < 0 || from == to) return
        ids.add(to, ids.removeAt(from))
        projectDao.reorder(projectId, ids, System.currentTimeMillis())
    }

    override suspend fun deletePage(pageId: String) {
        val page = projectDao.getPage(pageId) ?: return
        // If this page was one half of a cut, the rollback copy of the whole spread goes to the half that stays:
        // deleting the half that happens to hold it must not take his whole-page text with it.
        if (page.splitSnapshot != null) {
            // The other half is the neighbouring page cut from the same photo, exactly as splitRecovery finds it -
            // not just any page that shares the photo, since a half that was itself cut again, or a re-import of the
            // same picture, shares the path without being this cut's other half.
            val pages = projectDao.getPages(page.projectId)
            val sibling = listOf(page.pageOrder + 1, page.pageOrder - 1)
                .firstNotNullOfOrNull { order ->
                    pages.firstOrNull {
                        it.id != pageId && it.originalFilePath == page.originalFilePath && it.pageOrder == order
                    }
                }
            if (sibling != null) projectDao.setSplitSnapshot(sibling.id, page.splitSnapshot)
        }
        projectDao.deletePage(pageId)
        // Two halves of a cut share one photo. Deleting one must not take the other's original with it.
        val shared = projectDao.countPagesUsingFile(page.originalFilePath, pageId) > 0
        fileManager.deletePageFiles(if (shared) null else page.originalFilePath, page.thumbnailFilePath)
        projectDao.reorder(page.projectId, projectDao.getPages(page.projectId).map { it.id }, System.currentTimeMillis())
    }

    /**
     * Everything that makes an undo unsafe, in words. Shared by the undo itself and by the recovery the screen
     * offers, so the reason shown and the reason enforced can never drift apart.
     */
    private fun undoBlockers(left: PageEntity, right: PageEntity?, snapshot: SplitSnapshot?): List<String> = buildList {
        if (left.ocrText != null || left.editedText != null) add("this half was read or corrected")
        if (right != null && (right.ocrText != null || right.editedText != null)) add("the right half was read or corrected")
        if (right != null && right.pageOrder != left.pageOrder + 1) add("the pages were reordered")
        val original = Quad.parse(snapshot?.cropQuad)
        if (original != null && snapshot != null) {
            val (expectedLeft, expectedRight) =
                if (snapshot.acrossCrop) original.splitHorizontally(snapshot.atFraction)
                else original.splitVertically(snapshot.atFraction)
            if (!sameQuad(Quad.parse(left.cropQuad), expectedLeft)) add("this half was re-cropped")
            if (right != null && !sameQuad(Quad.parse(right.cropQuad), expectedRight)) add("the right half was re-cropped")
        }
    }

    override suspend fun splitRecovery(pageId: String): SplitRecovery? = withContext(Dispatchers.IO) {
        val left = projectDao.getPage(pageId) ?: return@withContext null
        val snapshot = SplitSnapshot.decode(left.splitSnapshot) ?: return@withContext null
        val right = projectDao.getPages(left.projectId)
            .firstOrNull { it.id != left.id && it.originalFilePath == left.originalFilePath && it.pageOrder == left.pageOrder + 1 }
        val blockers = undoBlockers(left, right, snapshot).toMutableList()
        // A missing right half is its own reason: without it there is nothing to put back together, and the card
        // must not show an empty sentence where a reason belongs.
        if (right == null) blockers += "the other half is gone"
        SplitRecovery(
            leftPageId = left.id,
            rightPageId = right?.id,
            canUndo = blockers.isEmpty(),
            blockedReason = blockers.takeIf { it.isNotEmpty() }?.joinToString(", "),
            preCutText = snapshot.editedText ?: snapshot.ocrText,
        )
    }

    /**
     * What the right-hand half is called. Kept out of the repository's constructor so the name can be resolved from
     * resources by the caller; this is the fallback that always works.
     */
    private fun rightHalfNameFor(leftName: String): String = "$leftName (right)"

    /** Two crops are the same when every corner agrees to within a thousandth of the page. */
    private fun sameQuad(a: Quad?, b: Quad?): Boolean {
        if (a == null || b == null) return a === b
        for (i in 0 until 4) {
            if (kotlin.math.abs(a.x(i) - b.x(i)) > 0.001f) return false
            if (kotlin.math.abs(a.y(i) - b.y(i)) > 0.001f) return false
        }
        return true
    }

    private fun AppFileManager.ImportedImageAsset.toPage(projectId: String, order: Int, now: Long) = PageEntity(
        id = UUID.randomUUID().toString(),
        projectId = projectId,
        pageOrder = order,
        displayName = displayName,
        originalFilePath = originalFile.absolutePath,
        thumbnailFilePath = thumbnailFile?.absolutePath,
        widthPx = widthPx,
        heightPx = heightPx,
        fileSizeBytes = fileSizeBytes,
        mimeType = mimeType,
        createdAtEpochMs = now,
    )

    private fun buildDefaultProjectName(epochMs: Long): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        return "Scan ${formatter.format(Date(epochMs))}"
    }

    private fun ProjectWithPages.toDomain(): ScanProject {
        val orderedPages = pages.sortedBy { it.pageOrder }.map { entity ->
            ScanPage(
                id = entity.id,
                projectId = entity.projectId,
                pageOrder = entity.pageOrder,
                displayName = entity.displayName,
                originalFilePath = entity.originalFilePath,
                thumbnailFilePath = entity.thumbnailFilePath,
                widthPx = entity.widthPx,
                heightPx = entity.heightPx,
                fileSizeBytes = entity.fileSizeBytes,
                mimeType = entity.mimeType,
                createdAtEpochMs = entity.createdAtEpochMs,
                edits = PageEdits(
                    rotationDegrees = entity.rotationDegrees,
                    filter = runCatching { ScanFilter.valueOf(entity.filter) }.getOrDefault(ScanFilter.ORIGINAL),
                    brightness = entity.brightness,
                    contrast = entity.contrast,
                    crop = Quad.parse(entity.cropQuad),
                    aiDewarp = entity.aiDewarp,
                ),
                ocrText = entity.ocrText,
                ocrLanguage = entity.ocrLanguage,
                editedText = entity.editedText,
                ocrConfidence = entity.ocrConfidence,
                previousOcrText = entity.ocrPreviousText,
                ocrLines = OcrLinesCodec.decode(entity.ocrLines),
                editedLines = OcrLinesCodec.decode(entity.editedLines),
            )
        }
        val coverPath = orderedPages.firstOrNull()?.thumbnailFilePath
            ?: orderedPages.firstOrNull()?.originalFilePath

        return ScanProject(
            id = project.id,
            name = project.name,
            createdAtEpochMs = project.createdAtEpochMs,
            updatedAtEpochMs = project.updatedAtEpochMs,
            pageCount = orderedPages.size,
            coverThumbnailPath = coverPath,
            pages = orderedPages,
        )
    }
}
