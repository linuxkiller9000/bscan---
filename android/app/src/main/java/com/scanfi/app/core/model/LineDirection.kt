package com.scanfi.app.core.model

/**
 * Which way a line reads. The first character is the wrong test: a numbered Arabic question starts with a
 * digit, and a line that begins with a number would then be laid out left to right and the Arabic run placed
 * after it instead of before it. The script that dominates the line decides instead.
 */
object LineDirection {
    enum class Direction { RTL, LTR, NEUTRAL }

    fun of(text: String): Direction {
        var arabic = 0
        var latin = 0
        for (c in text) {
            if (isArabic(c)) arabic++
            else if (c in 'a'..'z' || c in 'A'..'Z') latin++
        }
        return when {
            arabic == 0 && latin == 0 -> Direction.NEUTRAL
            arabic >= latin -> Direction.RTL
            else -> Direction.LTR
        }
    }

    fun isArabic(c: Char): Boolean =
        c in '\u0600'..'\u06FF' || c in '\u0750'..'\u077F' || c in '\uFB50'..'\uFDFF' || c in '\uFE70'..'\uFEFF'
}
