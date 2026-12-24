package com.scanfi.app.feature.flow

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.scanfi.app.AppContainer
import com.scanfi.app.core.model.PageEdits
import com.scanfi.app.core.model.ScanPage
import com.scanfi.app.ocr.OcrEngineChoice
import com.scanfi.app.ocr.OcrLanguageChoice
import com.scanfi.app.ocr.PaddleScript
import com.scanfi.app.processing.OcrPrepMode
import com.scanfi.app.processing.PageRenderer
import com.scanfi.app.processing.Quad
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The state of one page going through the flow: the corners step and the page step.
 *
 * It exists so those two screens can be one decision each. The corners step needs the picture and the crop; the
 * page step needs the text. Nothing else is passed between them, and neither screen knows about filters, models
 * or settings.
 */
data class ScanFlowState(
    val pageId: String? = null,
    val pageNumber: Int = 1,
    val pageCount: Int = 1,
    val image: ImageBitmap? = null,
    val corners: Quad = Quad.FULL,
    val text: String = "",
    val confidence: Int? = null,
    val reading: Boolean = false,
    val saved: Boolean = false,
    val error: String? = null,
)

class ScanFlowViewModel(
    private val projectId: String,
    private val container: AppContainer,
    /** A page to open directly; null means the newest page of the project, which is what a fresh shot is. */
    private val fixedPageId: String? = null,
) : ViewModel() {

    private val _state = MutableStateFlow(ScanFlowState())
    val state: StateFlow<ScanFlowState> = _state.asStateFlow()

    private var loaded = false

    /** Loads the page once: its picture for the corners step, its crop, and whatever text it already has. */
    fun load() {
        if (loaded) return
        loaded = true
        viewModelScope.launch {
            val project = container.projectRepository.observeProject(projectId).first() ?: run {
                _state.value = _state.value.copy(error = "This project is gone")
                return@launch
            }
            val page = (fixedPageId?.let { id -> project.pages.firstOrNull { it.id == id } }
                ?: project.pages.lastOrNull()) ?: run {
                _state.value = _state.value.copy(error = "This project has no pages")
                return@launch
            }
            val bitmap = withContext(Dispatchers.Default) {
                runCatching { container.pageRenderer.decodeOriented(page.originalFilePath, 1400).asImageBitmap() }
                    .getOrNull()
            }
            _state.value = _state.value.copy(
                pageId = page.id,
                pageNumber = project.pages.indexOfFirst { it.id == page.id } + 1,
                pageCount = project.pages.size,
                image = bitmap,
                corners = page.edits.crop?.takeUnless { it.isFullFrame } ?: Quad.FULL,
                text = page.editedText ?: page.ocrText.orEmpty(),
                confidence = page.ocrConfidence,
            )
        }
    }

    fun setCorners(quad: Quad) {
        _state.value = _state.value.copy(corners = quad)
    }

    /** Saves the corners on their own: the corners step's Next. The reading happens on the page step. */
    fun saveCorners() {
        val pageId = _state.value.pageId ?: return
        val quad = _state.value.corners
        viewModelScope.launch {
            container.projectRepository.updateEdits(pageId, PageEdits(crop = quad.takeUnless { it.isFullFrame }))
        }
    }

    /** Reads the page if it has no text yet. Safe to call on every entry to the page step. */
    fun readIfNeeded() {
        if (_state.value.reading) return
        if (_state.value.text.isNotBlank()) return
        if (_state.value.pageId == null) return
        saveCornersAndRead()
    }

    /**
     * Saves the corners and reads the page with them. This is the step the whole app turns on: the crop he drew
     * is what the reading is given, and if there is no page to read he is told so instead of being handed text
     * from the whole photograph.
     */
    fun saveCornersAndRead() {
        val pageId = _state.value.pageId ?: return
        if (_state.value.reading) return
        val quad = _state.value.corners
        _state.value = _state.value.copy(reading = true, error = null)
        viewModelScope.launch {
            val page = findPage(pageId)
            if (page == null) {
                _state.value = _state.value.copy(reading = false, error = "This page is gone")
                return@launch
            }
            val edits = PageEdits(crop = quad.takeUnless { it.isFullFrame })
            container.projectRepository.updateEdits(pageId, edits)
            val input = container.pageRenderer.prepareReading(
                page.originalFilePath, edits, OcrPrepMode.AUTO_GRAY,
            )
            if (input is PageRenderer.OcrInput.NoPage) {
                _state.value = _state.value.copy(
                    reading = false,
                    error = container.messagesContext.getString(com.scanfi.app.R.string.editor_no_page),
                )
                return@launch
            }
            val ready = input as PageRenderer.OcrInput.Ready
            try {
                val token = container.projectRepository.beginOcrRead(pageId)
                val result = container.paddleEngine.recognize(
                    ready.bitmap,
                    OcrLanguageChoice.ARABIC_ENGLISH,
                    PaddleScript.AUTO,
                    container.preferencesStore.preferences.value.ocrSpeed,
                    container.preferencesStore.preferences.value.keepShortReadings,
                ) {}
                container.projectRepository.saveOcrResult(
                    pageId, result.text, OcrEngineChoice.PADDLE.tag, result.confidence, result.lines, token,
                )
                _state.value = _state.value.copy(
                    reading = false,
                    text = result.text,
                    confidence = result.confidence,
                )
            } catch (t: Throwable) {
                _state.value = _state.value.copy(reading = false, error = t.localizedMessage ?: t.toString())
            } finally {
                ready.bitmap.recycle()
            }
        }
    }

    fun readAgain() {
        _state.value = _state.value.copy(text = "", confidence = null)
        saveCornersAndRead()
    }

    fun keep() {
        _state.value = _state.value.copy(saved = true)
    }

    private suspend fun findPage(pageId: String): ScanPage? =
        container.projectRepository.observeProject(projectId).first()?.pages?.firstOrNull { it.id == pageId }

    companion object {
        fun factory(projectId: String, pageId: String?, container: AppContainer) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                ScanFlowViewModel(projectId, container, pageId) as T
        }
    }
}
