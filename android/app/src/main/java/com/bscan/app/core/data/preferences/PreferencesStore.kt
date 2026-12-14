package com.bscan.app.core.data.preferences

import android.content.Context
import com.bscan.app.core.model.DocumentStyle
import com.bscan.app.core.model.TextLayoutMode
import com.bscan.app.core.model.PageMargin
import com.bscan.app.core.model.PageTemplate
import com.bscan.app.core.model.OcrSpeed
import com.bscan.app.core.model.PreviewResolutionCap
import com.bscan.app.core.model.ProcessingPreferences
import com.bscan.app.ocr.PaddleScript
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class PreferencesStore(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _preferences = MutableStateFlow(readPreferences())
    val preferences: StateFlow<ProcessingPreferences> = _preferences.asStateFlow()

    fun setSequentialSinglePageProcessing(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SEQUENTIAL_SINGLE_PAGE, enabled).apply()
        _preferences.value = readPreferences()
    }

    fun setPreviewResolutionCap(cap: PreviewResolutionCap) {
        prefs.edit().putString(KEY_PREVIEW_CAP, cap.name).apply()
        _preferences.value = readPreferences()
    }

    private val _paddleScript = MutableStateFlow(readPaddleScript())
    val paddleScript: StateFlow<PaddleScript> = _paddleScript.asStateFlow()

    fun setPaddleScript(script: PaddleScript) {
        prefs.edit().putString(KEY_PADDLE_SCRIPT, script.name).apply()
        _paddleScript.value = script
    }

    /**
     * Default script for the recogniser. "Both" runs two models over every line, which roughly doubles the
     * time per page, so a single-language phone starts on the script it actually reads: Arabic if the
     * phone is in Arabic, Latin otherwise. Both stays available in the OCR screen.
     */
    private fun readPaddleScript(): PaddleScript {
        val name = prefs.getString(KEY_PADDLE_SCRIPT, null)
        val stored = PaddleScript.entries.firstOrNull { it.name == name }
        if (stored != null) return stored
        // AUTO used to mean "run both models on every line", which cost 4 to 7 times the time. It now means
        // one model per line, chosen by the page's script (measured: an English page re-reads 0 of 47 lines,
        // an Arabic worksheet 7 of 44, matching the best single model at that model's cost), so it is the
        // right default on every phone regardless of the phone's language.
        return PaddleScript.AUTO
    }

    private val _documentStyle = MutableStateFlow(readStyle())
    val documentStyle: StateFlow<DocumentStyle> = _documentStyle.asStateFlow()

    fun setDocumentStyle(style: DocumentStyle) {
        prefs.edit()
            .putString(KEY_DOC_TEMPLATE, style.template.name)
            .putFloat(KEY_DOC_FONT, style.fontSize.coerceIn(DocumentStyle.MIN_FONT, DocumentStyle.MAX_FONT))
            .putFloat(KEY_DOC_SPACING, style.lineSpacing.coerceIn(DocumentStyle.MIN_SPACING, DocumentStyle.MAX_SPACING))
            .putString(KEY_DOC_MARGIN, style.margin.name)
            .putString(KEY_DOC_LAYOUT, style.layoutMode.name)
            .apply()
        _documentStyle.value = readStyle()
    }

    private fun readStyle(): DocumentStyle {
        val d = DocumentStyle()
        return DocumentStyle(
            template = PageTemplate.entries.firstOrNull { it.name == prefs.getString(KEY_DOC_TEMPLATE, null) } ?: d.template,
            fontSize = prefs.getFloat(KEY_DOC_FONT, d.fontSize).coerceIn(DocumentStyle.MIN_FONT, DocumentStyle.MAX_FONT),
            lineSpacing = prefs.getFloat(KEY_DOC_SPACING, d.lineSpacing).coerceIn(DocumentStyle.MIN_SPACING, DocumentStyle.MAX_SPACING),
            margin = PageMargin.entries.firstOrNull { it.name == prefs.getString(KEY_DOC_MARGIN, null) } ?: d.margin,
            layoutMode = TextLayoutMode.entries.firstOrNull { it.name == prefs.getString(KEY_DOC_LAYOUT, null) } ?: d.layoutMode,
        )
    }

    private val _searchablePdf = MutableStateFlow(prefs.getBoolean(KEY_PDF_SEARCHABLE, true))
    val searchablePdf: StateFlow<Boolean> = _searchablePdf.asStateFlow()

    fun setSearchablePdf(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_PDF_SEARCHABLE, enabled).apply()
        _searchablePdf.value = enabled
    }

    fun setOcrSpeed(speed: OcrSpeed) {
        prefs.edit().putString(KEY_OCR_SPEED, speed.name).apply()
        _preferences.value = readPreferences()
    }

    fun setAutoCapture(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_CAPTURE, enabled).apply()
        _preferences.value = readPreferences()
    }

    private fun readPreferences(): ProcessingPreferences {
        val sequential = prefs.getBoolean(KEY_SEQUENTIAL_SINGLE_PAGE, true)
        val capName = prefs.getString(KEY_PREVIEW_CAP, PreviewResolutionCap.BALANCED.name)
        val cap = PreviewResolutionCap.entries.firstOrNull { it.name == capName }
            ?: PreviewResolutionCap.BALANCED
        return ProcessingPreferences(
            sequentialSinglePageProcessing = sequential,
            previewResolutionCap = cap,
            autoCapture = prefs.getBoolean(KEY_AUTO_CAPTURE, true),
            // Fast is the default: on a clean page it read the same text at about half the detector time.
            ocrSpeed = OcrSpeed.entries.firstOrNull { it.name == prefs.getString(KEY_OCR_SPEED, null) }
                ?: OcrSpeed.FAST,
        )
    }

    companion object {
        private const val PREFS_NAME = "bscan_preferences"
        private const val KEY_SEQUENTIAL_SINGLE_PAGE = "sequential_single_page"
        private const val KEY_PADDLE_SCRIPT = "paddle_script"
        private const val KEY_DOC_TEMPLATE = "doc_template"
        private const val KEY_DOC_FONT = "doc_font_size"
        private const val KEY_DOC_SPACING = "doc_line_spacing"
        private const val KEY_DOC_MARGIN = "doc_margin"
    private const val KEY_DOC_LAYOUT = "doc_layout_mode"
    private const val KEY_PDF_SEARCHABLE = "pdf_searchable"
        private const val KEY_AUTO_CAPTURE = "auto_capture"
        private const val KEY_PREVIEW_CAP = "preview_resolution_cap"
        private const val KEY_OCR_SPEED = "ocr_speed"
    }
}
