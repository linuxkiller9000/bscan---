package com.scanfi.app.core

import com.scanfi.app.core.model.PageEdits
import com.scanfi.app.core.model.ScanFilter
import com.scanfi.app.core.model.SupportedOcrLanguages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageEditsTest {
    @Test fun defaultIsIdentity() = assertTrue(PageEdits.NONE.isIdentity)

    @Test fun anyChangeIsNotIdentity() {
        assertFalse(PageEdits(filter = ScanFilter.GRAYSCALE).isIdentity)
        assertFalse(PageEdits(brightness = 0.1f).isIdentity)
        assertFalse(PageEdits(aiDewarp = true).isIdentity)
        assertFalse(PageEdits().rotatedRight().isIdentity)
    }

    @Test fun rotationWrapsAndReverses() {
        var e = PageEdits()
        repeat(4) { e = e.rotatedRight() }
        assertEquals(0, e.rotationDegrees)
        assertEquals(270, PageEdits().rotatedLeft().rotationDegrees)
        assertTrue(PageEdits().rotatedRight().rotatedLeft().isIdentity)
    }

    @Test fun onlyBundledLanguagesAreListed() {
        assertEquals(listOf("eng", "ara"), SupportedOcrLanguages.initialCatalog.map { it.tesseractCode })
        assertTrue(SupportedOcrLanguages.initialCatalog.all { it.isInstalled })
    }
}
