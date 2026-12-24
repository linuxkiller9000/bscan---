package com.scanfi.app.feature.projects

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.scanfi.app.core.data.repository.ProjectRepository
import com.scanfi.app.core.model.ScanProject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ProjectsUiState(
    val projects: List<ScanProject> = emptyList(),
    val isImporting: Boolean = false,
    val errorMessage: String? = null,
    /** Selected images that could not be read; the rest of the selection still imported. */
    val skippedImages: Int = 0,
    /** Images handled so far and the total, while an import is running. */
    val importDone: Int = 0,
    val importTotal: Int = 0,
    /** What he typed in the search field. */
    val query: String = "",
    /** Pages whose text contains the query, across every project. */
    val hits: List<com.scanfi.app.core.data.db.PageSearchRow> = emptyList(),
    val searching: Boolean = false,
    /** The last search could not run. Saying "no page contains that" would be a lie. */
    val searchFailed: Boolean = false,
)

class ProjectsViewModel(
    private val projectRepository: ProjectRepository,
) : ViewModel() {

    private val isImporting = MutableStateFlow(false)
    private val errorMessage = MutableStateFlow<String?>(null)
    private val skippedImages = MutableStateFlow(0)
    private val importProgress = MutableStateFlow(0 to 0)
    private val query = MutableStateFlow("")
    private val searching = MutableStateFlow(false)
    private val searchFailed = MutableStateFlow(false)
    private val hits = MutableStateFlow<List<com.scanfi.app.core.data.db.PageSearchRow>>(emptyList())

    init {
        // Search runs as he types, one query at a time: a new keystroke cancels the previous search.
        viewModelScope.launch {
            query
                .debounce(180)
                .distinctUntilChanged()
                .collectLatest { q ->
                    if (q.trim().length < 2) {
                        hits.value = emptyList()
                        searching.value = false
                        searchFailed.value = false
                    } else {
                        searching.value = true
                        searchFailed.value = false
                        try {
                            hits.value = projectRepository.searchPages(q.trim())
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            // A newer keystroke took over: let it own the state, do not report this one.
                            throw e
                        } catch (t: Throwable) {
                            hits.value = emptyList()
                            searchFailed.value = true
                        }
                        searching.value = false
                    }
                }
        }
    }

    fun setQuery(text: String) { query.value = text }

    val uiState: StateFlow<ProjectsUiState> = combine(
        projectRepository.observeAllProjects(),
        isImporting,
        errorMessage,
        skippedImages,
        importProgress,
        query,
        hits,
        searching,
        searchFailed,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        ProjectsUiState(
            projects = values[0] as List<com.scanfi.app.core.model.ScanProject>,
            isImporting = values[1] as Boolean,
            errorMessage = values[2] as String?,
            skippedImages = values[3] as Int,
            importDone = (values[4] as Pair<Int, Int>).first,
            importTotal = (values[4] as Pair<Int, Int>).second,
            query = values[5] as String,
            hits = values[6] as List<com.scanfi.app.core.data.db.PageSearchRow>,
            searching = values[7] as Boolean,
            searchFailed = values[8] as Boolean,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ProjectsUiState(),
    )

    fun importImages(
        uris: List<Uri>,
        fallbackErrorMessage: String,
        onProjectCreated: (String) -> Unit,
    ) {
        if (uris.isEmpty() || isImporting.value) return
        viewModelScope.launch {
            isImporting.value = true
            errorMessage.value = null
            skippedImages.value = 0
            importProgress.value = 0 to uris.size
            val result = projectRepository.importImagesAsNewProject(uris) { done, total ->
                importProgress.value = done to total
            }
            isImporting.value = false
            result.fold(
                onSuccess = { summary ->
                    skippedImages.value = summary.skipped
                    summary.projectId?.let(onProjectCreated)
                },
                onFailure = { err ->
                    errorMessage.value = err.localizedMessage?.takeIf { it.isNotBlank() }
                        ?: fallbackErrorMessage
                },
            )
        }
    }

    fun reportError(message: String) {
        errorMessage.value = message
    }

    fun renameProject(projectId: String, newName: String) {
        viewModelScope.launch {
            projectRepository.renameProject(projectId, newName)
        }
    }

    fun deleteProject(projectId: String) {
        viewModelScope.launch {
            projectRepository.deleteProject(projectId)
        }
    }

    fun dismissError() {
        errorMessage.value = null
        skippedImages.value = 0
    }

    companion object {
        fun factory(repository: ProjectRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return ProjectsViewModel(repository) as T
                }
            }
    }
}
