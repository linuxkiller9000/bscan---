package com.bscan.app.processing

/**
 * Classic edge/region based document finder (no ML): Otsu split into paper and background,
 * largest connected region, then its four extreme corners. Returns null when nothing
 * document-like is found, so callers fall back to manual crop.
 */
object QuadDetector {

    fun detect(gray: ByteArray, w: Int, h: Int): Quad? {
        if (w < 16 || h < 16 || gray.size != w * h) return null
        val blurred = boxBlur(gray, w, h)
        val thr = PixelOps.otsuThreshold(blurred)
        var best: Pair<Quad, Float>? = null
        for (bright in booleanArrayOf(true, false)) {
            val raw = BooleanArray(w * h) { ((blurred[it].toInt() and 0xFF) > thr) == bright }
            val mask = cleanMask(raw, w, h)
            val result = largestRegionQuad(mask, w, h) ?: continue
            if (best == null || result.second > best.second) best = result
        }
        return best?.first
    }

    /**
     * Real photos break the page into pieces: ruled lines, handwriting and print are dark holes in
     * a bright page. Close small gaps, fill enclosed holes, then open to cut thin bridges to the
     * background (a notebook edge, a cable) so only the page body remains.
     */
    internal fun cleanMask(raw: BooleanArray, w: Int, h: Int): BooleanArray {
        val rc = maxOf(2, Math.round(0.03f * maxOf(w, h)))
        val ro = maxOf(2, Math.round(0.025f * maxOf(w, h)))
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

    private fun largestRegionQuad(mask: BooleanArray, w: Int, h: Int): Pair<Quad, Float>? {
        val visited = BooleanArray(mask.size)
        val queue = IntArray(mask.size)
        var bestArea = 0
        var bestTl = 0; var bestBr = 0; var bestTr = 0; var bestBl = 0
        var bestTouch = 0
        for (start in mask.indices) {
            if (!mask[start] || visited[start]) continue
            var head = 0; var tail = 0
            queue[tail++] = start; visited[start] = true
            var area = 0
            var tlV = Int.MAX_VALUE; var brV = Int.MIN_VALUE; var trV = Int.MIN_VALUE; var blV = Int.MAX_VALUE
            var tl = start; var br = start; var tr = start; var bl = start
            var touch = 0
            while (head < tail) {
                val p = queue[head++]
                area++
                val x = p % w; val y = p / w
                if (x == 0 || y == 0 || x == w - 1 || y == h - 1) touch++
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
            if (area > bestArea) {
                bestArea = area; bestTl = tl; bestBr = br; bestTr = tr; bestBl = bl; bestTouch = touch
            }
        }
        val frac = bestArea.toFloat() / (w * h)
        if (frac < 0.12f || frac > 0.97f) return null
        // A region hugging most of the frame border is background, not a page.
        if (bestTouch > 2 * (w + h) * 0.6f) return null
        fun nx(p: Int) = (p % w).toFloat() / (w - 1)
        fun ny(p: Int) = (p / w).toFloat() / (h - 1)
        val quad = Quad(floatArrayOf(nx(bestTl), ny(bestTl), nx(bestTr), ny(bestTr), nx(bestBr), ny(bestBr), nx(bestBl), ny(bestBl)))
        if (!quad.isValid()) return null
        // The quad should cover most of the region, otherwise the shape is not a page.
        if (quad.area() < frac * 0.8f) return null
        return quad to frac
    }
}
