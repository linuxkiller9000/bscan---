package com.bscan.app.core.data.search

/**
 * Turns what a person typed into what the database should be asked for.
 *
 * Two things matter for a student typing Arabic:
 * - Arabic diacritics (harakat) and the tatweel are optional decoration: "مُحَاضَرَة" and "محاضرة" are the
 *   same word, so the marks are dropped from the query rather than being allowed to make a search fail.
 * - `%` and `_` are SQL wildcards. Typing "100%" must look for "100%" and not match every page in the
 *   library, so they are escaped, and the query uses `ESCAPE '\'`.
 */
object SearchText {

    /** Arabic diacritics (fathatan through sukun) plus the superscript alef. */
    private val DIACRITICS = '\u064B'..'\u0652'
    private const val SUPERSCRIPT_ALEF = '\u0670'
    private const val TATWEEL = '\u0640'

    fun normalize(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (c in raw.trim()) {
            when {
                c in DIACRITICS -> {}
                c == SUPERSCRIPT_ALEF || c == TATWEEL -> {}
                c == '\\' || c == '%' || c == '_' -> sb.append('\\').append(c)
                else -> sb.append(c)
            }
        }
        // Whitespace runs collapse: "the  page" is the same search as "the page".
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }
}
