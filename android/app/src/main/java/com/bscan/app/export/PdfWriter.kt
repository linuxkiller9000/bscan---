package com.bscan.app.export

import java.io.ByteArrayOutputStream
import java.io.OutputStream

/**
 * Minimal streaming PDF 1.4 writer for JPEG pages. Each page is one DCT-encoded image, so a
 * page costs only its compressed bytes in memory and the file is readable by any PDF viewer.
 * Objects are written as they arrive; only the small cross-reference table is kept.
 */
class PdfWriter(output: OutputStream) : AutoCloseable {

    private val out = CountingStream(output)
    private val offsets = ArrayList<Long>()      // offset of object number i+1
    private val pageObjectIds = ArrayList<Int>()
    private var finished = false

    init {
        out.write("%PDF-1.4\n%\u00e2\u00e3\u00cf\u00d3\n".toByteArray(Charsets.ISO_8859_1))
        offsets.add(-1) // object 1: catalog, written in finish()
        offsets.add(-1) // object 2: pages tree, written in finish()
    }

    val pageCount: Int get() = pageObjectIds.size

    /** Page box in PDF points (1/72 inch). The image is scaled to fit, centred, aspect preserved. */
    fun addJpegPage(jpeg: ByteArray, imageWidthPx: Int, imageHeightPx: Int, pageWidthPt: Float, pageHeightPt: Float) {
        check(!finished) { "PDF already finished" }
        require(imageWidthPx > 0 && imageHeightPx > 0) { "bad image size" }
        val imageId = newObject()
        writeObjectHeader(imageId)
        out.write(
            ("<< /Type /XObject /Subtype /Image /Width $imageWidthPx /Height $imageHeightPx " +
                "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${jpeg.size} >>\nstream\n")
                .toByteArray(Charsets.ISO_8859_1),
        )
        out.write(jpeg)
        out.write("\nendstream\nendobj\n".toByteArray(Charsets.ISO_8859_1))

        val scale = minOf(pageWidthPt / imageWidthPx, pageHeightPt / imageHeightPx)
        val dw = imageWidthPx * scale
        val dh = imageHeightPx * scale
        val dx = (pageWidthPt - dw) / 2f
        val dy = (pageHeightPt - dh) / 2f
        val content = "q ${f(dw)} 0 0 ${f(dh)} ${f(dx)} ${f(dy)} cm /Im0 Do Q".toByteArray(Charsets.ISO_8859_1)

        val contentId = newObject()
        writeObjectHeader(contentId)
        out.write("<< /Length ${content.size} >>\nstream\n".toByteArray(Charsets.ISO_8859_1))
        out.write(content)
        out.write("\nendstream\nendobj\n".toByteArray(Charsets.ISO_8859_1))

        val pageId = newObject()
        writeObjectHeader(pageId)
        out.write(
            ("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ${f(pageWidthPt)} ${f(pageHeightPt)}] " +
                "/Resources << /XObject << /Im0 $imageId 0 R >> /ProcSet [/PDF /ImageC] >> " +
                "/Contents $contentId 0 R >>\nendobj\n").toByteArray(Charsets.ISO_8859_1),
        )
        pageObjectIds.add(pageId)
    }

    fun finish() {
        if (finished) return
        check(pageObjectIds.isNotEmpty()) { "A PDF needs at least one page" }
        offsets[0] = out.count
        out.write("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n".toByteArray(Charsets.ISO_8859_1))
        offsets[1] = out.count
        val kids = pageObjectIds.joinToString(" ") { "$it 0 R" }
        out.write("2 0 obj\n<< /Type /Pages /Kids [$kids] /Count ${pageObjectIds.size} >>\nendobj\n".toByteArray(Charsets.ISO_8859_1))
        val xrefStart = out.count
        val sb = StringBuilder()
        sb.append("xref\n0 ${offsets.size + 1}\n0000000000 65535 f \n")
        for (o in offsets) sb.append("%010d 00000 n \n".format(o))
        sb.append("trailer\n<< /Size ${offsets.size + 1} /Root 1 0 R >>\nstartxref\n$xrefStart\n%%EOF\n")
        out.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
        out.flush()
        finished = true
    }

    override fun close() {
        out.flush()
        out.close()
    }

    private fun newObject(): Int { offsets.add(-1); return offsets.size }

    private fun writeObjectHeader(id: Int) {
        offsets[id - 1] = out.count
        out.write("$id 0 obj\n".toByteArray(Charsets.ISO_8859_1))
    }

    private fun f(v: Float): String = "%.2f".format(java.util.Locale.US, v)

    private class CountingStream(private val inner: OutputStream) : OutputStream() {
        var count = 0L
        override fun write(b: Int) { inner.write(b); count++ }
        override fun write(b: ByteArray, off: Int, len: Int) { inner.write(b, off, len); count += len }
        override fun flush() = inner.flush()
        override fun close() = inner.close()
    }

    companion object {
        const val A4_WIDTH_PT = 595.28f
        const val A4_HEIGHT_PT = 841.89f

        /** A4 in the same orientation as the image. */
        fun pageSizeFor(imageW: Int, imageH: Int): Pair<Float, Float> =
            if (imageW > imageH) A4_HEIGHT_PT to A4_WIDTH_PT else A4_WIDTH_PT to A4_HEIGHT_PT

        fun toBytes(block: (PdfWriter) -> Unit): ByteArray {
            val bos = ByteArrayOutputStream()
            PdfWriter(bos).use { block(it); it.finish() }
            return bos.toByteArray()
        }
    }
}
