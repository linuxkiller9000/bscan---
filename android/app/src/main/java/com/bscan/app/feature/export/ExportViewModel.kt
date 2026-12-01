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
)

class ExportViewModel(private val projectId: String, private val container: AppContainer) : ViewModel() {
    private data class S(val quality: PdfQuality, val working: Boolean, val done: Int, val total: Int, val file: File?, val error: String?)

    private val s = MutableStateFlow(S(PdfQuality.BALANCED, false, 0, 0, null, null))
    private var job: Job? = null

    val state: StateFlow<ExportUiState> = combine(container.projectRepository.observeProject(projectId), s) { p, x ->
        ExportUiState(p, x.quality, x.working, x.done, x.total, x.file, x.error)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ExportUiState())

    fun setQuality(q: PdfQuality) { if (!s.value.working) s.value = s.value.copy(quality = q, file = null) }

    fun createPdf() {
        val project = state.value.project ?: return
        if (s.value.working) return
        job = viewModelScope.launch {
            s.value = s.value.copy(working = true, error = null, file = null, done = 0, total = project.pages.size)
            try {
                val file = container.pdfExporter.export(project, s.value.quality) { d, t -> s.value = s.value.copy(done = d, total = t) }
                s.value = s.value.copy(working = false, file = file)
            } catch (e: CancellationException) {
                s.value = s.value.copy(working = false); throw e
            } catch (t: Throwable) {
                s.value = s.value.copy(working = false, error = t.localizedMessage ?: t.toString())
            }
        }
    }

    fun reportError(msg: String) { s.value = s.value.copy(error = msg) }
    override fun onCleared() { job?.cancel() }
}
