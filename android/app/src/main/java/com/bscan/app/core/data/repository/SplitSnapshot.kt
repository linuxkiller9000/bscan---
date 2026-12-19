package com.bscan.app.core.data.repository

import java.util.Base64

/**
 * What a page looked like before it was cut in two, kept so the cut can be undone exactly.
 *
 * The whole-page text and the user's correction are the reason this exists at all: `ocr_previous_text` is
 * recycled by every re-read, so a half that gets re-read would otherwise take the only copy of his correction
 * with it. Each field is Base64 so a text containing any character at all survives the round trip.
 */
data class SplitSnapshot(
    val cropQuad: String?,
    val ocrText: String?,
    val editedText: String?,
    val editedLines: String?,
) {
    fun encode(): String = listOf(cropQuad, ocrText, editedText, editedLines)
        .joinToString("|") { part -> part?.let { Base64.getEncoder().encodeToString(it.toByteArray()) } ?: "" }

    companion object {
        fun decode(raw: String?): SplitSnapshot? {
            if (raw.isNullOrEmpty()) return null
            val parts = raw.split("|")
            if (parts.size != 4) return null
            fun at(i: Int): String? = parts[i].takeIf { it.isNotEmpty() }
                ?.let { String(Base64.getDecoder().decode(it)) }
            return SplitSnapshot(at(0), at(1), at(2), at(3))
        }
    }
}
