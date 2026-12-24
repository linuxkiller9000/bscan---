package com.scanfi.app.ocr

import com.scanfi.app.models.BundledModel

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

/**
 * One recognised line and where it sat on the page it came from. Box edges are normalised 0..1 against
 * the image the engine was given, so a line can be placed on a clean page at the same spot whatever the
 * photo's pixel size. [rotationDegrees] is the turn the recogniser needed to read it (0, 90, 180, 270);
 * a line at 90 or 270 is drawn sideways in "same layout" mode.
 */
data class OcrLine(
    val text: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val rotationDegrees: Int = 0,
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val isSideways: Boolean get() = rotationDegrees == 90 || rotationDegrees == 270

    /** The box as it appears on the page, for a sideways line: width and height swap. */
    val uprightWidth: Float get() = if (isSideways) height else width
    val uprightHeight: Float get() = if (isSideways) width else height
}

data class OcrResult(
    val text: String,
    val confidence: Int,
    val language: OcrLanguageChoice,
    /** Per-line text with its box, in reading order. Empty when the engine cannot report boxes (Tesseract). */
    val lines: List<OcrLine> = emptyList(),
)

/**
 * Stores line boxes as one record per line in a plain text column: six tab-separated fields, the text
 * first, then left, top, right, bottom, rotation. Tabs and newlines inside a line's text are escaped, so a
 * record never spans more than one row. Hand-rolled rather than org.json because this is parsed and
 * written on the JVM in unit tests, where the Android JSON stub throws.
 */
object OcrLinesCodec {
    private const val FIELD = '\t'
    private const val RECORD = '\n'

    fun encode(lines: List<OcrLine>): String? {
        if (lines.isEmpty()) return null
        return lines.joinToString(RECORD.toString()) { l ->
            listOf(
                escape(l.text),
                l.left.toString(),
                l.top.toString(),
                l.right.toString(),
                l.bottom.toString(),
                l.rotationDegrees.toString(),
            ).joinToString(FIELD.toString())
        }
    }

    fun decode(raw: String?): List<OcrLine> {
        if (raw.isNullOrBlank()) return emptyList()
        val out = ArrayList<OcrLine>()
        for (record in raw.split(RECORD)) {
            if (record.isEmpty()) continue
            val f = record.split(FIELD)
            if (f.size != 6) continue
            val left = f[1].toFloatOrNull() ?: continue
            val top = f[2].toFloatOrNull() ?: continue
            val right = f[3].toFloatOrNull() ?: continue
            val bottom = f[4].toFloatOrNull() ?: continue
            val rotation = f[5].toIntOrNull() ?: continue
            out += OcrLine(
                text = unescape(f[0]),
                left = left.coerceIn(0f, 1f),
                top = top.coerceIn(0f, 1f),
                right = right.coerceIn(0f, 1f),
                bottom = bottom.coerceIn(0f, 1f),
                rotationDegrees = rotation,
            )
        }
        return out
    }

    private fun escape(text: String): String {
        val sb = StringBuilder(text.length + 8)
        for (c in text) when (c) {
            '\\' -> sb.append("\\\\")
            '\t' -> sb.append("\\t")
            '\n' -> sb.append("\\n")
            '\r' -> sb.append("\\r")
            else -> sb.append(c)
        }
        return sb.toString()
    }

    private fun unescape(text: String): String {
        val sb = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '\\' && i + 1 < text.length) {
                when (text[i + 1]) {
                    '\\' -> { sb.append('\\'); i += 2 }
                    't' -> { sb.append('\t'); i += 2 }
                    'n' -> { sb.append('\n'); i += 2 }
                    'r' -> { sb.append('\r'); i += 2 }
                    else -> { sb.append(c); i++ }
                }
            } else { sb.append(c); i++ }
        }
        return sb.toString()
    }
}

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
