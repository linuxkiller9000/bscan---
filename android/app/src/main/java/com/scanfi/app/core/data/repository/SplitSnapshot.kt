package com.scanfi.app.core.data.repository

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
    /** Where the cut was made, as a fraction of the crop, so the guard can recompute both halves. */
    val atFraction: Float = 0.5f,
    /** True when the cut ran across the crop, which is what a page turned a quarter turn needs. */
    val acrossCrop: Boolean = false,
) {
    fun encode(): String {
        // The four text fields are Base64; the fraction is a plain number, because encoding it too made the
        // decode read "MC43OA==" as a missing value and fall back to the middle.
        val encoded = listOf(cropQuad, ocrText, editedText, editedLines)
            .joinToString("|") { part -> part?.let { Base64.getEncoder().encodeToString(it.toByteArray()) } ?: "" }
        return encoded + "|" + atFraction + "|" + acrossCrop
    }

    companion object {
        fun decode(raw: String?): SplitSnapshot? {
            if (raw.isNullOrEmpty()) return null
            val parts = raw.split("|")
            if (parts.size != 6) return null
            fun at(i: Int): String? = parts[i].takeIf { it.isNotEmpty() }
                ?.let { String(Base64.getDecoder().decode(it)) }
            return SplitSnapshot(
                at(0), at(1), at(2), at(3),
                parts[4].toFloatOrNull() ?: 0.5f,
                parts[5].toBooleanStrictOrNull() ?: false,
            )
        }
    }
}
