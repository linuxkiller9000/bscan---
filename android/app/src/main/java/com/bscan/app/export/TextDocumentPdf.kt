package com.bscan.app.export

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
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
                for (range in Paginator.split(bottoms, usable)) {
                    pageNo++
                    val page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNo).create())
                    val c = page.canvas
                    c.drawColor(Color.rgb(255, 254, 249))
                    val top = if (range.isEmpty()) 0 else if (range.first == 0) 0 else bottoms[range.first - 1]
                    val bottom = if (range.isEmpty()) 0 else bottoms[range.last]
                    drawTemplate(c, style, rule, margin, top, bottom, bottoms, range)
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

    private fun drawTemplate(c: Canvas, style: DocumentStyle, p: Paint, margin: Int, top: Int, bottom: Int, bottoms: IntArray, range: IntRange) {
        if (style.template == PageTemplate.PLAIN) return
        val step = maxOf(8f, style.fontSize * style.lineSpacing)
        val x0 = margin * 0.6f; val x1 = PAGE_W - margin * 0.6f
        val yEnd = (PAGE_H - margin).toFloat()
        // Rules sit exactly under each laid-out line, then continue down the empty rest of the page.
        for (i in range) { val y = (margin + bottoms[i] - top).toFloat(); c.drawLine(x0, y, x1, y, p) }
        var y = if (range.isEmpty()) margin + step else margin + (bottom - top) + step
        while (y <= yEnd) { c.drawLine(x0, y, x1, y, p); y += step }
        if (style.template == PageTemplate.GRID) {
            var x = x0
            while (x <= x1) { c.drawLine(x, margin.toFloat(), x, yEnd, p); x += step }
        }
    }
}
