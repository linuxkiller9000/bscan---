package com.scanfi.app.export

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The searchable layer: the words must really be in the PDF (so a reader can find them) and must not change
 * what the page looks like (rendering mode 3 paints nothing).
 */
class PdfWriterTextLayerTest {

    /** The writer embeds bytes and records their length; a stand-in image is enough to test the text layer. */
    private fun jpeg(w: Int = 240, h: Int = 340): ByteArray = ByteArray(512) { (it % 251).toByte() }

    private fun pdf(lines: List<PdfWriter.TextLine>): ByteArray = PdfWriter.toBytes { w ->
        w.addJpegPage(jpeg(), 240, 340, PdfWriter.A4_WIDTH_PT, PdfWriter.A4_HEIGHT_PT, lines)
    }

    @Test
    fun theWordsAreInTheFileAndInvisible() {
        val bytes = pdf(
            listOf(
                PdfWriter.TextLine("Methane reacts with chlorine", 0.10f, 0.20f, 0.80f, 0.24f),
                PdfWriter.TextLine("Boiling point of methane", 0.10f, 0.30f, 0.70f, 0.34f),
            ),
        )
        val text = String(bytes, Charsets.ISO_8859_1)
        assertTrue("the words must be in the file", text.contains("Methane reacts with chlorine"))
        assertTrue(text.contains("Boiling point of methane"))
        assertTrue("text must be invisible, not painted over the scan", text.contains("3 Tr"))
        assertTrue("a font must be referenced", text.contains("/BaseFont /Helvetica"))
    }

    @Test
    fun aTurnedLineIsWrittenTurned() {
        val text = String(pdf(listOf(PdfWriter.TextLine("CHEMISTRY", 0.85f, 0.10f, 0.92f, 0.50f, 90))), Charsets.ISO_8859_1)
        assertTrue(text.contains("CHEMISTRY"))
        // A 90 degree text matrix has zeroes on the leading diagonal.
        assertTrue(text.contains("0.00 ") && text.contains(" Tm "))
    }

    @Test
    fun arabicIsLeftOutWithoutTheArabicFont() {
        val text = String(pdf(listOf(PdfWriter.TextLine("المحاضرة الأولى", 0.1f, 0.2f, 0.8f, 0.24f))), Charsets.ISO_8859_1)
        assertFalse("without the bundled font an Arabic line is skipped, not written as noise", text.contains("3 Tr"))
    }

    @Test
    fun arabicIsWrittenWithTheBundledFontAndAMapBackToCharacters() {
        val font = File("src/main/assets/fonts/NotoNaskhArabic-Regular.ttf").readBytes()
        val bytes = PdfWriter.toBytes { w ->
            w.addJpegPage(
                jpeg(), 240, 340, PdfWriter.A4_WIDTH_PT, PdfWriter.A4_HEIGHT_PT,
                listOf(PdfWriter.TextLine("المحاضرة الأولى", 0.06f, 0.20f, 0.90f, 0.24f)),
                arabicFont = font,
            )
        }
        val text = String(bytes, Charsets.ISO_8859_1)
        assertTrue("the Arabic face must be embedded", text.contains("/FontFile2"))
        assertTrue("glyph to character map", text.contains("/ToUnicode"))
        assertTrue("glyph ids are written, not characters", text.contains(" Tj ET"))
        val out = File("build/test-pdfs/arabic.pdf").apply { parentFile.mkdirs() }
        out.writeBytes(bytes)
    }


    @Test
    fun aLineThatMixesArabicAndEnglishIsSearchableInBoth() {
        val font = File("src/main/assets/fonts/NotoNaskhArabic-Regular.ttf").readBytes()
        val bytes = PdfWriter.toBytes { w ->
            w.addJpegPage(
                jpeg(), 240, 340, PdfWriter.A4_WIDTH_PT, PdfWriter.A4_HEIGHT_PT,
                listOf(PdfWriter.TextLine("المحاضرة الأولى Lecture 1", 0.06f, 0.20f, 0.90f, 0.24f)),
                arabicFont = font,
            )
        }
        val text = String(bytes, Charsets.ISO_8859_1)
        assertTrue("the Arabic face is still used for the Arabic run", text.contains("/FontFile2"))
        assertTrue(
            "the Latin words of a mixed line must be written with the base font, not swallowed by the Arabic face",
            text.contains("(Lecture 1) Tj") && text.contains("/BaseFont /Helvetica"),
        )
        File("build/test-pdfs/mixed.pdf").apply { parentFile.mkdirs() }.writeBytes(bytes)
    }

    @Test
    fun bracketsInTheTextDoNotBreakThePdf() {
        val text = String(pdf(listOf(PdfWriter.TextLine("Question (2) \\ answer", 0.1f, 0.2f, 0.8f, 0.24f))), Charsets.ISO_8859_1)
        assertTrue(text.contains("Question \\(2\\) \\\\ answer"))
    }

    @Test
    fun aRealFileCanBeWrittenForInspection() {
        val out = File("build/test-pdfs/searchable.pdf").apply { parentFile.mkdirs() }
        out.writeBytes(
            pdf(
                listOf(
                    PdfWriter.TextLine("Methane reacts with chlorine through a series of substitution reactions.", 0.06f, 0.10f, 0.94f, 0.135f),
                    PdfWriter.TextLine("Boiling point of methane", 0.06f, 0.20f, 0.60f, 0.235f),
                    PdfWriter.TextLine("CHEMISTRY", 0.90f, 0.05f, 0.95f, 0.30f, 90),
                ),
            ),
        )
        assertTrue(out.length() > 1000)
        println("wrote ${out.absolutePath}")
    }
}
