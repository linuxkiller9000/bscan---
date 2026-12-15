package com.bscan.app.feature.importmedia

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.bscan.app.core.data.preferences.PreferencesStore
import com.bscan.app.core.data.repository.ProjectRepository
import com.bscan.app.core.model.PreviewResolutionCap
import com.bscan.app.core.model.ScanProject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ImportedPreviewUiState(
    val project: ScanProject? = null,
    val selectedPageIndex: Int = 0,
    val previewMaxEdgePx: Int = PreviewResolutionCap.BALANCED.maxLongEdgePx,
    val isLoading: Boolean = true,
    val isAddingPages: Boolean = false,
    val errorMessage: String? = null,
    /** Selected images that could not be read; the rest of the selection still imported. */
    val skippedImages: Int = 0,
    /** Images handled so far and the total, while pages are being added. */
    val importDone: Int = 0,
    val importTotal: Int = 0,
)

class ImportedPreviewViewModel(
    private val projectId: String,
    private val projectRepository: ProjectRepository,
    preferencesStore: PreferencesStore,
) : ViewModel() {

    private val selectedPageIndex = MutableStateFlow(0)
    private val isAddingPages = MutableStateFlow(false)
    private val errorMessage = MutableStateFlow<String?>(null)
    private val skippedImages = MutableStateFlow(0)
    private val importProgress = MutableStateFlow(0 to 0)

    val uiState: StateFlow<ImportedPreviewUiState> = combine(
        combine(
            projectRepository.observeProject(projectId),
            selectedPageIndex,
            preferencesStore.preferences,
            isAddingPages,
            errorMessage,
        ) { project, pageIdx, prefs, adding, error ->
            val safeIndex = if (project == null || project.pages.isEmpty()) {
                0
            } else {
                pageIdx.coerceIn(0, project.pages.lastIndex)
            }
            ImportedPreviewUiState(
                project = project,
                selectedPageIndex = safeIndex,
                previewMaxEdgePx = prefs.previewResolutionCap.maxLongEdgePx,
                isLoading = false,
                isAddingPages = adding,
                errorMessage = error,
            )
        },
        combine(skippedImages, importProgress) { skipped, progress -> skipped to progress },
    ) { base, extra ->
        base.copy(skippedImages = extra.first, importDone = extra.second.first, importTotal = extra.second.second)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ImportedPreviewUiState(isLoading = true),
    )

    fun selectPage(index: Int) {
        selectedPageIndex.value = index.coerceAtLeast(0)
    }

    fun addPages(uris: List<Uri>, fallbackErrorMessage: String) {
        if (uris.isEmpty() || isAddingPages.value) return
        viewModelScope.launch {
            isAddingPages.value = true
            errorMessage.value = null
            skippedImages.value = 0
            importProgress.value = 0 to uris.size
            val previousCount = uiState.value.project?.pages?.size ?: 0
            val result = projectRepository.addImagesToProject(projectId, uris) { done, total ->
                importProgress.value = done to total
            }
            isAddingPages.value = false
            result.fold(
                onSuccess = { summary ->
                    skippedImages.value = summary.skipped
                    if (summary.imported > 0) {
                        selectedPageIndex.value = previousCount
                    }
                },
                onFailure = { err ->
                    errorMessage.value = err.localizedMessage?.takeIf { it.isNotBlank() }
                        ?: fallbackErrorMessage
                },
            )
        }
    }

    /** Puts one page at a 1-based position and keeps it selected, so the list does not jump elsewhere. */
    fun movePageTo(pageId: String, position: Int) {
        viewModelScope.launch {
            projectRepository.movePageTo(projectId, pageId, position)
            selectedPageIndex.value = (position - 1).coerceAtLeast(0)
        }
    }

    fun movePage(pageId: String, delta: Int) {
        viewModelScope.launch {
            projectRepository.movePage(projectId, pageId, delta)
            selectedPageIndex.value = (selectedPageIndex.value + delta).coerceAtLeast(0)
        }
    }

    fun deletePage(pageId: String) {
        viewModelScope.launch {
            projectRepository.deletePage(pageId)
            // Keep the same position: the next page moves into the deleted one's place.
            // The upper bound is clamped where the list is read.
            selectedPageIndex.value = selectedPageIndex.value.coerceAtLeast(0)
        }
    }

    fun dismissError() {
        errorMessage.value = null
        skippedImages.value = 0
    }

    companion object {
        fun factory(
            projectId: String,
            repository: ProjectRepository,
            preferencesStore: PreferencesStore,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ImportedPreviewViewModel(projectId, repository, preferencesStore) as T
            }
        }
    }
}
