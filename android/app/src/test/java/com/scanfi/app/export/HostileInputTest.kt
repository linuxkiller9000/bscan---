package com.scanfi.app.export

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.scanfi.app.core.model.ScanPage
import com.scanfi.app.core.model.ScanProject
import com.scanfi.app.processing.PageRenderer
import com.scanfi.app.processing.UvDocCorrector
import com.scanfi.app.models.ModelStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.IOException

/**
 * The flows nobody types on purpose: an empty project, a truncated file, a file that is not an image, a
 * project of two hundred pages, two exports at once, and a directory that cannot be written.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class HostileInputTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val context get() = RuntimeEnvironment.getApplication()
    private val exports: File by lazy { tmp.newFolder("exports") }
    private val pages: File by lazy { tmp.newFolder("pages") }

    private fun exporter(): PdfExporter {
        val store = ModelStore(context)
        return PdfExporter(PageRenderer(UvDocCorrector(store)), { exports })
    }

    private fun pageImage(name: String, w: Int = 240, h: Int = 320): File {
        val f = File(pages, name)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(bmp).drawColor(Color.WHITE)
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 80, it) }
        bmp.recycle()
        return f
    }

    private fun page(id: String, path: String, order: Int = 0) = ScanPage(
        id = id, projectId = "p", pageOrder = order, displayName = id,
        originalFilePath = path, thumbnailFilePath = null, widthPx = 240, heightPx = 320,
        fileSizeBytes = File(path).length().coerceAtLeast(0), mimeType = "image/jpeg",
        createdAtEpochMs = 0,
    )

    private fun project(vararg pages: ScanPage) = ScanProject(
        id = "p", name = "Project", createdAtEpochMs = 0, updatedAtEpochMs = 0,
        pageCount = pages.size, coverThumbnailPath = null, pages = pages.toList(),
    )

    @Test
    fun anEmptyProjectSaysSoInsteadOfWritingAnEmptyPdf() = runBlocking {
        val ex = exporter()
        try {
            ex.export(project(), PdfQuality.BALANCED, searchable = false) { _, _ -> }
            fail("an empty project must not export")
        } catch (e: ExportException) {
            assertEquals(ExportException.Reason.NO_PAGES, e.reason)
        }
        assertTrue("no file may be left behind", exports.listFiles().isNullOrEmpty())
    }

    @Test
    fun aTruncatedFileIsSkippedAndTheOtherPagesStillExport() = runBlocking {
        val good1 = pageImage("a.jpg")
        val bad = File(pages, "b.jpg").apply { writeBytes(ByteArray(64) { 0x11 }) }
        val good2 = pageImage("c.jpg")
        val ex = exporter()
        val result = ex.export(
            project(page("1", good1.path), page("2", bad.path, 1), page("3", good2.path, 2)),
            PdfQuality.BALANCED, searchable = false,
        ) { _, _ -> }
        assertEquals("two pages exported", 2, result.pages)
        assertEquals("one page skipped", 1, result.skipped)
        assertTrue("the PDF exists and is not empty", result.file.length() > 1000)
    }

    @Test
    fun aFileThatIsNotAnImageIsSkipped() = runBlocking {
        val text = File(pages, "notes.jpg").apply { writeText("this is not a photo, it is a sentence") }
        val good = pageImage("a.jpg")
        val ex = exporter()
        val result = ex.export(project(page("1", text.path), page("2", good.path, 1)), PdfQuality.BALANCED, searchable = false) { _, _ -> }
        assertEquals(1, result.pages)
        assertEquals(1, result.skipped)
    }

    @Test
    fun everyPageUnreadableIsAnErrorNotAnEmptyPdf() = runBlocking {
        val bad = File(pages, "b.jpg").apply { writeBytes(ByteArray(32)) }
        val ex = exporter()
        try {
            ex.export(project(page("1", bad.path)), PdfQuality.BALANCED, searchable = false) { _, _ -> }
            fail("a PDF with no readable page must be an error")
        } catch (e: ExportException) {
            assertEquals(ExportException.Reason.NONE_READABLE, e.reason)
        }
    }

    @Test
    fun twoHundredPagesExport() = runBlocking {
        val ex = exporter()
        val image = pageImage("one.jpg")
        val pages = (0 until 200).map { page("$it", image.path, it) }
        val started = System.currentTimeMillis()
        val result = ex.export(project(*pages.toTypedArray()), PdfQuality.SMALL, searchable = false) { _, _ -> }
        val ms = System.currentTimeMillis() - started
        assertEquals(200, result.pages)
        val text = String(result.file.readBytes(), Charsets.ISO_8859_1)
        val pageObjects = Regex("/Type /Page[^s]").findAll(text).count()
        assertEquals("every page must be in the file", 200, pageObjects)
        println("200-page export: ${result.file.length()} B in $ms ms")
    }

    @Test
    fun twoExportsAtOnceDoNotCorruptEachOther() = runBlocking {
        val ex = exporter()
        val image = pageImage("one.jpg")
        val p = project(page("1", image.path))
        // Two screens exporting the same project at the same moment is what a fast double tap can do.
        val a = async(Dispatchers.Default) {
            runCatching { ex.export(p, PdfQuality.BALANCED, searchable = false) { _, _ -> } }
        }
        val b = async(Dispatchers.Default) {
            runCatching { ex.export(p, PdfQuality.SMALL, searchable = false) { _, _ -> } }
        }
        val ra = a.await(); val rb = b.await()
        val ok = listOf(ra, rb).count { it.isSuccess }
        assertTrue("at least one export must succeed", ok >= 1)
        listOf(ra, rb).forEach { r ->
            r.getOrNull()?.let { res ->
                assertTrue("a reported export must be a real PDF", res.file.length() > 500)
                val head = res.file.readBytes().take(5).toByteArray().toString(Charsets.ISO_8859_1)
                assertEquals("a reported export must start with a PDF header", "%PDF-", head)
            }
        }
        assertTrue("no temp file may be left behind", exports.listFiles().orEmpty().none { it.name.endsWith(".tmp") })
    }

    @Test
    fun aDirectoryThatCannotBeWrittenIsReported() = runBlocking {
        val ex = exporter()
        val image = pageImage("one.jpg")
        exports.setWritable(false)
        try {
            ex.export(project(page("1", image.path)), PdfQuality.BALANCED, searchable = false) { _, _ -> }
            fail("writing into a read-only directory must fail loudly")
        } catch (e: ExportException) {
            assertEquals("a storage failure has a reason the screen can say in the person's language",
                ExportException.Reason.WRITE_FAILED, e.reason)
        } finally {
            exports.setWritable(true)
        }
    }
}
