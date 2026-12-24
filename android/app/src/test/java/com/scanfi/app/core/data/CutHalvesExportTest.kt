package com.scanfi.app.core.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.scanfi.app.core.model.PageEdits
import com.scanfi.app.core.model.ScanFilter
import com.scanfi.app.core.model.ScanPage
import com.scanfi.app.core.model.ScanProject
import com.scanfi.app.export.PdfExporter
import com.scanfi.app.export.PdfQuality
import com.scanfi.app.models.ModelStore as Models
import com.scanfi.app.processing.PageRenderer
import com.scanfi.app.processing.Quad
import com.scanfi.app.processing.UvDocCorrector
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The two halves of a cut, exported: each page has to be its own crop, not the whole spread twice.
 *
 * A manual harness, like the thumbnail one: it needs one of his photos, so it skips unless -Dsplit.photo is set.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class CutHalvesExportTest {

    @Test
    fun eachHalfExportsItsOwnCrop() {
        val path = System.getProperty("split.photo")
        assumeTrue("no -Dsplit.photo", path != null && File(path).isFile)
        val context = RuntimeEnvironment.getApplication()
        val renderer = PageRenderer(UvDocCorrector(Models(context)))
        val (left, right) = Quad.FULL.splitVertically(0.78f)
        val pages = listOf(
            page("a", 0, path!!, left),
            page("b", 1, path, right),
        )
        val project = ScanProject("p1", "Spread", 0, 0, pages.size, null, pages)
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val exporter = PdfExporter(renderer = renderer, exportsDir = { dir })

        val result = runBlocking { exporter.export(project, PdfQuality.BALANCED, searchable = false) { _, _ -> } }
        assertTrue("the export wrote nothing", result.file.length() > 0)
        assertEquals("both halves should be in the PDF", 2, result.pages)
        // The PDF pages are both A4, so the shape is not the evidence - the embedded images are. A 78/22 cut
        // cannot produce two embedded images of one width.
        val sizes = imageSizes(result.file.readBytes())
        assertEquals("expected two page images, found $sizes", 2, sizes.size)
        assertTrue(
            "both halves embedded the same image (${sizes}), so one of them is the whole spread",
            sizes[0].first > sizes[1].first * 2,
        )
    }

    private fun page(
        id: String,
        order: Int,
        path: String,
        crop: Quad,
    ) = ScanPage(
        id = id, projectId = "p1", pageOrder = order, displayName = "Page ${order + 1}",
        originalFilePath = path, thumbnailFilePath = null, widthPx = 928, heightPx = 1238,
        fileSizeBytes = File(path).length(), mimeType = "image/jpeg", createdAtEpochMs = 0,
        edits = PageEdits(filter = ScanFilter.ORIGINAL, crop = crop),
    )

    /** Widths and heights of the embedded page images, in document order. */
    private fun imageSizes(bytes: ByteArray): List<Pair<Int, Int>> {
        val text = String(bytes, Charsets.ISO_8859_1)
        return Regex("/Width (\\d+) /Height (\\d+)").findAll(text)
            .map { it.groupValues[1].toInt() to it.groupValues[2].toInt() }
            .toList()
    }
}
