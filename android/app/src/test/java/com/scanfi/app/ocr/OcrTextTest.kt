package com.scanfi.app.ocr

import com.scanfi.app.models.BundledModel
import org.junit.Assert.assertEquals
import org.junit.Test

class OcrTextTest {
    @Test fun cleanerNormalizesLineEndingsAndBlankRuns() {
        assertEquals("a\n\nb", OcrTextCleaner.clean("a  \r\n\r\n\r\n\r\nb \u000c"))
    }

    @Test fun cleanerKeepsArabicLogicalOrderUntouched() {
        val arabic = "مرحبا بالعالم 123"
        assertEquals(arabic, OcrTextCleaner.clean("$arabic  \n"))
    }

    @Test fun languageCodesMapToTesseractAndModels() {
        assertEquals("ara+eng", OcrLanguageChoice.ARABIC_ENGLISH.tessCode)
        assertEquals(listOf(BundledModel.TESS_ARA, BundledModel.TESS_ENG), OcrLanguageChoice.ARABIC_ENGLISH.models)
        assertEquals(OcrLanguageChoice.ENGLISH, OcrLanguageChoice.fromCode("nonsense"))
        assertEquals(OcrLanguageChoice.ARABIC, OcrLanguageChoice.fromCode("ara"))
    }
}

class ArabicOrderTest {
    @org.junit.Test fun cleanerKeepsLogicalOrderOfArabicAndMixedLines() {
        val raw = "فاتورة رقم 2048 من شركة Nile Tech \nMeeting at 10:30 مع الدكتور أحمد\r\n\r\n\r\n\r\nبسم الله"
        val out = OcrTextCleaner.clean(raw)
        assertEquals("فاتورة رقم 2048 من شركة Nile Tech\nMeeting at 10:30 مع الدكتور أحمد\n\nبسم الله", out)
    }
}
