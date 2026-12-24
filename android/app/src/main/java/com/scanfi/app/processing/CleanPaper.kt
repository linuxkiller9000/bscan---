package com.scanfi.app.processing

import kotlin.math.max
import kotlin.math.min

/**
 * Turns photographed paper into clean paper while keeping the marks on it, in their own colours.
 *
 * The idea is the one he described: find out what the paper is, then divide it out. Each small tile of the page
 * estimates its own paper colour from its brightest pixels, and every pixel is scaled so that its tile's paper
 * becomes white. Paper that is cream, yellowed, or unevenly lit becomes white; ink stays ink, and a red pen or a
 * yellow highlighter keeps its colour instead of turning grey the way a binarising filter would.
 *
 * Deliberately not a threshold: a threshold throws away faint pencil along with the paper tint. This keeps anything
 * darker than its own paper, however faint, and only lifts the paper itself.
 */
object CleanPaper {

    /** Ratio window: at or below LO a pixel is ink, at or above HI it is paper. */
    private const val LO = 0.55f
    private const val HI = 0.95f

    /** How much colour a pixel must have that its paper does not, before the colour is kept. */
    private const val COLOUR_EXCESS = 12

    /** Paper this dark or darker is not paper (desk, frame edge): untouched. */
    private const val PAPER_LUM_FLOOR = 110

    /** Paper this bright or brighter is cleaned fully; between the two the effect fades in. */
    private const val PAPER_LUM_FULL = 170

    /**
     * How close to the paper a pixel must be before it is called paper grain and set pure white. Deliberately
     * tight: at 0.985 the faint print inside a shadowed patch of a real page was read as grain and wiped to white.
     * Division already takes true paper to 255 on its own, so this only catches dither noise.
     */
    private const val PAPER_FLOOR = 0.995f

    /**
     * @param strength 0 leaves the page alone, 1 divides the paper out fully. Below 1 the tint is only reduced.
     */
    fun apply(argb: IntArray, w: Int, h: Int, strength: Float = 1f) {
        if (w <= 0 || h <= 0 || argb.size != w * h) return
        val s = strength.coerceIn(0f, 1f)
        if (s == 0f) return
        val tiles = paperTiles(argb, w, h)
        for (y in 0 until h) {
            val fy = ((y + 0.5f) / h) * tiles.rows - 0.5f
            for (x in 0 until w) {
                val fx = ((x + 0.5f) / w) * tiles.cols - 0.5f
                // Interpolated, not per tile: a tile-sized constant left visible rectangles of white where the
                // paper estimate jumped from one tile to the next, and it wiped faint text inside shadowed tiles.
                val paper = tiles.sample(fx, fy)
                val pr = paper[0]
                val pg = paper[1]
                val pb = paper[2]
                val i = y * w + x
                val c = argb[i]
                // A tile whose "paper" is dark is not paper at all - it is the desk, a shadow under the book, or
                // the edge of the frame. Dividing those pixels by a dark value blew them up into coloured speckle
                // on a real photo, so they are left exactly as they are.
                val paperLum = (pr * 77 + pg * 150 + pb * 29) shr 8
                // A ramp, not a cutoff. A hard "below 150 leave it alone" left a jagged white-to-grey edge across a
                // real page where the shadow crossed the tile grid, and the dimmest quarter of that page was not
                // cleaned at all. Now the effect fades out over 110..170 so shadowed paper is still paper.
                val ramp = ((paperLum - PAPER_LUM_FLOOR).toFloat() / (PAPER_LUM_FULL - PAPER_LUM_FLOOR))
                    .coerceIn(0f, 1f)
                if (ramp <= 0f) continue
                val local = s * ramp
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF
                // Brightness is lifted through the paper's own level; colour is what is left after the paper's
                // own tint is subtracted. Paper then has no colour left and goes white, while a yellow highlighter
                // or a red pen keeps the colour it has that the paper does not - however faint it is.
                val lum = (r * 77 + g * 150 + b * 29) shr 8
                val lifted = lift(lum, paperLum, local)
                val pLum = (pr * 77 + pg * 150 + pb * 29) shr 8
                val dr = r - lum
                val dg = g - lum
                val db = b - lum
                val pr2 = pr - pLum
                val pg2 = pg - pLum
                val pb2 = pb - pLum
                val excess = kotlin.math.abs(dr - pr2) + kotlin.math.abs(dg - pg2) + kotlin.math.abs(db - pb2)
                // Below this the pixel is the paper's own tint; above it, it is a mark with its own colour.
                val keep = if (excess > COLOUR_EXCESS) 1f else 0f
                val nr = (lifted + ((dr - pr2) * keep).toInt()).coerceIn(0, 255)
                val ng = (lifted + ((dg - pg2) * keep).toInt()).coerceIn(0, 255)
                val nb = (lifted + ((db - pb2) * keep).toInt()).coerceIn(0, 255)
                argb[i] = (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
            }
        }
    }

    /**
     * One pixel: divide out the paper colour, then stretch what is left.
     *
     * The stretch is the part that matters on a real page. Dividing alone takes paper to white, but it also
     * squeezes faint print in a bright area towards white until it disappears - which is exactly what happened on
     * his photo, where the inside curve of the facing page caught the light. Mapping the ratio through a window
     * (below [LO] is ink, above [HI] is paper) restores the contrast that the division flattened.
     */
    private fun lift(value: Int, paper: Int, strength: Float): Int {
        if (paper <= 0) return value
        val ratio = value.toFloat() / paper
        if (ratio >= PAPER_FLOOR) return 255
        val t = ((ratio - LO) / (HI - LO)).coerceIn(0f, 1f)
        val stretched = t * 255f
        val mixed = value + (stretched - value) * strength
        return mixed.toInt().coerceIn(0, 255)
    }

    private class Tiles(val cols: Int, val rows: Int, private val r: FloatArray, private val g: FloatArray, private val b: FloatArray) {

        /** Bilinear sample of the paper colour at a fractional tile position, clamped at the edges. */
        fun sample(fx: Float, fy: Float): IntArray {
            val x0 = kotlin.math.floor(fx).toInt()
            val y0 = kotlin.math.floor(fy).toInt()
            val tx = (fx - x0).coerceIn(0f, 1f)
            val ty = (fy - y0).coerceIn(0f, 1f)
            fun at(x: Int, y: Int, arr: FloatArray): Float {
                val cx = x.coerceIn(0, cols - 1)
                val cy = y.coerceIn(0, rows - 1)
                return arr[cy * cols + cx]
            }
            fun blend(arr: FloatArray): Int {
                val top = at(x0, y0, arr) * (1 - tx) + at(x0 + 1, y0, arr) * tx
                val bottom = at(x0, y0 + 1, arr) * (1 - tx) + at(x0 + 1, y0 + 1, arr) * tx
                return (top * (1 - ty) + bottom * ty).toInt().coerceIn(1, 255)
            }
            return intArrayOf(blend(r), blend(g), blend(b))
        }
    }

    /**
     * The paper colour of each tile: the brightness most of the paper sits at, taken as a high percentile so a tile
     * that is mostly ink still estimates the paper behind it rather than the ink.
     */
    private fun paperTiles(argb: IntArray, w: Int, h: Int): Tiles {
        // 32 tiles across a page: fine enough that a shadow changes gradually within a tile, coarse enough that a
        // tile still contains paper even when it is mostly covered by print.
        val cols = max(1, min(32, w / 16).coerceAtLeast(1))
        val rows = max(1, min(32, h / 16).coerceAtLeast(1))
        val r = FloatArray(cols * rows)
        val g = FloatArray(cols * rows)
        val b = FloatArray(cols * rows)
        val hist = IntArray(256)
        val tileW = w.toFloat() / cols
        val tileH = h.toFloat() / rows
        for (ty in 0 until rows) {
            for (tx in 0 until cols) {
                val x0 = (tx * tileW).toInt()
                val x1 = min(w, ((tx + 1) * tileW).toInt())
                val y0 = (ty * tileH).toInt()
                val y1 = min(h, ((ty + 1) * tileH).toInt())
                hist.fill(0)
                for (y in y0 until y1) {
                    for (x in x0 until x1) {
                        val c = argb[y * w + x]
                        val lum = (((c ushr 16) and 0xFF) * 77 + ((c ushr 8) and 0xFF) * 150 + (c and 0xFF) * 29) shr 8
                        hist[lum]++
                    }
                }
                // The 90th percentile of brightness: on a page of text this lands on the paper, not on the ink.
                var seen = 0
                var target = 0
                val total = ((x1 - x0) * (y1 - y0)).coerceAtLeast(1)
                val wanted = (total * 90) / 100
                for (v in 255 downTo 0) {
                    seen += hist[v]
                    if (seen >= total - wanted) { target = v; break }
                }
                var sr = 0L; var sg = 0L; var sb = 0L; var n = 0
                for (y in y0 until y1) {
                    for (x in x0 until x1) {
                        val c = argb[y * w + x]
                        val pr = (c ushr 16) and 0xFF
                        val pg = (c ushr 8) and 0xFF
                        val pb = c and 0xFF
                        val lum = (pr * 77 + pg * 150 + pb * 29) shr 8
                        if (lum >= target - 6) { sr += pr; sg += pg; sb += pb; n++ }
                    }
                }
                val i = ty * cols + tx
                if (n > 0) {
                    r[i] = (sr.toFloat() / n).coerceIn(1f, 255f)
                    g[i] = (sg.toFloat() / n).coerceIn(1f, 255f)
                    b[i] = (sb.toFloat() / n).coerceIn(1f, 255f)
                } else {
                    r[i] = 255f; g[i] = 255f; b[i] = 255f
                }
            }
        }
        return Tiles(cols, rows, r, g, b)
    }
}
