package com.bscan.app.feature.export

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bscan.app.AppContainer
import com.bscan.app.core.model.ScanProject
import com.bscan.app.export.PdfQuality
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

data class ExportUiState(
    val project: ScanProject? = null,
    val quality: PdfQuality = PdfQuality.BALANCED,
    val working: Boolean = false,
    val done: Int = 0,
    val total: Int = 0,
    val file: File? = null,
    val error: String? = null,
    /** Set when the failure has a reason the screen can say in the person's language. */
    val errorReason: com.bscan.app.export.ExportException.Reason? = null,
    val exportedPages: Int = 0,
    val skippedPages: Int = 0,
)

class ExportViewModel(private val projectId: String, private val container: AppContainer) : ViewModel() {
    private data class S(
        val quality: PdfQuality, val working: Boolean, val done: Int, val total: Int,
        val file: File?, val error: String?, val reason: com.bscan.app.export.ExportException.Reason?,
        val exported: Int, val skipped: Int,
    )

    private val s = MutableStateFlow(S(PdfQuality.BALANCED, false, 0, 0, null, null, null, 0, 0))
    private var job: Job? = null

    val state: StateFlow<ExportUiState> = combine(container.projectRepository.observeProject(projectId), s) { p, x ->
        ExportUiState(p, x.quality, x.working, x.done, x.total, x.file, x.error, x.reason, x.exported, x.skipped)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ExportUiState())

    val searchable: StateFlow<Boolean> = container.preferencesStore.searchablePdf

    fun setSearchable(enabled: Boolean) = container.preferencesStore.setSearchablePdf(enabled)

    fun setQuality(q: PdfQuality) { if (!s.value.working) s.value = s.value.copy(quality = q, file = null, error = null, reason = null, exported = 0, skipped = 0) }

    fun createPdf() {
        val project = state.value.project ?: return
        if (s.value.working) return
        job = viewModelScope.launch {
            s.value = s.value.copy(working = true, error = null, reason = null, file = null, done = 0, total = project.pages.size, exported = 0, skipped = 0)
            try {
                val result = container.pdfExporter.export(project, s.value.quality, container.preferencesStore.searchablePdf.value) { d, t -> s.value = s.value.copy(done = d, total = t) }
                s.value = s.value.copy(working = false, file = result.file, exported = result.pages, skipped = result.skipped)
            } catch (e: CancellationException) {
                s.value = s.value.copy(working = false); throw e
            } catch (t: Throwable) {
                val reason = (t as? com.bscan.app.export.ExportException)?.reason
                s.value = s.value.copy(working = false, error = t.localizedMessage ?: t.toString(), reason = reason)
            }
        }
    }

    fun reportError(msg: String) { s.value = s.value.copy(error = msg) }
    override fun onCleared() { job?.cancel() }
}
