package com.scanfi.app.ocr

import com.scanfi.app.ocr.paddle.OcrLineFilter
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A line the recogniser lost must be re-read or dropped, never shown as text. */
class GarbageLineTest {

    @Test
    fun aRunOfOneLetterIsGarbage() {
        assertTrue(OcrLineFilter.looksLikeGarbage("نيلعللللللللملا"))
        assertTrue(OcrLineFilter.looksLikeGarbage("lllllllllll"))
        assertTrue(OcrLineFilter.looksLikeGarbage("يييييييي"))
    }

    @Test
    fun realArabicAndEnglishLinesAreNot() {
        assertFalse(OcrLineFilter.looksLikeGarbage("المحاضرة الأولى"))
        assertFalse(OcrLineFilter.looksLikeGarbage("Organic Chemistry"))
        assertFalse(OcrLineFilter.looksLikeGarbage("(Z) ppt."))
        // Short text is never judged: a page number is not garbage.
        assertFalse(OcrLineFilter.looksLikeGarbage("8"))
        assertFalse(OcrLineFilter.looksLikeGarbage("112"))
    }

    @Test
    fun twoLettersOverAndOverIsStillGarbage() {
        assertTrue(OcrLineFilter.looksLikeGarbage("lalala lal lalala"))
    }
}
