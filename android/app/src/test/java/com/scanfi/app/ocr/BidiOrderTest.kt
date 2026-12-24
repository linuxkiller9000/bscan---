package com.scanfi.app.ocr

import com.scanfi.app.ocr.paddle.BidiOrder
import org.junit.Assert.assertEquals
import org.junit.Test

/** The PDF stores visual order, so the two conversions must be exact inverses or Arabic copies reversed. */
class BidiOrderTest {

    @Test
    fun logicalToVisualUndoesVisualToLogical() {
        val samples = listOf(
            "المحاضرة الأولى",
            "٣ - عدد النواتج",
            "حدد الفكرة التي يحقق مدلول العبارة السابقة",
            "Chapter 5",
            "الفصل 5 من الكتاب",
        )
        for (s in samples) {
            assertEquals(s, BidiOrder.logicalToVisual(BidiOrder.visualToLogical(s)))
        }
    }

    @Test
    fun anArabicLineIsReversedForStorageAndLatinIsNot() {
        assertEquals("ةرضاحملا", BidiOrder.logicalToVisual("المحاضرة"))
        assertEquals("Chapter 5", BidiOrder.logicalToVisual("Chapter 5"))
    }
}
