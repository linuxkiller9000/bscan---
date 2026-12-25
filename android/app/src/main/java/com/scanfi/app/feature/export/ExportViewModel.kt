package com.scanfi.app.feature.export

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scanfi.app.AppContainer
import com.scanfi.app.core.model.ScanProject
import com.scanfi.app.export.PdfQuality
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
    // High by default: at Balanced an A4 page exports at about 150 dpi, which is the difference between a scan he
    // can read and mush. Bigger files, and that is the trade he would choose for study pages.
    val quality: PdfQuality = com.scanfi.app.export.DEFAULT_PDF_QUALITY,
    val working: Boolean = false,
    val done: Int = 0,
    val total: Int = 0,
    val file: File? = null,
    val error: String? = null,
    /** Set when the failure has a reason the screen can say in the person's language. */
    val errorReason: com.scanfi.app.export.ExportException.Reason? = null,
    val exportedPages: Int = 0,
    val skippedPages: Int = 0,
    /** Which pages this export covers, 1-based, in project order. */
    val range: com.scanfi.app.export.PageRange = com.scanfi.app.export.PageRange(1, 1),
)

class ExportViewModel(private val projectId: String, private val container: AppContainer) : ViewModel() {
    private data class S(
        val quality: PdfQuality, val working: Boolean, val done: Int, val total: Int,
        val file: File?, val error: String?, val reason: com.scanfi.app.export.ExportException.Reason?,
        val exported: Int, val skipped: Int,
        val range: com.scanfi.app.export.PageRange?,
    )

    // Null until he picks one: the default export is the whole project, never page one.
    // The state the screen and the export actually read. Same symbol as the placeholder above, so the two cannot
    // disagree again.
    private val s = MutableStateFlow(
        S(com.scanfi.app.export.DEFAULT_PDF_QUALITY, false, 0, 0, null, null, null, 0, 0, null),
    )
    private var job: Job? = null

    /** One export at a time, so a double tap cannot write the same file twice. */
    private val exportGate = com.scanfi.app.core.util.SingleFlight()

    val state: StateFlow<ExportUiState> = combine(container.projectRepository.observeProject(projectId), s) { p, x ->
        // A range set before the project was loaded (or after pages were removed) is kept inside the project.
        val count = p?.pages?.size ?: 0
        val range = com.scanfi.app.export.PageRange.resolve(x.range, count)
        ExportUiState(
            p, x.quality, x.working, x.done, x.total, x.file, x.error, x.reason, x.exported, x.skipped, range,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ExportUiState())

    val searchable: StateFlow<Boolean> = container.preferencesStore.searchablePdf

    fun setSearchable(enabled: Boolean) = container.preferencesStore.setSearchablePdf(enabled)

    fun setQuality(q: PdfQuality) { if (!s.value.working) s.value = s.value.copy(quality = q, file = null, error = null, reason = null, exported = 0, skipped = 0) }

    /** Moves one end of the range. Both ends are kept inside the project and the right way round. */
    fun setRange(from: Int, to: Int) {
        if (s.value.working) return
        val count = state.value.project?.pages?.size ?: 0
        if (count <= 0) return
        s.value = s.value.copy(
            range = com.scanfi.app.export.PageRange.clamp(from, to, count), file = null, error = null, reason = null,
        )
    }

    fun createPdf() {
        val project = state.value.project ?: return
        // Taken here, not inside the coroutine: two taps before the next frame would otherwise start two exports
        // of the same project writing the same file.
        if (!exportGate.tryHold()) return
        val range = state.value.range
        s.value = s.value.copy(working = true, error = null, reason = null, file = null, done = 0, total = range.count(project.pages.size), exported = 0, skipped = 0)
        job = viewModelScope.launch {
            try {
                val result = container.pdfExporter.export(project, s.value.quality, container.preferencesStore.searchablePdf.value, range) { d, t -> s.value = s.value.copy(done = d, total = t) }
                s.value = s.value.copy(working = false, file = result.file, exported = result.pages, skipped = result.skipped)
            } catch (e: CancellationException) {
                s.value = s.value.copy(working = false); throw e
            } catch (t: Throwable) {
                val reason = (t as? com.scanfi.app.export.ExportException)?.reason
                s.value = s.value.copy(working = false, error = t.localizedMessage ?: t.toString(), reason = reason)
            } finally {
                exportGate.release()
            }
        }
    }

    fun reportError(msg: String) { s.value = s.value.copy(error = msg) }
    override fun onCleared() { job?.cancel() }
}
