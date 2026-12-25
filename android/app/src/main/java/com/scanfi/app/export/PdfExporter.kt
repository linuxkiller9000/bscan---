package com.scanfi.app.export

import android.graphics.Bitmap
import com.scanfi.app.core.model.ScanProject
import com.scanfi.app.processing.PageRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlin.coroutines.coroutineContext

enum class PdfQuality(val maxLongEdgePx: Int, val jpegQuality: Int) {
    SMALL(1240, 60),
    BALANCED(1754, 75),

    /**
     * 3508 px on A4 is 300 dpi, which is what a good scan means. A 12 MP still crops to roughly 2500-3000 px, so the
     * ceiling costs nothing when the source is smaller and never invents pixels when it is not: PageRenderer scales
     * down only, never up.
     */
    HIGH(3508, 90),
}

/**
 * The one place the default export quality is decided. Both the screen's placeholder state and the view model's own
 * state read this symbol, because the last version set the default in one of those two places while the other one -
 * the one actually used - kept exporting at 150 dpi.
 */
val DEFAULT_PDF_QUALITY: PdfQuality = PdfQuality.HIGH

class PdfExporter(
    private val renderer: PageRenderer,
    private val exportsDir: () -> File,
    /** The bundled Arabic face, used only for the invisible text layer. Null when it cannot be read. */
    private val arabicFont: () -> ByteArray? = { null },
) {

    /** What an export produced, including pages that could not be read. */
    data class Result(val file: File, val pages: Int, val skipped: Int)

    /** Renders and writes one page at a time, so at most one full bitmap is in memory. */
    suspend fun export(
        project: ScanProject,
        quality: PdfQuality,
        searchable: Boolean = true,
        range: PageRange = PageRange.all(project.pages.size),
        onProgress: (done: Int, total: Int) -> Unit,
    ): Result =
        withContext(Dispatchers.IO) {
            if (project.pages.isEmpty()) throw ExportException(ExportException.Reason.NO_PAGES)
            // Only the pages he picked, in project order; a range that no longer fits the project is clamped.
            val selected = range.slice(project.pages.size).map { project.pages[it] }
            val dir = exportsDir().apply { mkdirs() }
            // A process killed mid-export leaves its temp file behind; unique temp names mean they would
            // otherwise pile up forever.
            dir.listFiles { f -> f.isFile && f.name.startsWith(".") && f.name.endsWith(".tmp") }
                ?.filter { System.currentTimeMillis() - it.lastModified() > 60 * 60 * 1000 }
                ?.forEach { it.delete() }
            // Name collisions between two projects with the same name would silently overwrite one export.
            val target = File(dir, exportFileName(project.name, project.id))
            var skipped = 0
            // A unique temp name: two exports of the same project at once (a fast double tap, two screens)
            // would otherwise write into the same temp file and corrupt each other's PDF.
            val temp = File(dir, ".${target.name}.${java.util.UUID.randomUUID()}.tmp")
            try {
                PdfWriter(temp.outputStream().buffered()).use { pdf ->
                    selected.forEachIndexed { index, page ->
                        coroutineContext.ensureActive()
                        onProgress(index, selected.size)
                        // One unreadable page (file deleted, corrupt image) must not lose the whole PDF.
                        val bmp = try {
                            renderer.render(page.originalFilePath, page.edits, quality.maxLongEdgePx)
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (t: Throwable) {
                            skipped++
                            null
                        } ?: return@forEachIndexed
                        try {
                            val bos = ByteArrayOutputStream(256 * 1024)
                            if (!bmp.compress(Bitmap.CompressFormat.JPEG, quality.jpegQuality, bos)) {
                                throw IOException("Could not compress page ${index + 1}")
                            }
                            val (pw, ph) = PdfWriter.pageSizeFor(bmp.width, bmp.height)
                            pdf.addJpegPage(
                                bos.toByteArray(), bmp.width, bmp.height, pw, ph,
                                textLines = if (searchable) searchableLines(page) else emptyList(),
                                arabicFont = if (searchable) arabicFont() else null,
                            )
                        } finally {
                            bmp.recycle()
                        }
                    }
                    // Checked before finish(): finishing with no page throws a developer-level error, and
                    // the person needs a sentence they can act on.
                    if (skipped == selected.size) throw ExportException(ExportException.Reason.NONE_READABLE)
                    pdf.finish()
                }
                onProgress(selected.size, selected.size)
                if (target.exists() && !target.delete()) {
                    throw ExportException(ExportException.Reason.WRITE_FAILED, "could not replace the previous PDF")
                }
                if (!temp.renameTo(target)) {
                    throw ExportException(ExportException.Reason.WRITE_FAILED, "could not save the PDF")
                }
                pruneOldExports(dir, target)
                Result(target, selected.size - skipped, skipped)
            } catch (e: ExportException) {
                throw e
            } catch (e: java.io.IOException) {
                // Anything the filesystem refused becomes a reason the screen can translate.
                throw ExportException(ExportException.Reason.WRITE_FAILED, e.message, e)
            } finally {
                if (temp.exists()) temp.delete()
            }
        }

    /**
     * The words of a page as an invisible layer. Uses the same rule as the text document: a page he corrected
     * in flow mode has stale boxes, so its flow text is not used here either (that page gets no layer).
     */
    private fun searchableLines(page: com.scanfi.app.core.model.ScanPage): List<PdfWriter.TextLine> {
        val lines = com.scanfi.app.core.model.SameLayoutSource.lines(
            page.ocrLines, page.editedLines, page.editedText, page.ocrText,
        ) ?: return emptyList()
        return lines.map { PdfWriter.TextLine(it.text, it.left, it.top, it.right, it.bottom, it.rotationDegrees) }
    }

    /** Exports are copies; keeping every one of them would fill the phone. Keep the newest few. */
    private fun pruneOldExports(dir: File, keep: File) {
        val old = dir.listFiles { f -> f.isFile && f.name.endsWith(".pdf") && f.name != keep.name }
            ?.sortedByDescending { it.lastModified() }
            ?: return
        old.drop(MAX_KEPT_EXPORTS - 1).forEach { runCatching { it.delete() } }
    }

    companion object {
        private const val MAX_KEPT_EXPORTS = 10

        /** Two projects can share a name; the id suffix keeps their PDFs apart instead of overwriting. */
        fun exportFileName(projectName: String, projectId: String): String =
            safeFileName(projectName) + "-" + projectId.take(6) + ".pdf"

        fun safeFileName(name: String): String {
            val cleaned = name.trim().replace(Regex("[^\\p{L}\\p{N}._ -]"), "_").replace(Regex("\\s+"), " ").take(60).trim('.', ' ')
            return cleaned.ifEmpty { "BScan" }
        }
    }
}
