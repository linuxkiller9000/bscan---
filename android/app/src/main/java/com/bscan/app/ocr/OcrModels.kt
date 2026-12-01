package com.bscan.app.ocr

import com.bscan.app.models.BundledModel

enum class OcrLanguageChoice(val tessCode: String, val models: List<BundledModel>, val isRtl: Boolean) {
    ENGLISH("eng", listOf(BundledModel.TESS_ENG), false),
    ARABIC("ara", listOf(BundledModel.TESS_ARA), true),
    ARABIC_ENGLISH("ara+eng", listOf(BundledModel.TESS_ARA, BundledModel.TESS_ENG), true);

    companion object {
        fun fromCode(code: String?): OcrLanguageChoice = entries.firstOrNull { it.tessCode == code } ?: ENGLISH
    }
}

/** Which recogniser reads the page. PaddleOCR is the default; Tesseract stays as a fallback. */
enum class OcrEngineChoice(val tag: String) { PADDLE("paddle"), TESSERACT("tesseract") }

/**
 * Which recognition model PaddleOCR uses. The Arabic model also reads Latin letters, but it mangles
 * German and other European text (Musterprufung for Musterprüfung, Straße as Strale); the Latin model
 * reads those correctly and cannot read Arabic at all. AUTO runs both on every line and keeps the more
 * confident result, which is slower.
 */
enum class PaddleScript(val tag: String) { ARABIC("arabic"), LATIN("latin"), AUTO("auto") }

data class OcrResult(val text: String, val confidence: Int, val language: OcrLanguageChoice)

class OcrException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Cleans engine output without reordering characters (Tesseract already returns logical order). */
object OcrTextCleaner {
    fun clean(raw: String): String {
        val unified = raw.replace("\r\n", "\n").replace('\r', '\n').replace("\u000c", "\n")
        return unified.lines()
            .map { it.trimEnd() }
            .joinToString("\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }
}
