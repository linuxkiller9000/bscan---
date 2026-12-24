package com.scanfi.app.ocr.paddle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A page a few degrees off reads as confident nonsense, and a two-column page read in the wrong order reads as
 * nonsense too. Both were measured on his own Arabic pages, and both are decided by arithmetic here rather than
 * by eye.
 */
class DeskewAndColumnsTest {

    private fun found(angle: Float, area: Int = 400, width: Float = 120f) =
        DbPostProcess.Found(TextBox(0f, 0f, width, 20f, 0.9f), angle, area)

    @Test
    fun `the page's tilt is the area-weighted middle of its own text angles`() {
        val tilt = PageDeskew.tilt(listOf(found(3.2f), found(2.8f, area = 600), found(3.0f), found(-40f, area = 40)))
        assertTrue("tilt was $tilt", tilt in 2.7f..3.3f)
    }

    @Test
    fun `too few regions means no tilt is claimed`() {
        assertEquals(0f, PageDeskew.tilt(listOf(found(6f), found(6f))), 0.001f)
    }

    @Test
    fun `an absurd angle is not acted on`() {
        val tilt = PageDeskew.tilt(listOf(found(44f), found(45f), found(46f)))
        assertEquals(PageDeskew.MAX_ANGLE, tilt, 0.001f)
    }

    @Test
    fun `a box found in the straightened canvas is placed back on the photo`() {
        // The canvas was made by turning a 100x100 photo 90 degrees clockwise, so what sits at its top right
        // was the photo's top left.
        val back = PageDeskew.mapBack(TextBox(90f, 0f, 100f, 10f, 0.9f), 90f, 100, 100, 100, 100)
        assertEquals(0f, back.x0, 0.01f)
        assertEquals(0f, back.y0, 0.01f)
        assertEquals(10f, back.x1, 0.01f)
        assertEquals(10f, back.y1, 0.01f)
    }

    @Test
    fun `no tilt leaves the box exactly where it was`() {
        val b = TextBox(12f, 34f, 56f, 78f, 0.5f)
        assertEquals(b, PageDeskew.mapBack(b, 0f, 200, 300, 200, 300))
    }

    /**
     * A heading over two columns. The heading must come first, then each column to its end - and on an Arabic
     * page the right-hand column first. Reading the lines by vertical band instead interleaves the two columns
     * line by line, which is unreadable even when every word is right.
     */
    @Test
    fun `a heading and two columns read as blocks, right column first`() {
        val heading = TextBox(40f, 10f, 360f, 40f, 0.9f)
        fun line(x0: Float, x1: Float, y: Float) = TextBox(x0, y, x1, y + 18f, 0.9f)
        val right = (0 until 3).map { line(220f, 360f, 60f + it * 26f) }
        val left = (0 until 3).map { line(40f, 180f, 60f + it * 26f) }
        val boxes = listOf(heading) + right + left

        val order = LineGrouper.groupInColumns(boxes, rightToLeft = true)

        assertEquals(7, order.size)
        assertEquals(listOf(heading), order[0])
        assertEquals(right.map { listOf(it) }, order.subList(1, 4))
        assertEquals(left.map { listOf(it) }, order.subList(4, 7))
    }

    @Test
    fun `a latin page still reads its left column first`() {
        val heading = TextBox(40f, 10f, 360f, 40f, 0.9f)
        fun line(x0: Float, x1: Float, y: Float) = TextBox(x0, y, x1, y + 18f, 0.9f)
        val right = (0 until 2).map { line(220f, 360f, 60f + it * 26f) }
        val left = (0 until 2).map { line(40f, 180f, 60f + it * 26f) }

        val order = LineGrouper.groupInColumns(listOf(heading) + right + left, rightToLeft = false)

        assertEquals(listOf(heading), order[0])
        assertEquals(left.map { listOf(it) }, order.subList(1, 3))
        assertEquals(right.map { listOf(it) }, order.subList(3, 5))
    }
}
