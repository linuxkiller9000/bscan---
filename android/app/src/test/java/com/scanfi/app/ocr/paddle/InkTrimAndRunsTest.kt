package com.scanfi.app.ocr.paddle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The two geometry fixes the readability harness measured on his kind of page: the box handed to the recogniser
 * has to be the line and not the line plus its neighbours, and a right-aligned page has to be read in the order it
 * was written.
 */
class InkTrimAndRunsTest {

    private fun crop(w: Int, h: Int, inkRows: IntRange, inkPerRow: Int): IntArray {
        val px = IntArray(w * h) { 0xFFFFFFFF.toInt() }
        for (y in inkRows) for (x in 0 until inkPerRow) px[y * w + x] = 0xFF000000.toInt()
        return px
    }

    @Test
    fun `a box with stubs of its neighbours is trimmed to the line it holds`() {
        // 80 px tall box over a 46 px line: the unclip reaches into the line above (descender stubs) and the line
        // below (ascender tips), which is exactly the case the harness measured at 0.55 confidence for a single
        // letter.
        val w = 200; val h = 80
        val px = crop(w, h, 17..62, inkPerRow = 150)
        // The neighbours: a few pixels at the very top and the very bottom.
        for (x in 0 until 3) { px[0 * w + x] = 0xFF000000.toInt(); px[1 * w + x] = 0xFF000000.toInt() }
        for (x in 0 until 3) { px[79 * w + x] = 0xFF000000.toInt(); px[78 * w + x] = 0xFF000000.toInt() }

        val rows = InkTrim.rows(px, w, h)!!

        // The line is rows 17..62; the air allowed is 12% of its 46 px height, so 5 px each side.
        assertTrue("trimmed to $rows", rows.first in 12..17)
        assertTrue("trimmed to $rows", rows.last in 62..67)
        assertTrue("the neighbour stubs must not be included", rows.first > 1 && rows.last < 78)
    }

    @Test
    fun `a crop with no ink is left alone rather than cropped to noise`() {
        val w = 40; val h = 30
        assertEquals(null, InkTrim.rows(IntArray(w * h) { 0xFFFFFFFF.toInt() }, w, h))
    }

    @Test
    fun `otsu finds the split between paper and ink`() {
        val lum = IntArray(100) { if (it < 20) 20 else 240 }
        val t = InkTrim.otsu(lum, 20, 240)
        assertTrue("threshold $t", t in 20..239)
    }

    /**
     * A right-aligned Arabic page: a title, and three paragraphs whose short last line sits at the same right edge
     * as the title. Before the split those tails clustered with the title and every paragraph's ending was read
     * straight after it.
     */
    @Test
    fun `a right-aligned page reads title, paragraph, its last line, then the next paragraph`() {
        val right = 340f
        fun line(x0: Float, y: Float, h: Float = 18f) = TextBox(x0, y, right, y + h, 0.9f)

        val title = line(240f, 10f)
        val p1 = (0 until 3).map { line(40f, 60f + it * 24f) } + line(250f, 132f)
        val p2 = (0 until 3).map { line(40f, 200f + it * 24f) } + line(255f, 272f)
        val p3 = (0 until 3).map { line(40f, 340f + it * 24f) } + line(260f, 412f)

        val order = LineGrouper.groupInColumns(listOf(title) + p1 + p2 + p3, rightToLeft = true)

        val flat = order.map { it.single() }
        assertEquals(listOf(title) + p1 + p2 + p3, flat)
    }


    /**
     * A page of nothing but long lines: a whiteboard, a poster, a short note. Every box is wider than the column
     * threshold, so there are no narrow boxes to cluster and no columns. This used to throw here - an empty list
     * ordered by its own top - and a page that read perfectly before came back as "OCR failed".
     */
    @Test
    fun `a page of only long lines reads top to bottom instead of failing`() {
        val boxes = (0 until 4).map { i ->
            TextBox(10f, 20f + i * 40f, 380f, 52f + i * 40f, 0.9f)
        }

        val order = LineGrouper.groupInColumns(boxes, rightToLeft = true)

        assertEquals(boxes.map { listOf(it) }, order)
    }

    @Test
    fun `a single long line does not fail either`() {
        val one = listOf(TextBox(10f, 20f, 380f, 52f, 0.9f))
        assertEquals(listOf(listOf(one[0])), LineGrouper.groupInColumns(one))
    }

    @Test
    fun `a two-column page still reads its heading, then a whole column, then the other`() {
        val heading = TextBox(40f, 10f, 360f, 40f, 0.9f)
        fun line(x0: Float, x1: Float, y: Float) = TextBox(x0, y, x1, y + 18f, 0.9f)
        val right = (0 until 3).map { line(220f, 360f, 60f + it * 26f) }
        val left = (0 until 3).map { line(40f, 180f, 60f + it * 26f) }

        val order = LineGrouper.groupInColumns(listOf(heading) + right + left, rightToLeft = true)

        assertEquals(listOf(heading), order[0])
        assertEquals(right.map { listOf(it) }, order.subList(1, 4))
        assertEquals(left.map { listOf(it) }, order.subList(4, 7))
    }
}
