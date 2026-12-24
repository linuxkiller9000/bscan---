package com.scanfi.app.processing

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Clean paper, measured on synthetic pages rather than eyeballed: what has to happen is that paper goes white, and
 * that every kind of mark stays a mark - including the ones a threshold would eat (faint pencil) and the ones a
 * greyscale filter would flatten (red pen, yellow highlighter).
 */
class CleanPaperTest {

    private fun page(w: Int, h: Int, paper: Int, draw: (x: Int, y: Int, argb: IntArray, w: Int) -> Unit): IntArray {
        val px = IntArray(w * h) { paper }
        draw(w, h, px, w)
        return px
    }

    private fun Int.r() = (this ushr 16) and 0xFF
    private fun Int.g() = (this ushr 8) and 0xFF
    private fun Int.b() = this and 0xFF
    private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    private fun band(px: IntArray, w: Int, y: Int, x0: Int, x1: Int) = (x0 until x1).map { px[y * w + it] }

    @Test
    fun `cream paper becomes white and the print stays dark`() {
        val cream = rgb(246, 240, 205)
        val px = page(120, 160, cream) { _, _, arr, w ->
            for (y in 60 until 66) for (x in 20 until 100) arr[y * w + x] = rgb(28, 26, 24)
        }
        CleanPaper.apply(px, 120, 160)

        val paperRow = band(px, 120, 20, 10, 110)
        assertTrue("paper is still tinted: ${paperRow[0].r()},${paperRow[0].g()},${paperRow[0].b()}",
            paperRow.all { it.r() >= 250 && it.g() >= 250 && it.b() >= 250 })
        val inkRow = band(px, 120, 62, 30, 90)
        assertTrue("the print washed out: ${inkRow[0].r()}", inkRow.all { it.r() < 70 && it.g() < 70 && it.b() < 70 })
    }

    @Test
    fun `a red pen stays red on yellowed paper`() {
        val px = page(120, 160, rgb(243, 238, 200)) { _, _, arr, w ->
            for (y in 70 until 76) for (x in 20 until 100) arr[y * w + x] = rgb(198, 58, 56)
        }
        CleanPaper.apply(px, 120, 160)

        val mark = band(px, 120, 72, 30, 90).first()
        assertTrue("the red turned grey: ${mark.r()},${mark.g()},${mark.b()}", mark.r() - mark.g() > 60)
        assertTrue("the red is no longer red against its own paper", mark.r() > mark.b())
    }

    @Test
    fun `a yellow highlighter stays yellow`() {
        val px = page(120, 160, rgb(250, 250, 248)) { _, _, arr, w ->
            for (y in 70 until 76) for (x in 20 until 100) arr[y * w + x] = rgb(252, 240, 140)
        }
        CleanPaper.apply(px, 120, 160)

        val mark = band(px, 120, 72, 30, 90).first()
        assertTrue("the highlighter went white: ${mark.r()},${mark.g()},${mark.b()}",
            mark.b() < mark.r() - 30 && mark.b() < mark.g() - 20)
    }

    @Test
    fun `faint pencil survives, which is what a threshold would lose`() {
        val paper = rgb(248, 246, 240)
        val px = page(120, 160, paper) { _, _, arr, w ->
            for (y in 70 until 74) for (x in 20 until 100) arr[y * w + x] = rgb(206, 204, 198)
        }
        CleanPaper.apply(px, 120, 160)

        val mark = band(px, 120, 72, 30, 90).first()
        val paperPixel = band(px, 120, 20, 30, 90).first()
        assertTrue("faint pencil disappeared", paperPixel.r() - mark.r() > 20)
    }

    @Test
    fun `uneven light becomes one even sheet`() {
        val px = IntArray(160 * 160)
        for (y in 0 until 160) for (x in 0 until 160) {
            // Left side in shadow, right side lit: the same paper under different light.
            px[y * 160 + x] = if (x < 80) rgb(196, 190, 160) else rgb(248, 243, 208)
        }
        CleanPaper.apply(px, 160, 160)

        val left = px[80 * 160 + 20]
        val right = px[80 * 160 + 140]
        assertTrue("the shadow side is still dark: ${left.r()}", left.r() >= 250 && left.g() >= 250)
        assertTrue("the lit side is not white: ${right.r()}", right.r() >= 250 && right.g() >= 250)
    }

    @Test
    fun `a dark background is left alone instead of being blown into colour noise`() {
        // His photo has the desk and a shadowed gap around the book. Dividing those by their own dark "paper"
        // turned them into coloured speckle; they must stay as they are.
        val px = page(120, 160, rgb(246, 240, 205)) { _, _, arr, w ->
            for (y in 0 until 40) for (x in 0 until 120) arr[y * w + x] = rgb(42, 44, 48)
        }
        CleanPaper.apply(px, 120, 160)

        val dark = band(px, 120, 10, 10, 110)
        assertTrue("the background was altered: ${dark[0].r()},${dark[0].g()},${dark[0].b()}",
            dark.all { it.r() in 40..44 && it.g() in 42..46 && it.b() in 46..50 })
    }

    @Test
    fun `the change from cleaned to untouched is gradual, not a jagged edge`() {
        // His page had a shadow crossing it, and a hard cutoff on how dark paper may be left a jagged white-to-grey
        // boundary across a question, with the dimmest part of the page not cleaned at all. A gradient page must
        // come out with no step between neighbouring columns.
        val w = 200
        val h = 120
        val px = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            // Paper brightness ramps from 100 (deep shadow) to 235 (lit) across the page, with a print line in it.
            val paper = 100 + (135 * x) / (w - 1)
            px[y * w + x] = rgb(paper, paper - 3, (paper - 12).coerceAtLeast(0))
            if (y in 60..62) px[y * w + x] = rgb(60, 58, 56)
        }
        CleanPaper.apply(px, w, h)

        fun lum(c: Int) = (c.r() * 77 + c.g() * 150 + c.b() * 29) shr 8
        val row = 20
        var worstStep = 0
        for (x in 1 until w) {
            val step = kotlin.math.abs(lum(px[row * w + x]) - lum(px[row * w + x - 1]))
            if (step > worstStep) worstStep = step
        }
        assertTrue("a hard edge of $worstStep levels between neighbouring columns", worstStep <= 12)

        val lit = px[row * w + (w - 5)]
        assertTrue("the lit side was not cleaned: ${lit.r()}", lit.r() >= 250)
        val shadowPaper = px[row * w + 60]
        assertTrue("the shadowed paper is still as dark as before", lum(shadowPaper) > 140)
    }
}
