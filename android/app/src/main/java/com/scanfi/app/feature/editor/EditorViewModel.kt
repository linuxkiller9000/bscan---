package com.scanfi.app.feature.editor

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scanfi.app.AppContainer
import com.scanfi.app.core.model.PageEdits
import com.scanfi.app.core.model.ScanPage
import com.scanfi.app.processing.PageRenderer
import com.scanfi.app.processing.Quad
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class EditorMode { PREVIEW, CROP }

data class EditorUiState(
    val loading: Boolean = true,
    val page: ScanPage? = null,
    val edits: PageEdits = PageEdits.NONE,
    val mode: EditorMode = EditorMode.PREVIEW,
    val cropDraft: Quad = Quad.FULL,
    val base: Bitmap? = null,            // oriented original, long edge <= EDIT_EDGE
    val preview: Bitmap? = null,         // edits applied
    val busy: Boolean = false,
    val message: String? = null,          // raw detail (an exception), shown as-is
    val messageRes: Int? = null,          // app-authored message, resolved from string resources
    val saved: Boolean = false,
    val canUndo: Boolean = false,
    /** True after a cut, while it can still be put back from here. */
    val splitUndoAvailable: Boolean = false,
    /** The pages either side of this one, so a chapter can be corrected without going back to the list. */
    val previousPageId: String? = null,
    val nextPageId: String? = null,
)

private const val UNDO_DEPTH = 8

/** Long edge of a library thumbnail: big enough to read the page shape, small enough to load a shelf of them. */
private const val THUMBNAIL_EDGE = 320

class EditorViewModel(
    private val projectId: String,
    private val pageId: String,
    private val container: AppContainer,
) : ViewModel() {

    private val _state = MutableStateFlow(EditorUiState())
    val state: StateFlow<EditorUiState> = _state.asStateFlow()

    /** One step back is enough to rescue a wrong drag; deeper history would need storage for little gain. */
    private val undoStack = ArrayDeque<PageEdits>()

    /** One save at a time, so a double tap cannot open two editors. */
    private val saveGate = com.scanfi.app.core.util.SingleFlight()
    private var renderJob: Job? = null
    private var geometryKey: Triple<Quad?, Boolean, Int>? = null
    private var geometryBitmap: Bitmap? = null

    init {
        viewModelScope.launch { loadPage() }
    }

    /** Loads the page, its edits and its bitmap. Called on open, and again after a cut or an undo of one. */
    private suspend fun loadPage() {
        try {
            val project = container.projectRepository.observeProject(projectId).first()
            val page = project?.pages?.firstOrNull { it.id == pageId }
            if (page == null) {
                _state.update { it.copy(loading = false, messageRes = com.scanfi.app.R.string.editor_page_missing) }
                return
            }
            val base = container.pageRenderer.decodeOriented(page.originalFilePath, EDIT_EDGE)
            val neighbours = com.scanfi.app.core.model.PageNeighbours.of(project.pages, pageId)
            _state.update {
                it.copy(
                    loading = false, page = page, edits = page.edits, base = base,
                    cropDraft = page.edits.crop ?: Quad.FULL,
                    previousPageId = neighbours.previousPageId, nextPageId = neighbours.nextPageId,
                )
            }
            rerender()
        } catch (t: Throwable) {
            _state.update { it.copy(loading = false, message = t.localizedMessage ?: t.toString()) }
        }
    }

    /**
     * Each half of a cut shows its own crop in the library, not the whole photo it came from. The thumbnail is
     * rendered from the page as it now stands, so the two halves look like the two pages they are.
     */
    private suspend fun refreshHalfThumbnails(newPageId: String?) {
        val ids = listOfNotNull(pageId, newPageId)
        runCatching {
            val project = container.projectRepository.observeProject(projectId).first() ?: return
            for (page in project.pages.filter { it.id in ids }) {
                val bitmap = container.pageRenderer.render(page.originalFilePath, page.edits, THUMBNAIL_EDGE)
                val file = container.fileManager.writeThumbnail(page.projectId, page.id, bitmap)
                container.projectRepository.updatePageThumbnail(page.id, file)
            }
        }
    }

    fun setMode(mode: EditorMode) = _state.update { it.copy(mode = mode) }

    fun clearMessage() = _state.update { it.copy(message = null) }

    fun edit(transform: (PageEdits) -> PageEdits) {
        rememberForUndo()
        _state.update { it.copy(edits = transform(it.edits)) }
        rerender()
    }

    private fun rememberForUndo() {
        undoStack.addLast(_state.value.edits)
        while (undoStack.size > UNDO_DEPTH) undoStack.removeFirst()
        _state.update { it.copy(canUndo = true) }
    }

    /** Put the edits back the way they were before the last change he made in this screen. */
    fun undo() {
        val previous = undoStack.removeLastOrNull() ?: return
        _state.update {
            it.copy(
                edits = previous,
                cropDraft = previous.crop ?: Quad.FULL,
                canUndo = undoStack.isNotEmpty(),
                mode = EditorMode.PREVIEW,
            )
        }
        rerender()
    }

    fun setCropDraft(q: Quad) = _state.update { it.copy(cropDraft = q) }

    fun resetCrop() = _state.update { it.copy(cropDraft = Quad.FULL) }

    fun applyCrop() {
        val q = _state.value.cropDraft
        edit { it.copy(crop = if (q.isFullFrame) null else q, aiDewarp = false) }
        setMode(EditorMode.PREVIEW)
    }

    fun setDewarp(enabled: Boolean) = edit {
        if (enabled) it.copy(aiDewarp = true, crop = null) else it.copy(aiDewarp = false)
    }

    fun resetAll() {
        rememberForUndo()
        _state.update { it.copy(edits = PageEdits.NONE, cropDraft = Quad.FULL) }
        rerender()
    }

    fun autoDetect(noneFoundMessage: String, guessMessage: String = noneFoundMessage) {
        val base = _state.value.base ?: return
        // A page that already has a crop is already cropped: running the model on the cropped image finds no page
        // boundary, because the page now fills the frame, and the old code then said "no edges found" over a page
        // he had just cropped himself. Keep his corners and say nothing.
        val existing = _state.value.edits.crop
        if (existing != null && !existing.isFullFrame) {
            _state.update { it.copy(busy = false, cropDraft = existing, message = null) }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            // The same router the camera asks, on the same downscaled grey frame. Before this the editor had its
            // own path to the old detector, so a page the model found in the camera could not be found here - the
            // app looked like it had lost the answer.
            val found = withContext(Dispatchers.Default) {
                val scale = 256f / maxOf(base.width, base.height)
                val w = (base.width * scale).toInt().coerceAtLeast(16)
                val h = (base.height * scale).toInt().coerceAtLeast(16)
                val small = android.graphics.Bitmap.createScaledBitmap(base, w, h, true)
                val px = IntArray(w * h)
                small.getPixels(px, 0, w, 0, 0, w, h)
                if (small !== base) small.recycle()
                container.boundaryRouter.detect(com.scanfi.app.processing.PixelOps.toGray(px), w, h)
            }
            _state.update {
                when (found) {
                    is com.scanfi.app.boundary.BoundaryResult.Found -> it.copy(
                        busy = false,
                        cropDraft = found.pages.first().quad,
                        message = it.message,
                    )
                    is com.scanfi.app.boundary.BoundaryResult.Unsure ->
                        it.copy(busy = false, message = noneFoundMessage)
                    com.scanfi.app.boundary.BoundaryResult.Unavailable ->
                        it.copy(busy = false, message = noneFoundMessage)
                }
            }
        }
    }

    private fun rerender() {
        val base = _state.value.base ?: return
        renderJob?.cancel()
        renderJob = viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            try {
                val edits = _state.value.edits
                val result = withContext(Dispatchers.Default) {
                    val key = Triple(edits.crop, edits.aiDewarp, edits.rotationDegrees)
                    val geo = if (key == geometryKey && geometryBitmap != null) geometryBitmap!! else {
                        val fresh = container.pageRenderer.geometry(base, edits.copy(filter = PageEdits.NONE.filter), EDIT_EDGE)
                        geometryBitmap = if (fresh === base) null else fresh
                        geometryKey = if (fresh === base) null else key
                        fresh
                    }
                    // applyColor works on a copy so the cached geometry stays untouched.
                    container.pageRenderer.applyColor(geo.copy(Bitmap.Config.ARGB_8888, true), edits)
                }
                _state.update { it.copy(preview = result, busy = false) }
            } catch (t: kotlinx.coroutines.CancellationException) {
                throw t
            } catch (t: Throwable) {
                // A failed flatten must not leave the page stuck: switch it off and say why.
                _state.update {
                    it.copy(busy = false, message = t.localizedMessage ?: t.toString(), edits = it.edits.copy(aiDewarp = false))
                }
                geometryKey = null
            }
        }
    }

    /** What the last cut did, so it can be undone while he is still on this page. */
    data class SplitRecord(val newPageId: String, val previousCrop: Quad?, val atFraction: Float)

    private var lastSplit: SplitRecord? = null

    /** True while the cut he just made can still be put back. */
    val canUndoSplit: Boolean get() = lastSplit != null

    /** Puts the page back together: the right-hand half goes, the crop and the text come back. */
    fun undoSplit() {
        val record = lastSplit ?: return
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, message = null, messageRes = null) }
        viewModelScope.launch {
            val result = container.projectRepository.undoSplit(pageId, record.newPageId, record.previousCrop?.serialize())
            lastSplit = null
            _state.update {
                it.copy(
                    busy = false,
                    splitUndoAvailable = false,
                    messageRes = if (result.isSuccess) com.scanfi.app.R.string.editor_split_undone
                    else com.scanfi.app.R.string.editor_split_failed,
                )
            }
            if (result.isSuccess) loadPage()
        }
    }

    /** Cut this page into two: an open book shot as one page becomes two pages. */
    fun splitInTwo(onDone: () -> Unit, atFraction: Float = 0.5f) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, message = null, messageRes = null) }
        viewModelScope.launch {
            val result = container.projectRepository.splitPageInTwo(pageId, atFraction)
            result.getOrNull()?.let { newPageId ->
                lastSplit = SplitRecord(newPageId, _state.value.edits.crop, atFraction)
            }
            val cut = result.isSuccess
            _state.update {
                it.copy(
                    busy = false,
                    messageRes = if (cut) com.scanfi.app.R.string.editor_split_done else com.scanfi.app.R.string.editor_split_failed,
                    splitUndoAvailable = cut,
                )
            }
            // Stay where he is and show the half he is now on, so the cut is undoable from here.
            if (cut) {
                loadPage()
                refreshHalfThumbnails(newPageId = result.getOrNull())
            }
        }
    }

    /**
     * Read this page again with the crop he just fixed, without touching the rest of the project. A wrong
     * crop is the biggest cause of wrong text, so the loop "fix the crop, see the text" is the one he needs.
     */
    fun readText() {
        val s = _state.value
        val page = s.page ?: return
        if (s.busy) return
        _state.update { it.copy(busy = true, message = null, messageRes = null) }
        viewModelScope.launch {
            try {
                // The crop on screen is what the reading must use.
                container.projectRepository.updateEdits(page.id, s.edits)
                // And if there is no crop and no page to find, there is nothing to read: the photo is not the
                // page, so it is not read and he is told why.
                val input = container.pageRenderer.prepareReading(
                    page.originalFilePath, s.edits, com.scanfi.app.processing.OcrPrepMode.AUTO_GRAY,
                )
                if (input is PageRenderer.OcrInput.NoPage) {
                    _state.update {
                        it.copy(busy = false, messageRes = com.scanfi.app.R.string.editor_no_page)
                    }
                    return@launch
                }
                val bitmap = (input as PageRenderer.OcrInput.Ready).bitmap
                val readToken = container.projectRepository.beginOcrRead(page.id)
                try {
                    val result = container.ocrEngine(com.scanfi.app.ocr.OcrEngineChoice.PADDLE).recognize(
                        bitmap,
                        com.scanfi.app.ocr.OcrLanguageChoice.ARABIC_ENGLISH,
                        com.scanfi.app.ocr.PaddleScript.AUTO,
                        container.preferencesStore.preferences.value.ocrSpeed,
                        container.preferencesStore.preferences.value.keepShortReadings,
                    ) {}
                    val saved = container.projectRepository.saveOcrResult(
                        page.id, result.text, com.scanfi.app.ocr.OcrEngineChoice.PADDLE.tag,
                        result.confidence, result.lines, readToken,
                    )
                    // His corrections are never overwritten by a fresh reading, so say that plainly: the
                    // screen will still show his text, and the new reading sits underneath it.
                    val keptCorrections = page.editedText != null
                    _state.update {
                        it.copy(
                            busy = false,
                            messageRes = when {
                                !saved -> com.scanfi.app.R.string.editor_read_superseded
                                keptCorrections -> com.scanfi.app.R.string.editor_read_kept_corrections
                                else -> com.scanfi.app.R.string.editor_read_done
                            },
                        )
                    }
                } finally {
                    bitmap.recycle()
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (t: Throwable) {
                _state.update { it.copy(busy = false, messageRes = com.scanfi.app.R.string.editor_read_failed, message = t.localizedMessage) }
            }
        }
    }

    /**
     * Saves this page and then opens another one. Leaving without saving would drop the crop or rotation he just
     * made, so the move goes through the same path as Save.
     */
    fun saveThenOpen(targetPageId: String, open: (String) -> Unit) = save { open(targetPageId) }

    fun save(onDone: () -> Unit) {
        val s = _state.value
        val page = s.page ?: return
        // Taken here, in the click handler's own call, not inside the coroutine: a double tap arrives before the
        // next frame, so a state flag alone would let both taps through.
        if (!saveGate.tryHold()) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                container.projectRepository.updateEdits(page.id, s.edits)
                // Fresh thumbnail so lists show the edited result.
                val preview = s.preview
                if (preview != null) {
                    val scale = 420f / maxOf(preview.width, preview.height)
                    val thumb = withContext(Dispatchers.Default) {
                        Bitmap.createScaledBitmap(preview, (preview.width * scale).toInt().coerceAtLeast(1), (preview.height * scale).toInt().coerceAtLeast(1), true)
                    }
                    val file = container.fileManager.writeThumbnail(projectId, page.id, thumb)
                    container.projectRepository.updatePageThumbnail(page.id, file)
                }
                _state.update { it.copy(busy = false, saved = true) }
                onDone()
            } catch (t: Throwable) {
                _state.update { it.copy(busy = false, message = t.localizedMessage ?: t.toString()) }
            } finally {
                saveGate.release()
            }
        }
    }
}

private const val EDIT_EDGE = 1600
