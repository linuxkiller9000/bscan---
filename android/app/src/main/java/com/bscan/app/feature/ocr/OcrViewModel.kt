package com.bscan.app.feature.ocr

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bscan.app.AppContainer
import com.bscan.app.core.model.ScanProject
import com.bscan.app.ocr.OcrEngineChoice
import com.bscan.app.ocr.OcrLanguageChoice
import com.bscan.app.ocr.PaddleScript
import com.bscan.app.core.model.DocumentStyle
import com.bscan.app.processing.OcrPrepMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

data class OcrUiState(
    val project: ScanProject? = null,
    val language: OcrLanguageChoice = OcrLanguageChoice.ARABIC_ENGLISH,
    val prep: OcrPrepMode = OcrPrepMode.AUTO_GRAY,
    val engine: OcrEngineChoice = OcrEngineChoice.PADDLE,
    val script: PaddleScript = PaddleScript.AUTO,
    val usedAutoCrop: Boolean? = null,
    val running: Boolean = false,
    val currentPageNumber: Int = 0,
    val totalPages: Int = 0,
    val percent: Int = 0,
    val error: String? = null,
    val style: DocumentStyle = DocumentStyle(),
    val exportFile: java.io.File? = null,
    val exporting: Boolean = false,
    val exportError: String? = null,
    val failedPages: Int = 0,
    /** Time the last page took (preparation plus recognition), and the time the whole run took. */
    val lastPageMs: Long = 0,
    val lastPageNumber: Int = 0,
    val runTotalMs: Long = 0,
)

/** [onlyPageId] null means every page of the project. */
class OcrViewModel(
    private val projectId: String,
    private val onlyPageId: String?,
    private val container: AppContainer,
) : ViewModel() {

    private data class Run(
        val language: OcrLanguageChoice,
        val prep: OcrPrepMode,
        val engine: OcrEngineChoice,
        val script: PaddleScript,
        val autoCrop: Boolean?,
        val running: Boolean,
        val page: Int,
        val total: Int,
        val percent: Int,
        val error: String?,
        val failedPages: Int = 0,
        val lastPageMs: Long = 0,
        val lastPageNumber: Int = 0,
        val runTotalMs: Long = 0,
    )

    private val run = MutableStateFlow(Run(OcrLanguageChoice.ARABIC_ENGLISH, OcrPrepMode.AUTO_GRAY, OcrEngineChoice.PADDLE, PaddleScript.AUTO, null, false, 0, 0, 0, null, 0))
    private var job: Job? = null

    private data class ExportState(val file: java.io.File? = null, val busy: Boolean = false, val error: String? = null)

    private val exportState = MutableStateFlow(ExportState())

    val state: StateFlow<OcrUiState> = combine(
        container.projectRepository.observeProject(projectId),
        combine(run, container.preferencesStore.documentStyle) { r, style -> r to style },
        exportState,
    ) { project, pair, ex ->
        val (r, style) = pair
        OcrUiState(
            project, r.language, r.prep, r.engine, r.script, r.autoCrop, r.running, r.page, r.total,
            r.percent, r.error, style, ex.file, ex.busy, ex.error, r.failedPages,
            r.lastPageMs, r.lastPageNumber, r.runTotalMs,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), OcrUiState())

    init { run.value = run.value.copy(script = container.preferencesStore.paddleScript.value) }

    val onlyPage: String? get() = onlyPageId

    fun setStyle(style: DocumentStyle) = container.preferencesStore.setDocumentStyle(style)

    /** Saves the user's correction for one page. The raw OCR text is untouched. */
    fun editPage(pageId: String, text: String) {
        viewModelScope.launch {
            container.projectRepository.saveEditedText(pageId, text)
            exportState.value = exportState.value.copy(file = null)
        }
    }

    /** Throws the correction away and shows the original OCR result again. */
    /** Swaps the engine text back to the result the page had before the last run. */
    /** The lines same layout is allowed to draw for a page, or null when it must show flow text. */
    private fun sameLayoutLines(page: com.bscan.app.core.model.ScanPage): List<com.bscan.app.ocr.OcrLine>? =
        com.bscan.app.core.model.SameLayoutSource.lines(page.ocrLines, page.editedLines, page.editedText, page.ocrText)

    /** A correction made in same layout: the line keeps its place, only its words change. */
    fun editLine(pageId: String, index: Int, text: String) {
        val page = state.value.project?.pages?.firstOrNull { it.id == pageId } ?: return
        val current = sameLayoutLines(page) ?: page.ocrLines
        if (index !in current.indices) return
        val updated = current.toMutableList()
        updated[index] = updated[index].copy(text = text)
        persistLines(pageId, updated)
    }

    /** A new line goes below the last one, in flow: same layout cannot invent a place on the scan. */
    fun addLine(pageId: String, text: String) {
        if (text.isBlank()) return
        val page = state.value.project?.pages?.firstOrNull { it.id == pageId } ?: return
        val current = sameLayoutLines(page) ?: page.ocrLines
        persistLines(pageId, current + com.bscan.app.core.model.SameLayoutAppend.line(current, text))
    }

    private fun persistLines(pageId: String, lines: List<com.bscan.app.ocr.OcrLine>) {
        viewModelScope.launch {
            // The flow text follows the lines, so switching to Flow text shows the same words.
            container.projectRepository.saveEditedLines(pageId, lines, lines.joinToString("\n") { it.text })
            exportState.value = exportState.value.copy(file = null)
        }
    }

    fun restorePrevious(pageId: String) {
        viewModelScope.launch {
            container.projectRepository.restorePreviousOcr(pageId)
            exportState.value = exportState.value.copy(file = null)
        }
    }

    fun resetPage(pageId: String) {
        viewModelScope.launch { container.projectRepository.saveEditedText(pageId, null) }
    }

    /** Writes the formatted document (current template) to a PDF in the app's exports folder. */
    fun exportPdf() {
        val ui = state.value
        val pages = ui.project?.pages.orEmpty().filter { onlyPageId == null || it.id == onlyPageId }
        val texts = pages.map { it.displayText.orEmpty() }
        if (texts.all { it.isBlank() }) return
        exportState.value = ExportState(busy = true)
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val file = java.io.File(container.fileManager.exportsDir, "BScan-text-${System.currentTimeMillis()}.pdf")
                    com.bscan.app.export.TextDocumentPdf.write(
                        pages.map { page ->
                            com.bscan.app.export.TextDocumentPdf.TextPage(
                                text = page.displayText.orEmpty(),
                                lines = page.ocrLines,
                                aspect = if (page.heightPx > 0) page.widthPx.toFloat() / page.heightPx else 1f / 1.414f,
                            )
                        },
                        container.preferencesStore.documentStyle.value,
                        file,
                    )
                    file
                }
            }.fold(
                onSuccess = { exportState.value = ExportState(file = it) },
                onFailure = { exportState.value = ExportState(error = it.localizedMessage ?: it.toString()) },
            )
        }
    }

    fun dismissExport() { exportState.value = ExportState() }

    fun setLanguage(l: OcrLanguageChoice) { if (!run.value.running) run.value = run.value.copy(language = l) }

    fun setEngine(e: OcrEngineChoice) { if (!run.value.running) run.value = run.value.copy(engine = e) }

    fun setScript(s: PaddleScript) {
        if (run.value.running) return
        run.value = run.value.copy(script = s)
        container.preferencesStore.setPaddleScript(s)
    }

    fun setPrep(m: OcrPrepMode) { if (!run.value.running) run.value = run.value.copy(prep = m) }

    fun dismissError() { run.value = run.value.copy(error = null) }

    fun start() {
        if (run.value.running) return
        val project = state.value.project ?: return
        val pages = project.pages.filter { onlyPageId == null || it.id == onlyPageId }
        if (pages.isEmpty()) return
        val language = run.value.language
        job = viewModelScope.launch {
            run.value = run.value.copy(
                running = true, error = null, total = pages.size, page = 1, percent = 0, failedPages = 0,
                lastPageMs = 0, lastPageNumber = 0, runTotalMs = 0,
            )
            val speed = container.preferencesStore.preferences.value.ocrSpeed
            val runStarted = android.os.SystemClock.elapsedRealtime()
            // Two pages in flight. Measured on the harness (one core, ten pages): one page at a time took
            // 76.4 s, two pages at once with two threads each took 54.1 s, and the text was identical line
            // for line. The phone has eight cores, so the gain there should be at least this. The gate is
            // what keeps memory flat: at most two prepared bitmaps and two sets of OCR sessions exist at any
            // moment, and each page's bitmap is recycled as soon as it is read.
            val gate = Semaphore(PARALLEL_PAGES)
            val done = java.util.concurrent.atomic.AtomicInteger(0)
            val failed = java.util.concurrent.atomic.AtomicInteger(0)
            try {
                coroutineScope {
                    pages.forEach { page ->
                        launch {
                            gate.withPermit {
                                val pageStarted = android.os.SystemClock.elapsedRealtime()
                                // One unreadable page (its file was deleted, the image is corrupt) must not
                                // end the run for the pages after it: count it and keep going.
                                try {
                                    // OCR sees the page the way the user edited it (crop, flatten, B&W),
                                    // at a size Tesseract likes.
                                    val prepared = container.pageRenderer.prepareForOcr(
                                        page.originalFilePath, page.edits, run.value.prep,
                                    )
                                    val bitmap = prepared.bitmap
                                    run.value = run.value.copy(autoCrop = prepared.autoCropped)
                                    try {
                                        val engine = run.value.engine
                                        val result = container.ocrEngine(engine).recognize(
                                            bitmap, language, run.value.script, speed,
                                        ) { p -> run.value = run.value.copy(percent = p) }
                                        container.projectRepository.saveOcrResult(
                                            page.id, result.text,
                                            if (engine == OcrEngineChoice.PADDLE) OcrEngineChoice.PADDLE.tag else language.tessCode,
                                            result.confidence, result.lines,
                                        )
                                    } finally {
                                        bitmap.recycle()
                                    }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (t: Throwable) {
                                    failed.incrementAndGet()
                                } finally {
                                    // What the page cost him, preparation included: that is the number he feels.
                                    val finished = done.incrementAndGet()
                                    run.value = run.value.copy(
                                        page = (finished + 1).coerceAtMost(pages.size),
                                        lastPageMs = android.os.SystemClock.elapsedRealtime() - pageStarted,
                                        lastPageNumber = finished,
                                    )
                                }
                            }
                        }
                    }
                }
                run.value = run.value.copy(
                    running = false, percent = 100, failedPages = failed.get(),
                    runTotalMs = android.os.SystemClock.elapsedRealtime() - runStarted,
                )
            } catch (e: CancellationException) {
                run.value = run.value.copy(running = false)
                throw e
            } catch (t: Throwable) {
                run.value = run.value.copy(running = false, error = t.localizedMessage ?: t.toString())
            }
        }
    }

    fun cancel() { job?.cancel() }

    private companion object {
        /** Pages read at the same time. Two is what the harness measurement supports; more needs more memory. */
        const val PARALLEL_PAGES = 2
    }

    override fun onCleared() { job?.cancel() }
}
