package com.scanfi.app.ocr

import com.scanfi.app.ocr.paddle.BidiOrder
import com.scanfi.app.ocr.paddle.CtcDecoder
import com.scanfi.app.ocr.paddle.DbPostProcess
import com.scanfi.app.ocr.paddle.LineGrouper
import com.scanfi.app.ocr.paddle.TextBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PaddleLogicTest {
    @Test fun dbFindsTwoSeparateTextBlobs() {
        val w = 100; val h = 60
        val p = FloatArray(w * h)
        for (y in 10..19) for (x in 10..60) p[y * w + x] = 0.9f
        for (y in 35..44) for (x in 10..80) p[y * w + x] = 0.9f
        val boxes = DbPostProcess.boxes(p, w, h)
        assertEquals(2, boxes.size)
        val b = boxes.minBy { it.y0 }
        assertTrue(b.x0 <= 10f && b.x1 >= 61f && b.y0 <= 10f && b.y1 >= 20f)
    }

    @Test fun dbDropsSpecksAndLowScoreRegions() {
        val w = 50; val h = 50
        val p = FloatArray(w * h)
        p[5 * w + 5] = 1f                                           // single pixel
        for (y in 20..30) for (x in 20..40) p[y * w + x] = 0.4f     // above 0.3 threshold but mean below 0.6
        assertEquals(0, DbPostProcess.boxes(p, w, h).size)
    }

    @Test fun groupsBoxesIntoLinesAndOrdersThem() {
        val a = TextBox(100f, 10f, 200f, 30f, 1f)
        val b = TextBox(10f, 12f, 80f, 32f, 1f)
        val c = TextBox(10f, 60f, 150f, 80f, 1f)
        val lines = LineGrouper.group(listOf(c, a, b))
        assertEquals(2, lines.size)
        assertEquals(listOf(b, a), lines[0])
        assertEquals(listOf(c), lines[1])
    }

    @Test fun paragraphBreakNeedsALargeGap() {
        fun line(y: Float) = listOf(TextBox(0f, y, 100f, y + 20f, 1f))
        val lines = listOf(line(0f), line(25f), line(50f), line(130f))
        val br = LineGrouper.paragraphBreaks(lines)
        assertEquals(listOf(false, false, false, true), br.toList())
    }

    @Test fun ctcCollapsesRepeatsAndBlanks() {
        // classes: 0 blank, 1 'a', 2 'b', 3 space
        val dict = listOf("a", "b")
        fun step(c: Int) = FloatArray(4).also { it[c] = 0.9f }
        val seq = listOf(1, 1, 0, 1, 2, 2, 3, 2)
        val logits = seq.flatMap { step(it).toList() }.toFloatArray()
        val (text, conf) = CtcDecoder.decode(logits, seq.size, 4, dict)
        assertEquals("aab b", text)
        assertEquals(0.9f, conf, 0.001f)
    }

    @Test fun arabicVisualOrderBecomesLogical() {
        // The model yields the visual string "ميحرلا نمحرلا هللا مسب" for "بسم الله الرحمن الرحيم".
        assertEquals("بسم الله الرحمن الرحيم", BidiOrder.visualToLogical("ميحرلا نمحرلا هللا مسب"))
    }

    /** Builds what the recogniser emits for a right-to-left line: Arabic words letter-reversed, unit order reversed. */
    private fun toVisual(logical: String): String {
        val units = ArrayList<String>()
        var lastLatin = false
        for (w in logical.split(" ")) {
            if (w.any(BidiOrder::isArabicChar)) { units += w.reversed(); lastLatin = false }
            else if (lastLatin) units[units.lastIndex] = units.last() + " " + w
            else { units += w; lastLatin = true }
        }
        return units.reversed().joinToString(" ")
    }

    @Test fun mixedLinesRoundTrip() {
        for (line in listOf(
            "فاتورة رقم 2048 من شركة Nile Tech بتاريخ 2026",
            "القراءة الضوئية للمستندات تعمل بدون اتصال",
            "مع الدكتور أحمد في القاهرة",
        )) assertEquals(line, BidiOrder.visualToLogical(toVisual(line)))
    }

    @Test fun latinOnlyLinesAreLeftAlone() {
        assertEquals("The quick brown fox", BidiOrder.visualToLogical("The quick brown fox"))
        assertEquals("[sea Shands]", BidiOrder.visualToLogical("[sea Shands]"))
    }
}
