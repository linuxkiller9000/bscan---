package com.scanfi.app.export

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Text the bundled fonts cannot draw must not break the PDF; the characters that can be drawn stay. */
class MissingGlyphTest {

    private fun pdf(text: String, withFont: Boolean): ByteArray {
        val font = if (withFont) File("src/main/assets/fonts/NotoNaskhArabic-Regular.ttf").readBytes() else null
        return PdfWriter.toBytes { w ->
            w.addJpegPage(
                ByteArray(256) { (it % 251).toByte() }, 240, 340,
                PdfWriter.A4_WIDTH_PT, PdfWriter.A4_HEIGHT_PT,
                listOf(PdfWriter.TextLine(text, 0.1f, 0.2f, 0.9f, 0.24f)),
                arabicFont = font,
            )
        }
    }

    @Test
    fun anEmojiInTheTextDoesNotBreakThePdf() {
        val bytes = pdf("الدرس الأول 📚 اليوم", withFont = true)
        assertTrue("still a PDF", String(bytes.copyOfRange(0, 5), Charsets.ISO_8859_1) == "%PDF-")
        val text = String(bytes, Charsets.ISO_8859_1)
        assertTrue("the Arabic is still written", text.contains("/F2 ") && text.contains("beginbfchar"))
    }

    @Test
    fun oneUndrawableCharacterDoesNotCostTheWholeLine() {
        val bytes = pdf("Lecture 講義 1", withFont = false)
        assertTrue("still a PDF", String(bytes.copyOfRange(0, 5), Charsets.ISO_8859_1) == "%PDF-")
        val text = String(bytes, Charsets.ISO_8859_1)
        assertTrue("the words that can be drawn stay searchable", text.contains("Lecture") && text.contains("1"))
        assertTrue("the undrawable characters are not written as noise", !text.contains("講義"))
    }
}
