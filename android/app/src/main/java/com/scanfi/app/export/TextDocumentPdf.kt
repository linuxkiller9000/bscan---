package com.scanfi.app.export

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristic
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import com.scanfi.app.core.model.DocumentGrid
import com.scanfi.app.core.model.LineDirection
import com.scanfi.app.core.model.DocumentStyle
import com.scanfi.app.core.model.PageMargin
import com.scanfi.app.core.model.PageTemplate
import com.scanfi.app.core.model.SameLayout
import com.scanfi.app.core.model.TextLayoutMode
import com.scanfi.app.ocr.OcrLine
import com.scanfi.app.core.model.Paginator
import java.io.File
import kotlin.math.ceil

/**
 * Writes the extracted text onto A4 pages with the chosen template. Uses the platform text layout, so
 * Arabic is shaped and each paragraph picks its own direction (RTL Arabic, LTR English, mixed lines).
 * Each scanned page's text starts a new PDF page and flows onto more pages when long.
 */
object TextDocumentPdf {
    private const val PAGE_W = 595
    private const val PAGE_H = 842

    /** One scanned page's text, its line boxes and the page's own aspect (width/height), for same layout. */
    data class TextPage(val text: String, val lines: List<OcrLine> = emptyList(), val aspect: Float = 1f / 1.414f)

    fun write(pages: List<TextPage>, style: DocumentStyle, out: File) {
        val doc = PdfDocument()
        try {
            val margin = (PAGE_W * style.margin.fraction).toInt()
            val width = PAGE_W - 2 * margin
            val usable = PAGE_H - 2 * margin
            val ink = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(25, 25, 30); textSize = style.fontSize }
            val rule = Paint().apply { color = Color.rgb(184, 199, 224); strokeWidth = 0.7f }
            var pageNo = 0
            val sources = pages.filter { it.text.isNotBlank() || it.lines.isNotEmpty() }.ifEmpty { listOf(TextPage("")) }
            for (source in sources) {
                val text = source.text
                // Same layout: his words back where they were on the scan, on clean paper.
                if (style.layoutMode == TextLayoutMode.SAME_LAYOUT && source.lines.isNotEmpty()) {
                    pageNo++
                    val page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNo).create())
                    drawSameLayout(page.canvas, source, margin, width, usable)
                    doc.finishPage(page)
                    continue
                }
                val layout = StaticLayout.Builder.obtain(text, 0, text.length, ink, width)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setTextDirection(DominantScriptDirection)
                    .setLineSpacing(0f, style.lineSpacing)
                    .setIncludePad(false)
                    .build()
                val bottoms = IntArray(layout.lineCount) { layout.getLineBottom(it) }
                // One line height for the whole document: the layout's own, so the rules follow the text.
                val step = if (bottoms.size >= 2) (bottoms[1] - bottoms[0]).toFloat()
                else DocumentGrid.lineStep(style.fontSize, style.lineSpacing)
                for (range in Paginator.split(bottoms, usable)) {
                    pageNo++
                    val page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNo).create())
                    val c = page.canvas
                    c.drawColor(Color.rgb(255, 254, 249))
                    val top = if (range.isEmpty()) 0 else if (range.first == 0) 0 else bottoms[range.first - 1]
                    val bottom = if (range.isEmpty()) 0 else bottoms[range.last]
                    val pageBottoms = IntArray(range.count()) { bottoms[range.first + it] - top }
                    drawTemplate(c, style, rule, margin, pageBottoms, step)
                    if (!range.isEmpty()) {
                        c.save()
                        c.translate(margin.toFloat(), (margin - top).toFloat())
                        c.clipRect(0, top, width, bottom)
                        layout.draw(c)
                        c.restore()
                    }
                    doc.finishPage(page)
                }
            }
            out.outputStream().use { doc.writeTo(it) }
        } finally {
            doc.close()
        }
    }

    /**
     * Direction by dominant script, not by first character: a numbered Arabic question begins with a digit
     * and would otherwise be laid out left to right with its Arabic run in the wrong place.
     */
    private object DominantScriptDirection : TextDirectionHeuristic {
        override fun isRtl(chars: CharArray?, start: Int, count: Int): Boolean {
            if (chars == null) return false
            return LineDirection.of(String(chars, start, count)) == LineDirection.Direction.RTL
        }

        override fun isRtl(chars: CharSequence?, start: Int, count: Int): Boolean {
            if (chars == null) return false
            return LineDirection.of(chars.subSequence(start, start + count).toString()) == LineDirection.Direction.RTL
        }
    }

    /**
     * Every recognised line drawn at its own place, sized by its own box, on a blank page. No rules: the
     * positions are the scan's, so a fixed rule pitch would cut through them.
     */
    private fun drawSameLayout(c: Canvas, page: TextPage, margin: Int, width: Int, usable: Int) {
        c.drawColor(Color.rgb(255, 254, 249))
        val ink = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(25, 25, 30) }
        val placed = SameLayout.place(page.lines, width.toFloat(), usable.toFloat(), page.aspect, maxTextSize = 48f)
        for (p in placed) {
            ink.textSize = p.textSize
            val text = p.line.text
            if (text.isBlank()) continue
            // A line that is longer than its box (an edited line, a bad box) grows sideways instead of
            // spilling onto the line below it.
            val needed = ink.measureText(text)
            val runLength = if (p.rotationDegrees == 90 || p.rotationDegrees == 270) p.height else p.width
            val boxW = maxOf(runLength, needed + 2f)
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, ink, ceil(boxW).toInt().coerceAtLeast(4))
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR)
                .setLineSpacing(0f, 1f)
                .setIncludePad(false)
                .setMaxLines(1)
                .build()
            val cx = margin + p.x + p.width / 2f
            val cy = margin + p.y + p.height / 2f
            c.save()
            if (p.rotationDegrees == 90 || p.rotationDegrees == 270) {
                c.rotate(p.rotationDegrees.toFloat(), cx, cy)
                c.translate(cx - boxW / 2f, cy - layout.height / 2f)
            } else {
                c.translate(margin + p.x, cy - layout.height / 2f)
            }
            layout.draw(c)
            c.restore()
        }
    }

    /**
     * Rules come from the shared grid: one under every text line, then the same pitch to the bottom of the
     * page. [pageBottoms] are the line bottoms of this page, relative to the top of its text block.
     */
    private fun drawTemplate(c: Canvas, style: DocumentStyle, p: Paint, margin: Int, pageBottoms: IntArray, step: Float) {
        if (style.template == PageTemplate.PLAIN) return
        val x0 = margin * 0.6f; val x1 = PAGE_W - margin * 0.6f
        val usable = (PAGE_H - 2 * margin).toFloat()
        for (ry in DocumentGrid.rulePositions(pageBottoms, step, usable)) {
            val y = margin + ry
            c.drawLine(x0, y, x1, y, p)
        }
        if (style.template == PageTemplate.GRID) {
            // Squares of one line height, starting at the left margin, so a character cell is a square.
            var x = margin + step
            val yTop = margin.toFloat(); val yEnd = (PAGE_H - margin).toFloat()
            while (x <= x1) { c.drawLine(x, yTop, x, yEnd, p); x += step }
        }
    }
}
