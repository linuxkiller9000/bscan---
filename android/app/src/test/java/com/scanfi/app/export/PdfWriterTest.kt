package com.scanfi.app.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class PdfWriterTest {
    private val fakeJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3, 0xFF.toByte(), 0xD9.toByte())

    private fun build(pages: Int): ByteArray = PdfWriter.toBytes { pdf ->
        repeat(pages) { pdf.addJpegPage(fakeJpeg, 100, 150, 595.28f, 841.89f) }
    }

    @Test fun headerTrailerAndPageCount() {
        val text = String(build(3), Charsets.ISO_8859_1)
        assertTrue(text.startsWith("%PDF-1.4"))
        assertTrue(text.trimEnd().endsWith("%%EOF"))
        assertTrue(text.contains("/Count 3"))
        assertEquals(3, Regex("/Type /Page /Parent").findAll(text).count())
    }

    @Test fun xrefOffsetsPointAtObjects() {
        val bytes = build(2)
        val text = String(bytes, Charsets.ISO_8859_1)
        val startxref = Regex("startxref\\n(\\d+)").find(text)!!.groupValues[1].toInt()
        assertTrue(text.substring(startxref).startsWith("xref"))
        val entries = Regex("(\\d{10}) 00000 n ").findAll(text).map { it.groupValues[1].toInt() }.toList()
        assertTrue(entries.isNotEmpty())
        entries.forEachIndexed { i, off ->
            assertTrue("object ${i + 1} at $off", text.substring(off).startsWith("${i + 1} 0 obj"))
        }
    }

    @Test fun jpegBytesAreEmbeddedUnchanged() {
        val bytes = build(1)
        val idx = indexOf(bytes, fakeJpeg)
        assertTrue(idx > 0)
    }

    @Test fun landscapeImageGetsLandscapePage() {
        val (w, h) = PdfWriter.pageSizeFor(2000, 1000)
        assertTrue(w > h)
        val (pw, ph) = PdfWriter.pageSizeFor(1000, 2000)
        assertTrue(pw < ph)
    }

    @Test fun emptyPdfIsRejected() {
        try {
            PdfWriter.toBytes { }
            fail("expected failure")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("at least one page"))
        }
    }

    @Test fun safeFileNameStripsUnsafeCharacters() {
        assertEquals("Scan 2026-12-01 20_17", PdfExporter.safeFileName("Scan 2026-12-01 20:17"))
        assertEquals("BScan", PdfExporter.safeFileName("   "))
        assertTrue(PdfExporter.safeFileName("مستند ١").isNotEmpty())
    }

    private fun indexOf(hay: ByteArray, needle: ByteArray): Int {
        outer@ for (i in 0..hay.size - needle.size) {
            for (j in needle.indices) if (hay[i + j] != needle[j]) continue@outer
            return i
        }
        return -1
    }
}
