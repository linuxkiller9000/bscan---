package com.bscan.app.feature.projects

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.bscan.app.core.data.repository.ProjectRepository
import com.bscan.app.core.model.ScanProject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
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
)

class ProjectsViewModel(
    private val projectRepository: ProjectRepository,
) : ViewModel() {

    private val isImporting = MutableStateFlow(false)
    private val errorMessage = MutableStateFlow<String?>(null)
    private val skippedImages = MutableStateFlow(0)
    private val importProgress = MutableStateFlow(0 to 0)

    val uiState: StateFlow<ProjectsUiState> = combine(
        projectRepository.observeAllProjects(),
        isImporting,
        errorMessage,
        skippedImages,
        importProgress,
    ) { projects, importing, error, skipped, progress ->
        ProjectsUiState(
            projects = projects,
            isImporting = importing,
            errorMessage = error,
            skippedImages = skipped,
            importDone = progress.first,
            importTotal = progress.second,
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
