package com.bscan.app.export

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import com.bscan.app.core.model.DocumentGrid
import com.bscan.app.core.model.DocumentStyle
import com.bscan.app.core.model.PageMargin
import com.bscan.app.core.model.PageTemplate
import com.bscan.app.core.model.Paginator
import java.io.File

/**
 * Writes the extracted text onto A4 pages with the chosen template. Uses the platform text layout, so
 * Arabic is shaped and each paragraph picks its own direction (RTL Arabic, LTR English, mixed lines).
 * Each scanned page's text starts a new PDF page and flows onto more pages when long.
 */
object TextDocumentPdf {
    private const val PAGE_W = 595
    private const val PAGE_H = 842

    fun write(texts: List<String>, style: DocumentStyle, out: File) {
        val doc = PdfDocument()
        try {
            val margin = (PAGE_W * style.margin.fraction).toInt()
            val width = PAGE_W - 2 * margin
            val usable = PAGE_H - 2 * margin
            val ink = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(25, 25, 30); textSize = style.fontSize }
            val rule = Paint().apply { color = Color.rgb(184, 199, 224); strokeWidth = 0.7f }
            var pageNo = 0
            val sources = texts.filter { it.isNotBlank() }.ifEmpty { listOf("") }
            for (text in sources) {
                val layout = StaticLayout.Builder.obtain(text, 0, text.length, ink, width)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR)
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
