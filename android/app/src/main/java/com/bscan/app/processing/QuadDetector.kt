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
            val mask = BooleanArray(w * h) { ((blurred[it].toInt() and 0xFF) > thr) == bright }
            val result = largestRegionQuad(mask, w, h) ?: continue
            if (best == null || result.second > best.second) best = result
        }
        return best?.first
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
