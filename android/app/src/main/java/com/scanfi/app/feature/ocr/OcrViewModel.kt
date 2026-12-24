package com.scanfi.app.feature.ocr

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scanfi.app.AppContainer
import com.scanfi.app.core.model.ScanProject
import com.scanfi.app.ocr.OcrEngineChoice
import com.scanfi.app.ocr.OcrLanguageChoice
import com.scanfi.app.ocr.PaddleScript
import com.scanfi.app.core.model.DocumentStyle
import com.scanfi.app.processing.PageRenderer
import com.scanfi.app.processing.OcrPrepMode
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
    val cropSource: com.scanfi.app.processing.PageRenderer.CropSource? = null,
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
    /** Reading only the pages that have no text yet, which is what the card's line asks for. */
    val unreadOnly: Boolean = false,
    /** How many pages this run would actually read, so the screen can say when there is nothing to do. */
    val pagesInScope: Int = 0,
)

/** [onlyPageId] null means every page of the project. */
class OcrViewModel(
    private val projectId: String,
    private val onlyPageId: String?,
    private val container: AppContainer,
    unreadOnly: Boolean = false,
) : ViewModel() {

    private data class Run(
        val language: OcrLanguageChoice,
        val prep: OcrPrepMode,
        val engine: OcrEngineChoice,
        val script: PaddleScript,
        val cropSource: com.scanfi.app.processing.PageRenderer.CropSource?,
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
    private val unreadOnlyState = MutableStateFlow(unreadOnly)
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
            project, r.language, r.prep, r.engine, r.script, r.cropSource, r.running, r.page, r.total,
            r.percent, r.error, style, ex.file, ex.busy, ex.error, r.failedPages,
            r.lastPageMs, r.lastPageNumber, r.runTotalMs, unreadOnlyState.value,
            project?.let { pagesToRead(it, unreadOnlyState.value, onlyPageId).size } ?: 0,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), OcrUiState())

    init { run.value = run.value.copy(script = container.preferencesStore.paddleScript.value) }

    val onlyPage: String? get() = onlyPageId

    /**
     * Which pages this run reads. With [unreadOnly] set, only the pages nobody has read: no engine text and no
     * correction of his. That is the difference between filling three holes and re-reading a forty-page chapter.
     */
    internal fun pagesToRead(project: com.scanfi.app.core.model.ScanProject): List<com.scanfi.app.core.model.ScanPage> =
        com.scanfi.app.feature.ocr.pagesToRead(project, unreadOnlyState.value, onlyPageId)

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
    private fun sameLayoutLines(page: com.scanfi.app.core.model.ScanPage): List<com.scanfi.app.ocr.OcrLine>? =
        com.scanfi.app.core.model.SameLayoutSource.lines(page.ocrLines, page.editedLines, page.editedText, page.ocrText)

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
        persistLines(pageId, current + com.scanfi.app.core.model.SameLayoutAppend.line(current, text))
    }

    private fun persistLines(pageId: String, lines: List<com.scanfi.app.ocr.OcrLine>) {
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
                    com.scanfi.app.export.TextDocumentPdf.write(
                        pages.map { page ->
                            com.scanfi.app.export.TextDocumentPdf.TextPage(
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

    /** Reads only what is missing, or everything again. */
    fun setUnreadOnly(value: Boolean) {
        if (run.value.running) return
        unreadOnlyState.value = value
    }

    fun start() {
        if (run.value.running) return
        val project = state.value.project ?: return
        val pages = pagesToRead(project)
        if (pages.isEmpty()) return
        val language = run.value.language
        job = viewModelScope.launch {
            run.value = run.value.copy(
                running = true, error = null, total = pages.size, page = 1, percent = 0, failedPages = 0,
                lastPageMs = 0, lastPageNumber = 0, runTotalMs = 0,
            )
            val speed = container.preferencesStore.preferences.value.ocrSpeed
            val runStarted = android.os.SystemClock.elapsedRealtime()
            // Pages nobody could find a page in: they keep no text, and the run says which ones and why.
            val notRead = java.util.Collections.synchronizedList(mutableListOf<Pair<Int, com.scanfi.app.processing.CropReason?>>())
            // Two pages in flight: see PageRun for the measurement behind the number.
            val failed = try {
                PageRun(PARALLEL_PAGES).run(
                    items = pages.indices.toList(),
                    onPageStart = { index -> run.value = run.value.copy(page = index + 1, percent = 0) },
                ) { index ->
                    val page = pages[index]
                    val pageStarted = android.os.SystemClock.elapsedRealtime()
                    try {
                        // OCR sees the page the way the user edited it (crop, flatten, B&W), at a size
                        // Tesseract likes - and only if there is a page to see. The whole photograph is not the
                        // page: reading it put the header, the table and everything else in shot into his text.
                        val input = container.pageRenderer.prepareReading(
                            page.originalFilePath, page.edits, run.value.prep,
                        )
                        if (input is PageRenderer.OcrInput.NoPage) {
                            notRead.add((page.pageOrder + 1) to input.reason)
                        } else {
                        val prepared = input as PageRenderer.OcrInput.Ready
                        val bitmap = prepared.bitmap
                        run.value = run.value.copy(cropSource = prepared.source)
                        try {
                            val engine = run.value.engine
                            val result = container.ocrEngine(engine).recognize(
                                bitmap, language, run.value.script, speed,
                                container.preferencesStore.preferences.value.keepShortReadings,
                            ) { p -> run.value = run.value.copy(percent = p) }
                            container.projectRepository.saveOcrResult(
                                page.id, result.text,
                                if (engine == OcrEngineChoice.PADDLE) OcrEngineChoice.PADDLE.tag else language.tessCode,
                                result.confidence, result.lines,
                            )
                        } finally {
                            bitmap.recycle()
                        }
                        }
                    } finally {
                        // What the page cost him, preparation included: that is the number he feels.
                        run.value = run.value.copy(
                            lastPageMs = android.os.SystemClock.elapsedRealtime() - pageStarted,
                            lastPageNumber = index + 1,
                        )
                    }
                }
            } catch (e: CancellationException) {
                run.value = run.value.copy(running = false)
                throw e
            } catch (t: Throwable) {
                run.value = run.value.copy(running = false, error = t.localizedMessage ?: t.toString())
                return@launch
            }
            val skipped = notRead.toList()
            run.value = run.value.copy(
                running = false, percent = 100, failedPages = failed + skipped.size,
                runTotalMs = android.os.SystemClock.elapsedRealtime() - runStarted,
                error = if (skipped.isEmpty()) run.value.error else noPageMessage(skipped),
            )
        }
    }

    fun cancel() { job?.cancel() }

    /**
     * What he is told when a page was not read. It names the pages, says plainly that the frame was not read, and
     * says what to do: the corners. The alternative - reading the photograph and showing the result as the page's
     * text - is what produced two words at 44% from a picture of a header and a table.
     */
    private fun noPageMessage(skipped: List<Pair<Int, com.scanfi.app.processing.CropReason?>>): String {
        val ctx = container.messagesContext
        val numbers = skipped.map { it.first }.sorted().joinToString(", ")
        val why = when (skipped.firstNotNullOfOrNull { it.second }) {
            com.scanfi.app.processing.CropReason.PAGE_OUT_OF_FRAME -> ctx.getString(com.scanfi.app.R.string.ocr_no_page_out_of_frame)
            com.scanfi.app.processing.CropReason.FACING_PAGE -> ctx.getString(com.scanfi.app.R.string.ocr_no_page_facing_page)
            com.scanfi.app.processing.CropReason.TOO_DARK -> ctx.getString(com.scanfi.app.R.string.ocr_no_page_too_dark)
            else -> ctx.getString(com.scanfi.app.R.string.ocr_no_page_not_found)
        }
        return ctx.getString(com.scanfi.app.R.string.ocr_no_page, numbers, why)
    }

    private companion object {
        /** Pages read at the same time. Two is what the harness measurement supports; more needs more memory. */
        const val PARALLEL_PAGES = 2
    }

    override fun onCleared() { job?.cancel() }
}
