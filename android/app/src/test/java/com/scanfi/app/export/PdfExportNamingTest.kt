package com.scanfi.app.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfExportNamingTest {

    @Test
    fun projectsWithTheSameNameGetDifferentFiles() {
        val a = PdfExporter.exportFileName("Scan 2026-12-01 10:00", "11111111-aaaa")
        val b = PdfExporter.exportFileName("Scan 2026-12-01 10:00", "22222222-bbbb")
        assertNotEquals(a, b)
        assertTrue(a.endsWith(".pdf"))
        assertTrue(b.endsWith(".pdf"))
    }

    @Test
    fun unsafeCharactersAreStrippedFromTheName() {
        val name = PdfExporter.exportFileName("a/b:c*d?e\"f", "123456789")
        assertEquals("a_b_c_d_e_f-123456.pdf", name)
    }
}
