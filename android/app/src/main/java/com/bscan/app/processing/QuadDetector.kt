package com.bscan.app.processing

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

    fun detect(gray: ByteArray, w: Int, h: Int): Quad? {
        if (w < 16 || h < 16 || gray.size != w * h) return null
        val blurred = boxBlur(gray, w, h)
        val thr = PixelOps.otsuThreshold(blurred)
        // Small windows: closing must not bridge a page to the object next to it.
        val rc = maxOf(1, Math.round(0.008f * maxOf(w, h)))
        val ro = maxOf(1, Math.round(0.006f * maxOf(w, h)))
        var best: Pair<Quad, Float>? = null
        for (bright in booleanArrayOf(true, false)) {
            val raw = BooleanArray(w * h) { ((blurred[it].toInt() and 0xFF) > thr) == bright }
            val mask = cleanMask(raw, w, h, rc, ro)
            for (candidate in regionQuads(mask, w, h)) {
                val score = score(candidate, w, h) ?: continue
                if (best == null || score > best.second) best = candidate.quad to score
            }
        }
        return best?.first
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
