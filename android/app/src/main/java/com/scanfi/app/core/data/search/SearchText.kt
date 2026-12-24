package com.scanfi.app.core.data.search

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
                else -> sb.append(c.lowercaseChar())
            }
        }
        // Whitespace runs collapse: "the  page" is the same search as "the page".
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }

    /**
     * Where [needle] sits in [text], ignoring the Arabic marks [normalize] drops, so the snippet can be shown
     * around the word he typed even when the page prints it with harakat. -1 when it is not there at all.
     */
    fun findLoose(text: String, needle: String): Int {
        val wanted = needle.trim()
        if (wanted.isEmpty()) return -1
        val plain = text.indexOf(wanted, ignoreCase = true)
        if (plain >= 0) return plain
        val bare = stripMarks(wanted)
        if (bare.isEmpty()) return -1
        val stripped = StringBuilder(text.length)
        val origin = IntArray(text.length)
        var n = 0
        for ((index, c) in text.withIndex()) {
            if (c in DIACRITICS || c == SUPERSCRIPT_ALEF || c == TATWEEL) continue
            stripped.append(c)
            origin[n++] = index
        }
        val at = stripped.toString().indexOf(bare, ignoreCase = true)
        return if (at < 0 || at >= n) -1 else origin[at]
    }

    private fun stripMarks(raw: String): String = raw.filterNot {
        it in DIACRITICS || it == SUPERSCRIPT_ALEF || it == TATWEEL
    }

    /**
     * What a page's text looks like for matching: marks and tatweel gone, lower case so a Latin search is not
     * case sensitive, whitespace collapsed. Unlike [normalize] this is for stored text, so `%` and `_` stay
     * ordinary characters and are not escaped.
     */
    fun searchable(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (c in raw) {
            if (c in DIACRITICS || c == SUPERSCRIPT_ALEF || c == TATWEEL) continue
            sb.append(c.lowercaseChar())
        }
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }
}
