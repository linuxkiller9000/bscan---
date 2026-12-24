package com.scanfi.app.feature.export

import com.scanfi.app.export.DEFAULT_PDF_QUALITY
import com.scanfi.app.export.PdfQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * The default export quality has one home.
 *
 * The version before this one set the default on the screen's placeholder state while the view model kept building
 * its own state as BALANCED, so the build exported at 150 dpi and the notes claimed 300. Both compiled and the suite
 * passed, because nothing asserted which value was the one that got used. These assertions are that missing check.
 */
class ExportQualityDefaultTest {

    @Test
    fun `the default quality is HIGH`() {
        assertSame(PdfQuality.HIGH, DEFAULT_PDF_QUALITY)
    }

    @Test
    fun `the placeholder state the screen starts from uses the same default`() {
        assertSame(DEFAULT_PDF_QUALITY, ExportUiState().quality)
    }

    @Test
    fun `HIGH is 3508 px, which is 300 dpi on A4`() {
        assertEquals(3508, PdfQuality.HIGH.maxLongEdgePx)
        assertEquals(300, Math.round(PdfQuality.HIGH.maxLongEdgePx / 11.69).toInt())
    }

    @Test
    fun `the lower qualities stay available and stay below HIGH`() {
        assertEquals(1754, PdfQuality.BALANCED.maxLongEdgePx)
        assertEquals(1240, PdfQuality.SMALL.maxLongEdgePx)
        assertEquals(150, Math.round(PdfQuality.BALANCED.maxLongEdgePx / 11.69).toInt())
        assertEquals(106, Math.round(PdfQuality.SMALL.maxLongEdgePx / 11.69).toInt())
    }
}
