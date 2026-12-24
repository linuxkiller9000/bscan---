package com.scanfi.app.ocr.paddle

import kotlin.math.max
import kotlin.math.min

/** Axis-aligned text region in pixel coordinates of whatever image it was found in. */
data class TextBox(val x0: Float, val y0: Float, val x1: Float, val y1: Float, val score: Float) {
    val width get() = x1 - x0
    val height get() = y1 - y0
    val centerY get() = (y0 + y1) / 2f

    /**
     * A tall box: text set sideways (a book spine, a cover title running down the page). A recogniser that
     * expects a wide line cannot read these as they are, so they get their own rotated pass.
     */
    fun isVertical(): Boolean = height > 1.35f * width && height > 48f

    /** The box that contains both: used to give a line of several words one box to be placed by. */
    fun union(other: TextBox): TextBox = TextBox(
        minOf(x0, other.x0), minOf(y0, other.y0),
        maxOf(x1, other.x1), maxOf(y1, other.y1),
        minOf(score, other.score),
    )
}

/** Which recognised lines are worth keeping. */
object OcrLineFilter {
    /**
     * A reading that is mostly one letter repeated is the recogniser losing the line, not words. Showing it
     * would put garbage into his document, so such a line is re-read once and then left out entirely.
     */
    fun looksLikeGarbage(text: String): Boolean {
        val letters = text.filter { it.isLetter() }
        if (letters.length < 6) return false
        val counts = HashMap<Char, Int>()
        for (c in letters) counts[c] = (counts[c] ?: 0) + 1
        val top = counts.values.max()
        if (top.toFloat() / letters.length >= 0.5f) return true
        return counts.size <= 2 && letters.length >= 8
    }

    /**
     * A one or two character reading off a graphic (a logo mark, a flask outline) is noise, not text.
     * Real short text - a page number, a chapter digit - is read confidently and stays.
     */
    fun keep(text: String, confidence: Float, keepShortReadings: Boolean = false): Boolean {
        val t = text.trim()
        if (t.isEmpty()) return false
        val alnum = t.count { it.isLetterOrDigit() }
        if (alnum == 0) return false
        if (alnum >= 3 || confidence >= 0.65f) return true
        // The switch, when he turns it on: keep a short reading the recogniser was at least SHORT_CONFIDENCE sure
        // of. Measured, not guessed - see SHORT_CONFIDENCE.
        return keepShortReadings && confidence >= SHORT_CONFIDENCE
    }

    /**
     * Where the switch's threshold comes from. The rule above drops every one or two character reading below 0.65,
     * so the models were run over nine of his own pages outside Android: of 443 recognised lines, 130 short ones were
     * dropped. At 0.60 the switch adds back 8 of them (1.8% of the page), and the first of those are the plausible
     * ones - `ec` 0.645, `00` 0.636, `sm` 0.627, `TP` 0.605, `EL` 0.600, chemistry tokens and numbers. Lower, and it
     * starts adding noise: at 0.55 it adds 17, including `①`, `O` and `o`. At 0.62 only five come back.
     */
    const val SHORT_CONFIDENCE = 0.60f
}

/** Turns the detector's probability map into text boxes (the DB post-process, simplified to upright boxes). */
object DbPostProcess {
    /** One detected region and the angle of the ink inside it, in degrees, positive clockwise. */
    data class Found(val box: TextBox, val angleDegrees: Float, val area: Int)

    fun boxes(
        prob: FloatArray, w: Int, h: Int,
        thresh: Float = 0.3f, boxThresh: Float = 0.6f, unclip: Float = 1.5f,
    ): List<TextBox> = found(prob, w, h, thresh, boxThresh, unclip).map { it.box }

    /**
     * The same regions, each with the angle of its own ink.
     *
     * A page that reaches the detector slightly tilted is the worst case for upright boxes: the box around a
     * slanted line swallows the ends of the line above and the line below, and the recogniser then reads two
     * lines at once and returns confident nonsense. Measured on his own Arabic page: straight it reads
     * "تدريبات الصحة" at 0.90, at 4 degrees the same page gives "تدرييات الخضة" and then single fragments at
     * 0.60. The angle is measured here, while the pixels of each region are already being walked, so it costs
     * nothing extra.
     */
    fun found(
        prob: FloatArray, w: Int, h: Int,
        thresh: Float = 0.3f, boxThresh: Float = 0.6f, unclip: Float = 1.5f,
    ): List<Found> {
        require(prob.size == w * h)
        val label = IntArray(w * h)
        val queue = IntArray(w * h)
        val out = ArrayList<Found>()
        var next = 0
        for (start in 0 until w * h) {
            if (prob[start] <= thresh || label[start] != 0) continue
            next++
            var head = 0; var tail = 0
            queue[tail++] = start; label[start] = next
            var minX = Int.MAX_VALUE; var minY = Int.MAX_VALUE; var maxX = -1; var maxY = -1
            var sum = 0.0; var area = 0
            // Second moments, for the angle of the ink: cheap here, and it is the only place the pixels are walked.
            var mx = 0.0; var my = 0.0; var mxx = 0.0; var myy = 0.0; var mxy = 0.0
            while (head < tail) {
                val p = queue[head++]
                val x = p % w; val y = p / w
                area++; sum += prob[p]
                mx += x; my += y; mxx += x.toDouble() * x; myy += y.toDouble() * y; mxy += x.toDouble() * y
                if (x < minX) minX = x; if (x > maxX) maxX = x
                if (y < minY) minY = y; if (y > maxY) maxY = y
                for (dy in -1..1) for (dx in -1..1) {
                    if (dx == 0 && dy == 0) continue
                    val nx = x + dx; val ny = y + dy
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                    val q = ny * w + nx
                    if (prob[q] > thresh && label[q] == 0) { label[q] = next; queue[tail++] = q }
                }
            }
            val bw = maxX - minX + 1; val bh = maxY - minY + 1
            if (area < 8 || min(bw, bh) < 3) continue
            val score = (sum / area).toFloat()
            if (score < boxThresh) continue
            // DB expands the shrunken kernel back by area * ratio / perimeter.
            val d = bw.toFloat() * bh * unclip / (2f * (bw + bh))
            val n = area.toDouble()
            val cxx = mxx / n - (mx / n) * (mx / n)
            val cyy = myy / n - (my / n) * (my / n)
            val cxy = mxy / n - (mx / n) * (my / n)
            // Half the angle of the principal axis. A component with no length has no angle worth trusting.
            val angle = if (cxx + cyy <= 1e-6) 0f
                else Math.toDegrees(0.5 * kotlin.math.atan2(2.0 * cxy, cxx - cyy)).toFloat()
            out += Found(
                TextBox(
                    max(0f, minX - d), max(0f, minY - d),
                    min(w.toFloat(), maxX + 1 + d), min(h.toFloat(), maxY + 1 + d), score,
                ),
                angle,
                area,
            )
        }
        return out
    }
}

/** Groups boxes into reading lines (top to bottom, boxes inside a line left to right). */
object LineGrouper {
    /**
     * Groups sideways boxes into lines. Turned text runs down the page, so the boxes of one line share a
     * horizontal band and stack vertically: group by x-overlap, order the groups left to right, and inside
     * a group read top to bottom. Without this a line split into several words came back as fragments.
     */
    fun groupVertical(boxes: List<TextBox>): List<List<TextBox>> {
        if (boxes.isEmpty()) return emptyList()
        val groups = ArrayList<MutableList<TextBox>>()
        for (b in boxes.sortedBy { it.y0 }) {
            val g = groups.firstOrNull { l ->
                val x0 = l.minOf { it.x0 }; val x1 = l.maxOf { it.x1 }
                min(b.x1, x1) - max(b.x0, x0) > 0.5f * b.width
            }
            if (g != null) g += b else groups += mutableListOf(b)
        }
        return groups
            .map { g -> g.sortedBy { it.y0 } }
            .sortedBy { g -> g.map { (it.x0 + it.x1) / 2f }.average() }
    }

    fun group(boxes: List<TextBox>): List<List<TextBox>> {
        val lines = ArrayList<MutableList<TextBox>>()
        for (b in boxes.sortedBy { it.centerY }) {
            val line = lines.firstOrNull { l ->
                val y0 = l.minOf { it.y0 }; val y1 = l.maxOf { it.y1 }
                val overlap = min(b.y1, y1) - max(b.y0, y0)
                overlap > 0.5f * min(b.height, y1 - y0)
            }
            if (line != null) line += b else lines += mutableListOf(b)
        }
        return lines.map { l -> l.sortedBy { it.x0 } }.sortedBy { l -> l.map { it.centerY }.average() }
    }

    /**
     * Reading order for pages with more than one column of text (textbooks, exam sheets, answer keys).
     * Boxes are clustered into columns by horizontal extent, columns are ordered left to right, and
     * inside a column lines run top to bottom. A single-column page comes out exactly as [group] would.
     */
    fun groupInColumns(boxes: List<TextBox>, rightToLeft: Boolean = false): List<List<TextBox>> {
        if (boxes.size < 4) return group(boxes)
        val pageLeft = boxes.minOf { it.x0 }; val pageRight = boxes.maxOf { it.x1 }
        val pageWidth = max(1f, pageRight - pageLeft)
        // A box wider than half the page is a heading or a rule, not a member of a column. It used to be seeded
        // into a column of its own and then pull the column next to it in through the merge below, which put a
        // page's heading in the middle of its text: left column, heading, right column.
        val wide = boxes.filter { it.width > 0.55f * pageWidth }
        val columns = ArrayList<MutableList<TextBox>>()
        for (b in boxes.filter { it.width <= 0.55f * pageWidth }.sortedBy { it.x0 }) {
            val col = columns.firstOrNull { c ->
                val x0 = c.minOf { it.x0 }; val x1 = c.maxOf { it.x1 }
                min(b.x1, x1) - max(b.x0, x0) > 0.7f * b.width
            }
            if (col != null) col += b else columns += mutableListOf(b)
        }
        // Merge only when one column sits inside the other's width, never when they merely overlap.
        var merged = true
        while (merged) {
            merged = false
            outer@ for (i in columns.indices) {
                for (j in i + 1 until columns.size) {
                    val a0 = columns[i].minOf { it.x0 }; val a1 = columns[i].maxOf { it.x1 }
                    val b0 = columns[j].minOf { it.x0 }; val b1 = columns[j].maxOf { it.x1 }
                    val inside = (a0 <= b0 && b1 <= a1) || (b0 <= a0 && a1 <= b1)
                    if (inside) {
                        columns[i].addAll(columns[j]); columns.removeAt(j); merged = true
                        break@outer
                    }
                }
            }
        }
        // Every box wider than the page threshold means there are no narrow boxes to cluster, so there are no
        // columns: a whiteboard with four long lines, a poster, a short note. Without this the ordering below
        // throws on an empty list, and a page that read perfectly before would fail with "OCR failed" instead.
        if (columns.isEmpty()) return group(boxes)

        // Blocks, not lines: a heading above the columns is its own block, and each column is read to its end
        // before the next one starts. Ordering the lines by vertical band instead would interleave the two
        // columns line by line, which reads as nonsense even when every word is right.
        //
        // Within a column, the lines are split into vertically contiguous runs first. On a right-aligned Arabic
        // page the short last line of every paragraph is narrow and shares its right edge with the title, so it
        // clusters with the title rather than with its own paragraph; without the split, every paragraph's ending
        // is read straight after the title. The harness measured that as an order score of 0.89-0.93 and, once
        // fixed, 1.00 with character error falling from 11.0% to 2.0%.
        if (columns.size == 1) {
            val blocks = ArrayList<List<List<TextBox>>>()
            for (w in wide) blocks += listOf(listOf(w))
            for (run in runs(columns[0])) blocks += run
            return blocks.sortedBy { block -> block.minOf { it.minOf { b -> b.y0 } } }.flatten()
        }
        val blocks = ArrayList<List<List<TextBox>>>()
        val columnTop = columns.minOf { c -> c.minOf { it.y0 } }
        // A heading that sits above the columns stays above them.
        for (w in wide.sortedBy { it.y0 }) if (w.y0 < columnTop) blocks += listOf(listOf(w))
        val ordered = columns.sortedBy { c ->
            val cx = c.map { (it.x0 + it.x1) / 2f }.average()
            if (rightToLeft) -cx else cx
        }
        for (c in ordered) for (run in runs(c)) blocks += run
        for (w in wide.sortedBy { it.y0 }) if (w.y0 >= columnTop) blocks += listOf(listOf(w))
        return blocks.flatten()
    }

    /**
     * Splits one column into vertically contiguous runs: a gap larger than 1.5x the column's median box height
     * starts a new block. Each run is then grouped into lines as usual.
     */
    private fun runs(column: List<TextBox>): List<List<List<TextBox>>> {
        if (column.isEmpty()) return emptyList()
        val heights = column.map { it.height }.sorted()
        val medianH = heights[heights.size / 2]
        val runs = ArrayList<MutableList<TextBox>>()
        for (b in column.sortedBy { it.centerY }) {
            val last = runs.lastOrNull()
            if (last == null) {
                runs += mutableListOf(b)
            } else {
                val bottom = last.maxOf { it.y1 }
                if (b.y0 - bottom > 1.5f * medianH) runs += mutableListOf(b) else last += b
            }
        }
        return runs.map { group(it) }
    }

    /** True when the gap above this line is large compared with normal line spacing (a new paragraph). */
    fun paragraphBreaks(lines: List<List<TextBox>>): BooleanArray {
        val out = BooleanArray(lines.size)
        if (lines.size < 3) return out
        val tops = lines.map { l -> l.minOf { it.y0 } }
        val bottoms = lines.map { l -> l.maxOf { it.y1 } }
        val gaps = (1 until lines.size).map { tops[it] - bottoms[it - 1] }
        val heights = lines.map { l -> l.maxOf { it.y1 } - l.minOf { it.y0 } }.sorted()
        val medianH = heights[heights.size / 2]
        for (i in 1 until lines.size) out[i] = gaps[i - 1] > 0.9f * medianH
        return out
    }
}

/**
 * Puts a page upright before it is read.
 *
 * The detector draws upright boxes. On a page that is a few degrees off, the box around a slanted line takes in
 * the ends of the line above and the line below, the recogniser is handed two lines at once, and it answers with
 * confident nonsense - Arabic letters in strings that are not words. Measured on his own Arabic worksheet:
 * straight, the heading reads "تدريبات الصحة" at 0.90 and the sentences are readable; at 4 degrees the same page
 * gives "تدرييات الخضة" and then single fragments at 0.60; at 6 to 8 degrees almost nothing survives.
 */
object PageDeskew {
    /** Below this the straightening is not worth the extra pass; above it the page is visibly tilted. */
    const val MIN_ANGLE = 1.5f

    /** Past this the "tilt" is more likely a stray mark than a page, and the page is left alone. */
    const val MAX_ANGLE = 10f

    /**
     * The page's tilt in degrees, positive clockwise, from the angles of the text regions themselves: the median,
     * weighted by area, of regions wide enough for their angle to mean something.
     */
    fun tilt(found: List<DbPostProcess.Found>): Float {
        val usable = found.filter { it.box.width >= 20f && it.area >= 40 }
        if (usable.size < 3) return 0f
        val sorted = usable.sortedBy { it.angleDegrees }
        val total = sorted.sumOf { it.area.toDouble() }
        var acc = 0.0
        for (f in sorted) {
            acc += f.area
            if (acc >= total / 2) return f.angleDegrees.coerceIn(-MAX_ANGLE, MAX_ANGLE)
        }
        return 0f
    }

    /**
     * Where a box found in a canvas rotated by [angleDegrees] sits in the original image. The canvas is the source
     * rotated about its centre, so the inverse is the same rotation backwards about the centre, with the two
     * centres lined up.
     */
    fun mapBack(box: TextBox, angleDegrees: Float, srcW: Int, srcH: Int, dstW: Int, dstH: Int): TextBox {
        if (angleDegrees == 0f) return box
        val rad = Math.toRadians(-angleDegrees.toDouble())
        val cos = kotlin.math.cos(rad); val sin = kotlin.math.sin(rad)
        val scx = srcW / 2.0; val scy = srcH / 2.0
        val dcx = dstW / 2.0; val dcy = dstH / 2.0
        fun mapX(x: Float, y: Float) = (cos * (x - dcx) - sin * (y - dcy) + scx).toFloat()
        fun mapY(x: Float, y: Float) = (sin * (x - dcx) + cos * (y - dcy) + scy).toFloat()
        val xs = floatArrayOf(mapX(box.x0, box.y0), mapX(box.x1, box.y0), mapX(box.x1, box.y1), mapX(box.x0, box.y1))
        val ys = floatArrayOf(mapY(box.x0, box.y0), mapY(box.x1, box.y0), mapY(box.x1, box.y1), mapY(box.x0, box.y1))
        return TextBox(
            xs.min().coerceIn(0f, srcW.toFloat()), ys.min().coerceIn(0f, srcH.toFloat()),
            xs.max().coerceIn(0f, srcW.toFloat()), ys.max().coerceIn(0f, srcH.toFloat()),
            box.score,
        )
    }
}

/**
 * Finds the line inside a recognition box.
 *
 * The detector's unclip grows a thin region by area over perimeter, which for a full-width line adds about three
 * quarters of the line's own height on each side. On a normally set page that band reaches into the line above and
 * the line below, so after the height-48 resize the recogniser is handed two half-lines and answers with a letter
 * or two at low confidence. Measured by the readability harness against ground truth: a box 80 px tall over a
 * 46 px line reads a single letter at 0.55 confidence, while the middle of the same box reads the whole line at
 * 3% character error and 0.94. Trimming every box to its own ink before the resize took a page from 37.1%
 * character error to 11.0%, and with the reading order fixed as well, to 2.0%.
 *
 * The rule is the harness's, kept identical: Otsu over the crop, a row counts as ink when it carries at least
 * 12% of the peak row's ink, keep the outermost such rows, and leave 12% of the line's height as air above and
 * below so ascenders and vowel marks are not clipped.
 */
object InkTrim {

    /** Fraction of the peak row ink a row must carry to count. */
    const val ROW_SHARE = 0.12f

    /** Air kept above and below the ink, as a fraction of the line's height. */
    const val AIR = 0.12f

    /**
     * The rows of [argb] that hold the line, as an inclusive range, or null when the crop holds nothing worth
     * reading. [w] x [h] is the crop.
     */
    fun rows(argb: IntArray, w: Int, h: Int): IntRange? {
        if (w <= 0 || h <= 0 || argb.size < w * h) return null
        val lum = IntArray(w * h)
        var min = 255; var max = 0
        for (i in 0 until w * h) {
            val p = argb[i]
            val l = (((p shr 16) and 0xFF) * 77 + ((p shr 8) and 0xFF) * 150 + (p and 0xFF) * 29) shr 8
            lum[i] = l
            if (l < min) min = l
            if (l > max) max = l
        }
        // A crop with no contrast at all holds no line: leave it as it is rather than cropping to noise.
        if (max - min < 12) return null
        val threshold = otsu(lum, min, max)
        val ink = IntArray(h)
        var peak = 0
        for (y in 0 until h) {
            var n = 0
            val base = y * w
            for (x in 0 until w) if (lum[base + x] <= threshold) n++
            ink[y] = n
            if (n > peak) peak = n
        }
        if (peak <= 0) return null
        val need = maxOf(1, (peak * ROW_SHARE).toInt())
        var top = -1; var bottom = -1
        for (y in 0 until h) if (ink[y] >= need) { if (top < 0) top = y; bottom = y }
        if (top < 0 || bottom < top) return null
        val lineH = bottom - top + 1
        val air = (lineH * AIR).toInt()
        return maxOf(0, top - air)..minOf(h - 1, bottom + air)
    }

    /** Otsu's threshold between [min] and [max]. */
    internal fun otsu(lum: IntArray, min: Int, max: Int): Int {
        val hist = IntArray(256)
        for (v in lum) hist[v]++
        val total = lum.size
        var sum = 0.0
        for (v in 0..255) sum += v.toDouble() * hist[v]
        var sumB = 0.0; var wB = 0; var best = 0.0; var threshold = (min + max) / 2
        for (v in 0..255) {
            wB += hist[v]
            if (wB == 0) continue
            val wF = total - wB
            if (wF == 0) break
            sumB += v.toDouble() * hist[v]
            val mB = sumB / wB
            val mF = (sum - sumB) / wF
            val between = wB.toDouble() * wF * (mB - mF) * (mB - mF)
            if (between > best) { best = between; threshold = v }
        }
        return threshold
    }
}

/** CTC greedy decoding for the recognition model. Index 0 is blank; the last index is the space. */
object CtcDecoder {
    fun decode(logits: FloatArray, steps: Int, classes: Int, dict: List<String>): Pair<String, Float> {
        val sb = StringBuilder()
        var confSum = 0f; var n = 0
        var last = 0
        for (t in 0 until steps) {
            var best = 0; var bestV = Float.NEGATIVE_INFINITY
            val base = t * classes
            for (c in 0 until classes) { val v = logits[base + c]; if (v > bestV) { bestV = v; best = c } }
            if (best != 0 && best != last) {
                sb.append(if (best <= dict.size) dict[best - 1] else " ")
                confSum += bestV; n++
            }
            last = best
        }
        return sb.toString() to (if (n == 0) 0f else confSum / n)
    }
}

/**
 * The Arabic recognition model writes each line in visual (left to right on screen) order, so Arabic
 * words come out letter-reversed and in reversed word order. This returns logical (reading) order, which
 * is what Compose, clipboard and PDF expect. Runs of Latin text and digits keep their own order.
 */
object BidiOrder {
    fun isArabicChar(c: Char): Boolean =
        c in '\u0600'..'\u06FF' || c in '\u0750'..'\u077F' || c in '\uFB50'..'\uFDFF' || c in '\uFE70'..'\uFEFF'

    fun visualToLogical(visual: String): String {
        val words = visual.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return ""
        val arabicWords = words.count { w -> w.any(::isArabicChar) }
        val rtl = arabicWords > 0 && arabicWords * 2 >= words.size
        val units = ArrayList<Pair<Boolean, String>>()
        for (w in words) {
            if (w.any(::isArabicChar)) {
                units += true to w.reversed()
            } else if (units.isNotEmpty() && !units.last().first) {
                units[units.lastIndex] = false to (units.last().second + " " + w)
            } else {
                units += false to w
            }
        }
        if (rtl) units.reverse()
        return units.joinToString(" ") { it.second }
    }

    /**
     * The inverse of [visualToLogical], for the searchable PDF: a PDF stores text in visual order and a
     * reader reorders RTL runs itself, so writing logical order makes the copy come back reversed.
     */
    fun logicalToVisual(logical: String): String {
        val words = logical.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return ""
        val arabicWords = words.count { w -> w.any(::isArabicChar) }
        val rtl = arabicWords > 0 && arabicWords * 2 >= words.size
        val units = ArrayList<Pair<Boolean, String>>()
        for (w in words) {
            if (w.any(::isArabicChar)) {
                units += true to w.reversed()
            } else if (units.isNotEmpty() && !units.last().first) {
                units[units.lastIndex] = false to (units.last().second + " " + w)
            } else {
                units += false to w
            }
        }
        if (rtl) units.reverse()
        return units.joinToString(" ") { it.second }
    }
}
