package com.scanfi.app.processing

/**
 * Classic edge/region based document finder (no ML): Otsu split into paper and background, connected
 * regions, then each region's four extreme corners as a page candidate.
 *
 * Every candidate is checked for plausible page geometry before it is accepted. A region that is too
 * large, too long and thin, or that runs off one edge of the frame is rejected: that is the shape a
 * page takes when the mask has bridged it with a neighbouring notebook or the desk. Returning null is
 * deliberate, because a wrong quad crops the page wrong and every later step (OCR included) is built on
 * a warped image of the desk.
 */
object QuadDetector {

    /**
     * What the detector found in one frame.
     * - one page: [pages] has one entry
     * - an open book: [pages] has the left and right page, split at the spine
     * - nothing scored: [pages] holds the best guess (or is empty) and [isProposal] is true, meaning the
     *   corners are a starting point for the user to adjust, not a result to trust.
     */
    data class Detection(val pages: List<Quad>, val isProposal: Boolean = false) {
        val isSpread: Boolean get() = pages.size == 2
    }

    /** Strict single-page answer: a best guess is never returned here, only a page that passed every test. */
    fun detect(gray: ByteArray, w: Int, h: Int): Quad? {
        val d = detectAll(gray, w, h)
        return if (d.isProposal) null else d.pages.firstOrNull()
    }

    /**
     * The two splits, computed on exactly the image the detector sees: Otsu as it runs today, and Otsu with bin 0
     * left out of the histogram. A measurement seam - production never calls this.
     */
    internal fun thresholds(gray: ByteArray, w: Int, h: Int): Pair<Int, Int> {
        val blurred = boxBlur(gray, w, h)
        return PixelOps.otsuThreshold(blurred) to PixelOps.otsuThreshold(blurred, excludeZero = true)
    }

    /**
     * [thresholdOverride] exists so a measurement can pin the split and compare detections; production passes nothing
     * and gets Otsu on the blurred page, as before.
     */
    fun detectAll(gray: ByteArray, w: Int, h: Int, thresholdOverride: Int? = null): Detection {
        if (w < 16 || h < 16 || gray.size != w * h) return Detection(emptyList(), isProposal = true)
        val blurred = boxBlur(gray, w, h)
        val thr = thresholdOverride ?: PixelOps.otsuThreshold(blurred)
        // Small windows: closing must not bridge a page to the object next to it.
        val rc = maxOf(1, Math.round(0.008f * maxOf(w, h)))
        val ro = maxOf(1, Math.round(0.006f * maxOf(w, h)))
        var best: Pair<Quad, Float>? = null
        var bestWide: Quad? = null
        val scored = ArrayList<Pair<Quad, Float>>()
        var proposal: Pair<Quad, Float>? = null
        var brightMask: BooleanArray? = null
        for (bright in booleanArrayOf(true, false)) {
            val raw = BooleanArray(w * h) { ((blurred[it].toInt() and 0xFF) > thr) == bright }
            val mask = cleanMask(raw, w, h, rc, ro)
            if (bright) brightMask = mask
            for (candidate in regionQuads(mask, w, h)) {
                val score = score(candidate, w, h)
                if (score != null) {
                    scored += candidate.quad to score
                    if (best == null || score > best.second) best = candidate.quad to score
                    // A wide region that still scored may be an open book seen as one page.
                    if (aspectOf(candidate.quad, w, h) > 1.15f) bestWide = candidate.quad
                } else if (isPlausibleProposal(candidate)) {
                    if (proposal == null || candidate.areaFrac > proposal.second) proposal = candidate.quad to candidate.areaFrac
                }
            }
        }

        // An open book: one wide bright body with a dark gutter down the middle. Split it, because a crop
        // of the whole spread cuts every line in half.
        val spreadCandidate = bestWide ?: (best?.first?.takeIf { aspectOf(it, w, h) > 1.15f })
        if (spreadCandidate != null) {
            val mask = brightMask
            val split = mask?.let { splitSpread(it, w, h) }
            if (split != null && split.size == 2) return Detection(split)
        }
        // The gutter is often dark enough that the mask splits the spread into two pages by itself.
        // Two pages of similar size sitting side by side are one open book, not two separate finds.
        sideBySidePair(scored, w, h)?.let { return Detection(it) }
        best?.let { return Detection(listOf(it.first)) }
        proposal?.let { return Detection(listOf(it.first), isProposal = true) }
        // A page that runs past every edge of the photo has no boundary to find: the frame is the page. Three of his
        // ten photos were exactly this - the bright body covered 91-95% of the frame, every candidate failed "fills
        // the frame", and he got no corners at all. Offering the frame gives him a crop and something to adjust,
        // which is honest about what the photo contains; it cannot fire on a photo with no page in it, because a
        // dark or busy scene never fills the frame with one bright body.
        if (brightMask != null && fillsFrame(brightMask, w, h)) {
            return Detection(listOf(Quad.FULL), isProposal = true)
        }
        return Detection(emptyList(), isProposal = true)
    }

    /**
     * Does one bright body cover the whole frame? A page photographed with its edges outside the picture looks like
     * this, and so does a blank sheet: both are pages, and the frame is the only crop that does not invent a corner.
     */
    private fun fillsFrame(mask: BooleanArray, w: Int, h: Int): Boolean {
        var count = 0
        for (v in mask) if (v) count++
        val frac = count.toFloat() / (w * h)
        if (frac < 0.80f) return false
        // The body has to be one connected piece that fills its own outline, not a bright scene with holes in it.
        val region = largestRegion(mask, w, h) ?: return false
        val area = region.pixels.size.toFloat() / (w * h)
        return area >= 0.80f && count.toFloat() / region.pixels.size >= 0.90f
    }

    private fun aspectOf(quad: Quad, w: Int, h: Int): Float {
        fun d(a: Int, b: Int) = kotlin.math.hypot((quad.x(a) - quad.x(b)) * w, (quad.y(a) - quad.y(b)) * h)
        val longSide = maxOf(d(0, 1), d(3, 2))
        val shortSide = maxOf(1e-3f, maxOf(d(0, 3), d(1, 2)))
        return longSide / shortSide
    }

    /**
     * A region that failed every page test can still be the page: a hand over one corner, a shadow, a
     * page that runs off the frame. Keep it as a proposal when it is big and roughly filled, so the user
     * gets corners to adjust instead of a dead end.
     */
    private fun isPlausibleProposal(c: Candidate): Boolean {
        if (c.areaFrac < 0.12f || c.areaFrac > 0.93f) return false
        val quad = c.quad
        if (!quad.isValid()) return false
        val area = quad.area()
        if (area < 0.09f) return false
        return c.areaFrac / area > 0.55f
    }

    private class Region(
        val pixels: IntArray,
        val minX: Int, val maxX: Int, val minY: Int, val maxY: Int,
        val tl: Int, val tr: Int, val br: Int, val bl: Int,
    )

    /** Largest connected bright region of the frame, with its pixel set and extreme corners. */
    private fun largestRegion(mask: BooleanArray, w: Int, h: Int): Region? {
        val visited = BooleanArray(mask.size)
        val queue = IntArray(mask.size)
        var bestPixels: IntArray? = null
        var bMinX = 0; var bMaxX = 0; var bMinY = 0; var bMaxY = 0
        var bTl = 0; var bTr = 0; var bBr = 0; var bBl = 0
        for (start in mask.indices) {
            if (!mask[start] || visited[start]) continue
            var head = 0; var tail = 0
            queue[tail++] = start; visited[start] = true
            var minX = w; var maxX = -1; var minY = h; var maxY = -1
            var tlV = Int.MAX_VALUE; var brV = Int.MIN_VALUE; var trV = Int.MIN_VALUE; var blV = Int.MAX_VALUE
            var tl = start; var br = start; var tr = start; var bl = start
            while (head < tail) {
                val p = queue[head++]
                val x = p % w; val y = p / w
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
                val s = x + y; val d = x - y
                if (s < tlV) { tlV = s; tl = p }
                if (s > brV) { brV = s; br = p }
                if (d > trV) { trV = d; tr = p }
                if (d < blV) { blV = d; bl = p }
                if (x > 0 && mask[p - 1] && !visited[p - 1]) { visited[p - 1] = true; queue[tail++] = p - 1 }
                if (x < w - 1 && mask[p + 1] && !visited[p + 1]) { visited[p + 1] = true; queue[tail++] = p + 1 }
                if (y > 0 && mask[p - w] && !visited[p - w]) { visited[p - w] = true; queue[tail++] = p - w }
                if (y < h - 1 && mask[p + w] && !visited[p + w]) { visited[p + w] = true; queue[tail++] = p + w }
            }
            if (bestPixels == null || tail > bestPixels.size) {
                bestPixels = queue.copyOf(tail)
                bMinX = minX; bMaxX = maxX; bMinY = minY; bMaxY = maxY
                bTl = tl; bTr = tr; bBr = br; bBl = bl
            }
        }
        val px = bestPixels ?: return null
        return Region(px, bMinX, bMaxX, bMinY, bMaxY, bTl, bTr, bBr, bBl)
    }

    /**
     * Splits an open book into its two pages: the gutter is the darkest column band near the middle of
     * the bright body, and each half runs from that band out to the body's own outer corners.
     */
    internal fun splitSpread(mask: BooleanArray, w: Int, h: Int): List<Quad>? {
        val region = largestRegion(mask, w, h) ?: return null
        val bw = region.maxX - region.minX + 1
        val bh = region.maxY - region.minY + 1
        if (bh <= 0 || bw < 0.55f * w) return null
        val aspect = bw.toFloat() / bh
        if (aspect < 1.15f || aspect > 3.6f) return null
        val areaFrac = region.pixels.size.toFloat() / (w * h)
        if (areaFrac < 0.18f) return null

        val colCount = IntArray(w)
        for (p in region.pixels) colCount[p % w]++
        val leftEdge = region.minX + Math.round(0.22f * bw)
        val rightEdge = region.maxX - Math.round(0.22f * bw)
        if (rightEdge - leftEdge < 4) return null

        var spineX = -1
        // 1. A shadowed gutter: a column with far less paper than the columns beside it.
        var minCount = Int.MAX_VALUE
        for (x in leftEdge..rightEdge) {
            if (colCount[x] < minCount) { minCount = colCount[x]; spineX = x }
        }
        val sideAvg = ((colCount[leftEdge - Math.max(1, bw / 10)] + colCount[rightEdge + Math.max(1, bw / 10)]) / 2).coerceAtLeast(1)
        // A gutter that is not in shadow cannot be told apart from the middle of a single landscape page:
        // measured on synthetic photos, the print-free strip of an open book and the column gap of one wide
        // page have the same profile, and splitting the wrong one cuts a good page in half. So the automatic
        // split needs the shadow; an unshadowed spread is left whole for the user to cut in the editor.
        if (spineX < 0 || minCount > 0.7f * sideAvg) return null

        var topY = Int.MAX_VALUE
        var botY = Int.MIN_VALUE
        for (p in region.pixels) {
            if (kotlin.math.abs((p % w) - spineX) <= 2) {
                val y = p / w
                if (y < topY) topY = y
                if (y > botY) botY = y
            }
        }
        if (topY == Int.MAX_VALUE || botY - topY < 0.5f * h) return null

        fun nx(x: Int) = x.toFloat() / (w - 1)
        fun ny(y: Int) = y.toFloat() / (h - 1)
        val sx = nx(spineX)
        val left = Quad(floatArrayOf(
            nx(region.tl % w), ny(region.tl / w),
            sx, ny(topY),
            sx, ny(botY),
            nx(region.bl % w), ny(region.bl / w),
        ))
        val right = Quad(floatArrayOf(
            sx, ny(topY),
            nx(region.tr % w), ny(region.tr / w),
            nx(region.br % w), ny(region.br / w),
            sx, ny(botY),
        ))
        if (!isPageHalf(left, w, h) || !isPageHalf(right, w, h)) return null
        return listOf(left, right)
    }

    /**
     * Two scored pages that sit next to each other, at the same height, with the same size, and touch at a
     * shared vertical edge: the two halves of one open book.
     */
    private fun sideBySidePair(scored: List<Pair<Quad, Float>>, w: Int, h: Int): List<Quad>? {
        if (scored.size < 2) return null
        val sorted = scored.sortedByDescending { it.second }.take(4)
        for (i in sorted.indices) for (j in i + 1 until sorted.size) {
            val a = sorted[i].first
            val b = sorted[j].first
            val ax0 = minOf(a.x(0), a.x(3)); val ax1 = maxOf(a.x(1), a.x(2))
            val bx0 = minOf(b.x(0), b.x(3)); val bx1 = maxOf(b.x(1), b.x(2))
            val (l, r) = if (ax0 < bx0) a to b else b to a
            val lx1 = maxOf(l.x(1), l.x(2)); val rx0 = minOf(r.x(0), r.x(3))
            if (rx0 < lx1 - 0.12f) continue                     // overlapping, not side by side
            if (rx0 - lx1 > 0.22f) continue                     // a gap: two separate sheets
            val lTop = minOf(l.y(0), l.y(1)); val lBot = maxOf(l.y(2), l.y(3))
            val rTop = minOf(r.y(0), r.y(1)); val rBot = maxOf(r.y(2), r.y(3))
            val overlap = minOf(lBot, rBot) - maxOf(lTop, rTop)
            if (overlap < 0.6f * minOf(lBot - lTop, rBot - rTop)) continue
            val hRatio = (lBot - lTop) / (rBot - rTop).coerceAtLeast(1e-3f)
            if (hRatio < 0.65f || hRatio > 1.55f) continue
            val unionWidth = maxOf(lx1, maxOf(r.x(1), r.x(2))) - minOf(l.x(0), l.x(3))
            if (unionWidth < 0.55f) continue
            // The mask stops at the shadow of the gutter; take the two halves out to its middle so a page
            // does not lose the column of text nearest the spine. The shadowed strip is easy to trim.
            val spine = (lx1 + rx0) / 2f
            val left = Quad(floatArrayOf(
                l.x(0), l.y(0),
                spine, l.y(1),
                spine, l.y(2),
                l.x(3), l.y(3),
            ))
            val right = Quad(floatArrayOf(
                spine, r.y(0),
                r.x(1), r.y(1),
                r.x(2), r.y(2),
                spine, r.y(3),
            ))
            return listOf(left, right)
        }
        return null
    }

    private fun isPageHalf(quad: Quad, w: Int, h: Int): Boolean {
        if (!quad.isValid()) return false
        val area = quad.area()
        if (area < 0.06f || area > 0.80f) return false
        val aspect = aspectOf(quad, w, h)
        return aspect in 0.3f..2.2f
    }

    private class Candidate(val quad: Quad, val areaFrac: Float, val touches: Int)

    /**
     * Real photos break the page into pieces: ruled lines, handwriting and print are dark holes in
     * a bright page. Close small gaps, fill enclosed holes, then open to cut thin bridges to the
     * background (a notebook edge, a cable) so only the page body remains.
     */
    internal fun cleanMask(raw: BooleanArray, w: Int, h: Int, rc: Int, ro: Int): BooleanArray {
        var m = erode(dilate(raw, w, h, rc), w, h, rc)
        m = fillHoles(m, w, h)
        val opened = dilate(erode(m, w, h, ro), w, h, ro)
        // Opening rounds sharp page corners. Grow the opened body back by the window size, limited to the
        // filled mask, so corners are restored but bridges longer than the window stay cut.
        val grown = dilate(opened, w, h, ro)
        return BooleanArray(m.size) { grown[it] && m[it] }
    }

    /** Square-window dilation; pixels outside the image count as false. */
    internal fun dilate(m: BooleanArray, w: Int, h: Int, r: Int): BooleanArray = window(m, w, h, r, true)

    /** Square-window erosion; pixels outside the image count as true so a page touching the frame is not eaten. */
    internal fun erode(m: BooleanArray, w: Int, h: Int, r: Int): BooleanArray = window(m, w, h, r, false)

    private fun window(m: BooleanArray, w: Int, h: Int, r: Int, any: Boolean): BooleanArray {
        // count of "interesting" pixels (true for dilate, false for erode) in the window
        fun interesting(v: Boolean) = if (any) v else !v
        val tmp = IntArray(w * h)
        for (y in 0 until h) {
            val pre = IntArray(w + 1)
            for (x in 0 until w) pre[x + 1] = pre[x] + if (interesting(m[y * w + x])) 1 else 0
            for (x in 0 until w) tmp[y * w + x] = pre[minOf(w, x + r + 1)] - pre[maxOf(0, x - r)]
        }
        val out = BooleanArray(w * h)
        for (x in 0 until w) {
            val pre = IntArray(h + 1)
            for (y in 0 until h) pre[y + 1] = pre[y] + tmp[y * w + x]
            for (y in 0 until h) {
                val c = pre[minOf(h, y + r + 1)] - pre[maxOf(0, y - r)]
                out[y * w + x] = if (any) c > 0 else c == 0
            }
        }
        return out
    }

    internal fun fillHoles(m: BooleanArray, w: Int, h: Int): BooleanArray {
        val outside = BooleanArray(m.size)
        val q = IntArray(m.size)
        var head = 0; var tail = 0
        fun push(p: Int) { if (!m[p] && !outside[p]) { outside[p] = true; q[tail++] = p } }
        for (x in 0 until w) { push(x); push((h - 1) * w + x) }
        for (y in 0 until h) { push(y * w); push(y * w + w - 1) }
        while (head < tail) {
            val p = q[head++]
            val x = p % w; val y = p / w
            if (x > 0) push(p - 1)
            if (x < w - 1) push(p + 1)
            if (y > 0) push(p - w)
            if (y < h - 1) push(p + w)
        }
        return BooleanArray(m.size) { !outside[it] }
    }

    private fun boxBlur(g: ByteArray, w: Int, h: Int): ByteArray {
        val out = ByteArray(g.size)
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0; var n = 0
            for (dy in -1..1) for (dx in -1..1) {
                val xx = x + dx; val yy = y + dy
                if (xx in 0 until w && yy in 0 until h) { s += g[yy * w + xx].toInt() and 0xFF; n++ }
            }
            out[y * w + x] = (s / n).toByte()
        }
        return out
    }

    /** Every connected region becomes a candidate: a page is not always the biggest bright thing in the frame. */
    private fun regionQuads(mask: BooleanArray, w: Int, h: Int): List<Candidate> {
        val visited = BooleanArray(mask.size)
        val queue = IntArray(mask.size)
        val out = ArrayList<Candidate>()
        val border = 0.01f * maxOf(w, h)
        for (start in mask.indices) {
            if (!mask[start] || visited[start]) continue
            var head = 0; var tail = 0
            queue[tail++] = start; visited[start] = true
            var area = 0
            var tlV = Int.MAX_VALUE; var brV = Int.MIN_VALUE; var trV = Int.MIN_VALUE; var blV = Int.MAX_VALUE
            var tl = start; var br = start; var tr = start; var bl = start
            while (head < tail) {
                val p = queue[head++]
                area++
                val x = p % w; val y = p / w
                val s = x + y; val d = x - y
                if (s < tlV) { tlV = s; tl = p }
                if (s > brV) { brV = s; br = p }
                if (d > trV) { trV = d; tr = p }
                if (d < blV) { blV = d; bl = p }
                if (x > 0 && mask[p - 1] && !visited[p - 1]) { visited[p - 1] = true; queue[tail++] = p - 1 }
                if (x < w - 1 && mask[p + 1] && !visited[p + 1]) { visited[p + 1] = true; queue[tail++] = p + 1 }
                if (y > 0 && mask[p - w] && !visited[p - w]) { visited[p - w] = true; queue[tail++] = p - w }
                if (y < h - 1 && mask[p + w] && !visited[p + w]) { visited[p + w] = true; queue[tail++] = p + w }
            }
            val areaFrac = area.toFloat() / (w * h)
            if (areaFrac < 0.06f) continue
            fun nx(p: Int) = (p % w).toFloat() / (w - 1)
            fun ny(p: Int) = (p / w).toFloat() / (h - 1)
            val quad = Quad(floatArrayOf(nx(tl), ny(tl), nx(tr), ny(tr), nx(br), ny(br), nx(bl), ny(bl)))
            var touches = 0
            val xs = floatArrayOf(nx(tl), nx(tr), nx(br), nx(bl)).map { it * (w - 1) }
            val ys = floatArrayOf(ny(tl), ny(tr), ny(br), ny(bl)).map { it * (h - 1) }
            if (xs.min() <= border) touches = touches or 1
            if (xs.max() >= w - 1 - border) touches = touches or 2
            if (ys.min() <= border) touches = touches or 4
            if (ys.max() >= h - 1 - border) touches = touches or 8
            out += Candidate(quad, areaFrac, touches)
        }
        return out
    }

    /** Returns a score for a plausible page, or null when the shape cannot be a page. */
    private fun score(c: Candidate, w: Int, h: Int): Float? {
        val quad = c.quad
        if (c.areaFrac > 0.80f) return null
        if (!quad.isValid()) return null
        val area = quad.area()
        if (area < 0.06f || area > 0.97f) return null
        // A page is rectangular: its pixels fill most of its own quad. A ragged blob (a mask that leaked
        // into the desk) does not, and its extreme corners are not page corners.
        if (c.areaFrac / area < 0.72f) return null
        // Only a page that fills the frame may touch the frame. A region that runs off one side is the
        // mask bridging the page with whatever sits next to it: the open book's other page, a notebook.
        if (c.touches != 0) {
            val nearFrame = quad.x(0) < 0.08f && quad.y(0) < 0.08f &&
                quad.x(1) > 0.92f && quad.y(1) < 0.08f &&
                quad.x(2) > 0.92f && quad.y(2) > 0.92f &&
                quad.x(3) < 0.08f && quad.y(3) > 0.92f
            if (!nearFrame) return null
        }
        val sides = FloatArray(4) {
            val j = (it + 1) % 4
            val dx = (quad.x(j) - quad.x(it)) * w
            val dy = (quad.y(j) - quad.y(it)) * h
            kotlin.math.sqrt(dx * dx + dy * dy)
        }
        val shortest = sides.min()
        if (shortest < 0.1f * maxOf(w, h)) return null
        if (sides.max() > 4f * shortest) return null
        val aspect = maxOf(sides[0], sides[2]) / maxOf(1e-3f, maxOf(sides[1], sides[3]))
        if (aspect < 0.35f || aspect > 2.2f) return null
        // Prefer a bigger page, and one whose proportions are close to a sheet of paper.
        return area * (1f - 0.25f * kotlin.math.abs(aspect - 0.71f) / 0.71f)
    }
}
