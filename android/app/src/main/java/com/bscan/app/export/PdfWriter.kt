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
    /**
     * One line of text for the invisible layer: its words in the image's own normalised coordinates, so the
     * text sits exactly on the words in the scan and a reader can select or search it.
     */
    data class TextLine(val text: String, val left: Float, val top: Float, val right: Float, val bottom: Float, val rotationDegrees: Int = 0)

    fun addJpegPage(
        jpeg: ByteArray,
        imageWidthPx: Int,
        imageHeightPx: Int,
        pageWidthPt: Float,
        pageHeightPt: Float,
        textLines: List<TextLine> = emptyList(),
        arabicFont: ByteArray? = null,
    ) {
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
        arabicUsed = false
        val text = textStream(textLines, imageWidthPx, imageHeightPx, dw, dh, dx, dy, arabicFont)
        val content = ("q ${f(dw)} 0 0 ${f(dh)} ${f(dx)} ${f(dy)} cm /Im0 Do Q\n" + text)
            .toByteArray(Charsets.ISO_8859_1)

        val contentId = newObject()
        writeObjectHeader(contentId)
        out.write("<< /Length ${content.size} >>\nstream\n".toByteArray(Charsets.ISO_8859_1))
        out.write(content)
        out.write("\nendstream\nendobj\n".toByteArray(Charsets.ISO_8859_1))

        val pageId = newObject()
        writeObjectHeader(pageId)
        out.write(
            ("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ${f(pageWidthPt)} ${f(pageHeightPt)}] " +
                "/Resources << /XObject << /Im0 $imageId 0 R >> " +
                (if (text.isEmpty()) "" else "/Font << /F1 ${fontObjectId()} 0 R" + (if (arabicUsed) " /F2 ${arabicFontObjectId(arabicFont!!)} 0 R" else "") + " >> ") +
                "/ProcSet [/PDF /ImageC /Text] >> " +
                "/Contents $contentId 0 R >>\nendobj\n").toByteArray(Charsets.ISO_8859_1),
        )
        pageObjectIds.add(pageId)
    }

    private var fontId = 0
    private var arabicId = 0
    private var arabicFontBytes: ByteArray? = null
    private var arabicUsed = false
    private var arabicGlyphs = LinkedHashMap<Int, Int>()   // glyph id -> unicode

    /**
     * A Type0 font with the bundled Arabic face, written as /Identity-H: the "character code" in the PDF is
     * the glyph id, and the ToUnicode map below turns each glyph back into the character it stands for, so a
     * reader copies and searches real Arabic instead of nothing.
     */
    private fun arabicFontObjectId(font: ByteArray): Int {
        arabicFontBytes = font
        if (arabicId != 0) return arabicId
        arabicId = newObject()
        return arabicId
    }

    private fun writeArabicFont(font: ByteArray) {
        val type0 = arabicId
        val descendant = newObject()
        val descriptor = newObject()
        val fileObj = newObject()
        val toUnicode = newObject()

        writeObjectHeader(type0)
        out.write(
            ("<< /Type /Font /Subtype /Type0 /BaseFont /NotoNaskhArabic /Encoding /Identity-H " +
                "/DescendantFonts [$descendant 0 R] /ToUnicode $toUnicode 0 R >>\nendobj\n").toByteArray(Charsets.ISO_8859_1),
        )
        writeObjectHeader(descendant)
        out.write(
            ("<< /Type /Font /Subtype /CIDFontType2 /BaseFont /NotoNaskhArabic " +
                "/CIDSystemInfo << /Registry (Adobe) /Ordering (Identity) /Supplement 0 >> " +
                "/FontDescriptor $descriptor 0 R /CIDToGIDMap /Identity /DW 1000 >>\nendobj\n").toByteArray(Charsets.ISO_8859_1),
        )
        writeObjectHeader(descriptor)
        out.write(
            ("<< /Type /FontDescriptor /FontName /NotoNaskhArabic /Flags 4 /FontBBox [0 -500 1200 1200] " +
                "/ItalicAngle 0 /Ascent 1000 /Descent -300 /CapHeight 700 /StemV 80 /FontFile2 $fileObj 0 R >>\nendobj\n")
                .toByteArray(Charsets.ISO_8859_1),
        )
        writeObjectHeader(fileObj)
        out.write("<< /Length ${font.size} /Length1 ${font.size} >>\nstream\n".toByteArray(Charsets.ISO_8859_1))
        out.write(font)
        out.write("\nendstream\nendobj\n".toByteArray(Charsets.ISO_8859_1))

        val cmap = buildString {
            append("/CIDInit /ProcSet findresource begin\n12 dict begin\nbegincmap\n")
            append("/CIDSystemInfo << /Registry (Adobe) /Ordering (UCS) /Supplement 0 >> def\n")
            append("/CMapName /Adobe-Identity-UCS def\n/CMapType 2 def\n")
            append("1 begincodespacerange\n<0000> <FFFF>\nendcodespacerange\n")
            val entries = arabicGlyphs.entries.toList()
            entries.chunked(100).forEach { chunk ->
                append("${chunk.size} beginbfchar\n")
                for ((gid, cp) in chunk) {
                    append("<%04X> <%04X>\n".format(gid, cp))
                }
                append("endbfchar\n")
            }
            append("endcmap\nCMapName currentdict /CMap defineresource pop\nend\nend\n")
        }
        writeObjectHeader(toUnicode)
        out.write("<< /Length ${cmap.length} >>\nstream\n$cmap\nendstream\nendobj\n".toByteArray(Charsets.ISO_8859_1))
    }

    /**
     * Helvetica, one of the base 14 fonts: no embedding, and enough for Latin text. The object number is
     * reserved when a page first needs it and the object itself is written in finish(), because writing it
     * mid-page would put one object inside another.
     */
    private fun fontObjectId(): Int {
        if (fontId == 0) fontId = newObject()
        return fontId
    }

    /**
     * The invisible text layer: rendering mode 3 means "do not paint", so the scan looks untouched while the
     * words are really there. Each line is placed where its box sits on the image, turned if it was turned.
     * Characters the base font cannot encode (Arabic, for one) are left out rather than written as noise.
     */
    private fun textStream(
        lines: List<TextLine>,
        imageWidthPx: Int,
        imageHeightPx: Int,
        dw: Float,
        dh: Float,
        dx: Float,
        dy: Float,
        arabicFont: ByteArray?,
    ): String {
        if (lines.isEmpty()) return ""
        val sx = dw / imageWidthPx
        val sy = dh / imageHeightPx
        val sb = StringBuilder()
        val gids = if (arabicFont != null) TrueTypeCmap.glyphIds(arabicFont) else emptyMap()
        for (line in lines) {
            val arabic = arabicFont != null && line.text.any { it.code > 0xFF }
            val encodable = if (arabic) "" else encodeWinAnsi(line.text)
            if (encodable.isEmpty() && !arabic) continue
            val shown = if (arabic) line.text else encodable
            // A turned line's font comes from the box width: its height runs along the words.
            val turned = line.rotationDegrees.mod(360) == 90 || line.rotationDegrees.mod(360) == 270
            val hPts = if (turned) (line.right - line.left) * imageWidthPx * sx
            else (line.bottom - line.top) * imageHeightPx * sy
            // Fit the words inside their own box: a long line at box height would run off the page, and
            // selection only works on text that is actually on the page.
            val runPts = if (turned) (line.bottom - line.top) * imageHeightPx * sy
            else (line.right - line.left) * imageWidthPx * sx
            val byWidth = runPts / (0.5f * shown.length.coerceAtLeast(1))
            val size = minOf(hPts * 0.8f, byWidth).coerceIn(1f, 200f)
            val x = dx + line.left * imageWidthPx * sx
            val yTop = dy + dh - line.top * imageHeightPx * sy
            val y = yTop - hPts * 0.78f
            val rotation = line.rotationDegrees.mod(360)
            // The text matrix carries position and turn only; the font size comes from Tf, so a unit
            // matrix here is what stops the glyphs being scaled twice.
            val matrix = when (rotation) {
                90 -> "0 1 -1 0 ${f(x)} ${f(yTop - runPts)}"
                270 -> "0 -1 1 0 ${f(x + hPts)} ${f(y)}"
                180 -> "-1 0 0 -1 ${f(x + hPts)} ${f(yTop)}"
                else -> "1 0 0 1 ${f(x)} ${f(y)}"
            }
            if (arabic) {
                val visual = com.bscan.app.ocr.paddle.BidiOrder.logicalToVisual(line.text)
                val runs = scriptRuns(visual)
                if (rotation == 0 && runs.size > 1) {
                    // A line that mixes scripts: each run is written with the font that can draw it, at its
                    // share of the line box, so an Arabic line with English words in it is searchable in
                    // both instead of losing its Latin words to the Arabic face. The layer is invisible, so
                    // proportional positions are enough and readers sort the runs by position.
                    val total = runs.sumOf { it.second.length }.coerceAtLeast(1)
                    var before = 0
                    for ((runArabic, runText) in runs) {
                        val runW = runPts * runText.length / total
                        val runX = x + runPts * before / total
                        before += runText.length
                        if (runW < 0.5f || runText.isBlank()) continue
                        val runSize = minOf(
                            hPts * 0.8f,
                            runW / (0.5f * runText.length.coerceAtLeast(1)),
                        ).coerceIn(1f, 200f)
                        val runMatrix = "1 0 0 1 ${f(runX)} ${f(y)}"
                        if (runArabic) {
                            val hex = StringBuilder()
                            for (c in runText) {
                                val gid = gids[c.code] ?: continue
                                arabicGlyphs[gid] = c.code
                                hex.append("%04X".format(gid))
                            }
                            if (hex.isEmpty()) continue
                            arabicUsed = true
                            sb.append("BT 3 Tr /F2 ${f(runSize)} Tf ").append(runMatrix)
                                .append(" Tm <").append(hex).append("> Tj ET\n")
                        } else {
                            val enc = encodeWinAnsi(runText)
                            if (enc.isEmpty()) continue
                            sb.append("BT 3 Tr /F1 ${f(runSize)} Tf ").append(runMatrix)
                                .append(" Tm (").append(enc).append(") Tj ET\n")
                        }
                    }
                    continue
                }
                // Glyph ids in logical order, and every glyph registered for the ToUnicode map, so the text
                // comes back as readable Arabic when it is copied or searched.
                val hex = StringBuilder()
                // Visual order: a reader reorders RTL runs itself, so storing logical order makes the
                // copied text come back reversed (measured with pdftotext).
                for (c in com.bscan.app.ocr.paddle.BidiOrder.logicalToVisual(line.text)) {
                    val gid = gids[c.code] ?: continue
                    arabicGlyphs[gid] = c.code
                    hex.append("%04X".format(gid))
                }
                if (hex.isEmpty()) continue
                arabicUsed = true
                sb.append("BT 3 Tr /F2 ${f(size)} Tf ").append(matrix).append(" Tm <").append(hex).append("> Tj ET\n")
            } else {
                sb.append("BT 3 Tr /F1 ${f(size)} Tf ").append(matrix).append(" Tm (").append(encodable).append(") Tj ET\n")
            }
        }
        return sb.toString()
    }

    /** Runs of Arabic and non-Arabic characters in a visual-order line, so each can use its own font. */
    private fun scriptRuns(text: String): List<Pair<Boolean, String>> {
        val out = ArrayList<Pair<Boolean, String>>()
        val sb = StringBuilder()
        var current = false
        var started = false
        for (c in text) {
            val block = Character.UnicodeBlock.of(c)
            val isArabic = block == Character.UnicodeBlock.ARABIC ||
                block == Character.UnicodeBlock.ARABIC_PRESENTATION_FORMS_A ||
                block == Character.UnicodeBlock.ARABIC_PRESENTATION_FORMS_B
            if (!started) { current = isArabic; started = true }
            if (isArabic != current) {
                out += current to sb.toString()
                sb.clear()
                current = isArabic
            }
            sb.append(c)
        }
        if (sb.isNotEmpty()) out += current to sb.toString()
        return out
    }

    /**
     * PDF literal string for the text, or "" when nothing in it can be drawn. A character Helvetica cannot
     * encode (a euro sign, a CJK glyph) is dropped on its own: dropping the whole line would make an
     * otherwise ordinary English sentence unsearchable because of one symbol.
     */
    private fun encodeWinAnsi(text: String): String {
        val sb = StringBuilder()
        for (c in text) {
            val code = c.code
            if (code < 32 || code > 255) continue
            when (c) {
                '(' -> sb.append("\\(")
                ')' -> sb.append("\\)")
                '\\' -> sb.append("\\\\")
                else -> sb.append(c)
            }
        }
        val out = sb.toString().trim()
        return if (out.any { it.isLetterOrDigit() }) out else ""
    }

    fun finish() {
        if (finished) return
        check(pageObjectIds.isNotEmpty()) { "A PDF needs at least one page" }
        if (arabicId != 0 && arabicGlyphs.isNotEmpty()) writeArabicFont(arabicFontBytes!!)
        if (fontId != 0) {
            writeObjectHeader(fontId)
            out.write(
                ("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>\nendobj\n")
                    .toByteArray(Charsets.ISO_8859_1),
            )
        }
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
