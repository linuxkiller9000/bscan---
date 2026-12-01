package com.bscan.app.export

import android.graphics.Bitmap
import com.bscan.app.core.model.ScanProject
import com.bscan.app.processing.PageRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlin.coroutines.coroutineContext

enum class PdfQuality(val maxLongEdgePx: Int, val jpegQuality: Int, val label: String) {
    SMALL(1240, 60, "Small (about 100 dpi)"),
    BALANCED(1754, 75, "Balanced (about 150 dpi)"),
    HIGH(2480, 88, "High (about 210 dpi)"),
}

class PdfExporter(private val renderer: PageRenderer, private val exportsDir: () -> File) {

    /** Renders and writes one page at a time, so at most one full bitmap is in memory. */
    suspend fun export(project: ScanProject, quality: PdfQuality, onProgress: (done: Int, total: Int) -> Unit): File =
        withContext(Dispatchers.IO) {
            if (project.pages.isEmpty()) throw IOException("This project has no pages to export")
            val dir = exportsDir().apply { mkdirs() }
            val target = File(dir, safeFileName(project.name) + ".pdf")
            val temp = File(dir, ".${target.name}.tmp")
            try {
                PdfWriter(temp.outputStream().buffered()).use { pdf ->
                    project.pages.forEachIndexed { index, page ->
                        coroutineContext.ensureActive()
                        onProgress(index, project.pages.size)
                        val bmp = renderer.render(page.originalFilePath, page.edits, quality.maxLongEdgePx)
                        try {
                            val bos = ByteArrayOutputStream(256 * 1024)
                            if (!bmp.compress(Bitmap.CompressFormat.JPEG, quality.jpegQuality, bos)) {
                                throw IOException("Could not compress page ${index + 1}")
                            }
                            val (pw, ph) = PdfWriter.pageSizeFor(bmp.width, bmp.height)
                            pdf.addJpegPage(bos.toByteArray(), bmp.width, bmp.height, pw, ph)
                        } finally {
                            bmp.recycle()
                        }
                    }
                    pdf.finish()
                }
                onProgress(project.pages.size, project.pages.size)
                if (target.exists()) target.delete()
                if (!temp.renameTo(target)) throw IOException("Could not save the PDF")
                target
            } finally {
                if (temp.exists()) temp.delete()
            }
        }

    companion object {
        fun safeFileName(name: String): String {
            val cleaned = name.trim().replace(Regex("[^\\p{L}\\p{N}._ -]"), "_").replace(Regex("\\s+"), " ").take(60).trim('.', ' ')
            return cleaned.ifEmpty { "BScan" }
        }
    }
}
