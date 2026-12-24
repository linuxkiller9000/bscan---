package com.scanfi.app.feature.projects

import android.net.Uri
import com.scanfi.app.core.data.db.PageSearchRow
import com.scanfi.app.core.data.repository.ImportSummary
import com.scanfi.app.core.data.repository.ProjectRepository
import com.scanfi.app.core.model.PageEdits
import com.scanfi.app.core.model.ScanProject
import com.scanfi.app.core.model.StorageUsageSummary
import com.scanfi.app.ocr.OcrLine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import java.io.File

/** The smallest repository a view model test needs: it can be searched, and it can fail on purpose. */
class FakeProjectRepository(
    private val projects: List<ScanProject> = emptyList(),
    private val hits: List<PageSearchRow> = emptyList(),
    private val failSearch: Boolean = false,
) : ProjectRepository {

    val queries = mutableListOf<String>()

    override fun observeAllProjects(): Flow<List<ScanProject>> = MutableStateFlow(projects)
    override fun observeRecentProjects(limit: Int): Flow<List<ScanProject>> = flowOf(projects)
    override fun observeProject(projectId: String): Flow<ScanProject?> = flowOf(projects.firstOrNull { it.id == projectId })

    override suspend fun searchPages(query: String, limit: Int): List<PageSearchRow> {
        queries += query
        if (failSearch) throw IllegalStateException("search is broken")
        return hits
    }

    override suspend fun importImagesAsNewProject(uris: List<Uri>, onProgress: (Int, Int) -> Unit): Result<ImportSummary> =
        Result.failure(UnsupportedOperationException())
    override suspend fun addImagesToProject(projectId: String, uris: List<Uri>, onProgress: (Int, Int) -> Unit): Result<ImportSummary> =
        Result.failure(UnsupportedOperationException())
    override suspend fun renameProject(projectId: String, newName: String) = Unit
    override suspend fun deleteProject(projectId: String) = Unit
    override suspend fun libraryCounts(): Triple<Int, Int, Int> = Triple(0, 0, 0)
    override suspend fun getStorageUsage(): StorageUsageSummary = StorageUsageSummary(0, 0, 0)
    override suspend fun clearPreviewCache() = Unit
    override suspend fun addCapturedPage(projectId: String?, file: File): Result<String> = Result.failure(UnsupportedOperationException())
    override suspend fun retakePage(pageId: String, file: File): Result<Unit> = Result.failure(UnsupportedOperationException())
    override suspend fun updateEdits(pageId: String, edits: PageEdits) = Unit
    override suspend fun updatePageThumbnail(pageId: String, thumbnail: File) = Unit
    override suspend fun saveOcrResult(pageId: String, text: String?, language: String?, confidence: Int?, lines: List<OcrLine>, readToken: Long?): Boolean = true
    override fun beginOcrRead(pageId: String): Long = 0L
    override suspend fun saveEditedText(pageId: String, text: String?) = Unit
    override suspend fun saveEditedLines(pageId: String, lines: List<OcrLine>, flowText: String) = Unit
    override suspend fun splitPageInTwo(pageId: String, atFraction: Float): Result<String> = Result.failure(UnsupportedOperationException())
    override suspend fun undoSplit(leftPageId: String, rightPageId: String, previousCropQuad: String?): Result<Unit> = Result.success(Unit)
    override suspend fun splitRecovery(pageId: String): com.scanfi.app.core.data.repository.SplitRecovery? = null
    override suspend fun restorePreviousOcr(pageId: String) = Unit
    override suspend fun movePageTo(projectId: String, pageId: String, position: Int) = Unit
    override suspend fun movePage(projectId: String, pageId: String, delta: Int) = Unit
    override suspend fun deletePage(pageId: String) = Unit
}
