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
    fun boxes(
        prob: FloatArray, w: Int, h: Int,
        thresh: Float = 0.3f, boxThresh: Float = 0.6f, unclip: Float = 1.5f,
    ): List<TextBox> {
        require(prob.size == w * h)
        val label = IntArray(w * h)
        val queue = IntArray(w * h)
        val out = ArrayList<TextBox>()
        var next = 0
        for (start in 0 until w * h) {
            if (prob[start] <= thresh || label[start] != 0) continue
            next++
            var head = 0; var tail = 0
            queue[tail++] = start; label[start] = next
            var minX = Int.MAX_VALUE; var minY = Int.MAX_VALUE; var maxX = -1; var maxY = -1
            var sum = 0.0; var area = 0
            while (head < tail) {
                val p = queue[head++]
                val x = p % w; val y = p / w
                area++; sum += prob[p]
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
            out += TextBox(
                max(0f, minX - d), max(0f, minY - d),
                min(w.toFloat(), maxX + 1 + d), min(h.toFloat(), maxY + 1 + d), score,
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
    fun groupInColumns(boxes: List<TextBox>): List<List<TextBox>> {
        if (boxes.size < 4) return group(boxes)
        val columns = ArrayList<MutableList<TextBox>>()
        for (b in boxes.sortedBy { it.x0 }) {
            val col = columns.firstOrNull { c ->
                val x0 = c.minOf { it.x0 }; val x1 = c.maxOf { it.x1 }
                min(b.x1, x1) - max(b.x0, x0) > 0.5f * b.width
            }
            if (col != null) col += b else columns += mutableListOf(b)
        }
        // A heading spanning the page can seed its own column; merge columns that sit on top of each other.
        var merged = true
        while (merged) {
            merged = false
            outer@ for (i in columns.indices) {
                for (j in i + 1 until columns.size) {
                    val a0 = columns[i].minOf { it.x0 }; val a1 = columns[i].maxOf { it.x1 }
                    val b0 = columns[j].minOf { it.x0 }; val b1 = columns[j].maxOf { it.x1 }
                    val overlap = min(a1, b1) - max(a0, b0)
                    if (overlap > 0.6f * min(a1 - a0, b1 - b0)) {
                        columns[i].addAll(columns[j]); columns.removeAt(j); merged = true
                        break@outer
                    }
                }
            }
        }
        columns.sortBy { c -> c.minOf { it.x0 } }
        return columns.flatMap { group(it) }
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
