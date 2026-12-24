package com.scanfi.app.processing

/** How the page is prepared before Tesseract sees it. The user can retry with another mode. */
enum class OcrPrepMode {
    /** Auto crop to the page, flatten shadows, grayscale, stretch contrast. Best default for printed text. */
    AUTO_GRAY,
    /** As AUTO_GRAY plus 3x3 median noise removal and adaptive black/white. Helps faint or uneven text. */
    BLACK_WHITE,
    /** Only what the user set in the editor (crop, flatten, rotation, filter). No automatic cleanup. */
    AS_EDITED,
}

/** Pure pixel steps for OCR preparation, kept off Bitmap so they are unit tested on the JVM. */
object OcrPrep {

    /** Divides out slow brightness changes (shadows, uneven light) so ink stays dark and paper stays white. */
    fun flattenIllumination(gray: ByteArray, w: Int, h: Int): ByteArray {
        val r = maxOf(8, maxOf(w, h) / 24)
        val bg = boxAverage(boxAverage(gray, w, h, r), w, h, r)
        val out = ByteArray(gray.size)
        for (i in gray.indices) {
            val g = gray[i].toInt() and 0xFF
            val b = maxOf(1, bg[i].toInt() and 0xFF)
            out[i] = minOf(255, g * 235 / b).toByte()
        }
        return out
    }

    /** Linear stretch so the [low]..[high] percentile range becomes 0..255. */
    fun stretch(gray: ByteArray, low: Float = 0.01f, high: Float = 0.60f): ByteArray {
        val hist = IntArray(256)
        for (b in gray) hist[b.toInt() and 0xFF]++
        // Ink is a small share of the page: the dark end uses a low percentile, the white end is paper.
        val lo = percentile(hist, gray.size, low)
        val hi = maxOf(lo + 16, percentile(hist, gray.size, high).coerceAtLeast(200).coerceAtMost(255))
        return ByteArray(gray.size) { i ->
            val v = ((gray[i].toInt() and 0xFF) - lo) * 255 / (hi - lo)
            v.coerceIn(0, 255).toByte()
        }
    }

    private fun percentile(hist: IntArray, total: Int, p: Float): Int {
        val target = (total * p).toLong()
        var acc = 0L
        for (v in 0..255) { acc += hist[v]; if (acc >= target) return v }
        return 255
    }

    fun median3x3(src: ByteArray, w: Int, h: Int): ByteArray {
        val out = src.copyOf()
        val win = IntArray(9)
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            var n = 0
            for (dy in -1..1) for (dx in -1..1) win[n++] = src[(y + dy) * w + x + dx].toInt() and 0xFF
            // insertion sort of 9 values
            for (i in 1 until 9) { val v = win[i]; var j = i - 1; while (j >= 0 && win[j] > v) { win[j + 1] = win[j]; j-- }; win[j + 1] = v }
            out[y * w + x] = win[4].toByte()
        }
        return out
    }

    /** Local-mean threshold: a pixel is ink when clearly darker than its neighbourhood. */
    fun adaptiveThreshold(gray: ByteArray, w: Int, h: Int, bias: Int = 14): ByteArray {
        val r = maxOf(8, minOf(w, h) / 40)
        val mean = boxAverage(gray, w, h, r)
        return ByteArray(gray.size) { i ->
            val g = gray[i].toInt() and 0xFF
            if (g < (mean[i].toInt() and 0xFF) - bias) 0 else 255.toByte()
        }
    }

    fun toGrayBytes(argb: IntArray): ByteArray = PixelOps.toGray(argb)

    fun grayToArgb(gray: ByteArray): IntArray = IntArray(gray.size) {
        val v = gray[it].toInt() and 0xFF
        (0xFF shl 24) or (v shl 16) or (v shl 8) or v
    }

    /** Full pixel chain for a mode (geometry already applied). */
    fun process(argb: IntArray, w: Int, h: Int, mode: OcrPrepMode): IntArray {
        if (mode == OcrPrepMode.AS_EDITED) return argb
        var g = toGrayBytes(argb)
        g = stretch(flattenIllumination(g, w, h))
        if (mode == OcrPrepMode.BLACK_WHITE) {
            g = adaptiveThreshold(median3x3(g, w, h), w, h)
        }
        return grayToArgb(g)
    }

    /** Running-average blur with a (2r+1) square window using prefix sums. */
    internal fun boxAverage(src: ByteArray, w: Int, h: Int, r: Int): ByteArray {
        val tmp = IntArray(w * h)
        val pre = IntArray(maxOf(w, h) + 1)
        for (y in 0 until h) {
            for (x in 0 until w) pre[x + 1] = pre[x] + (src[y * w + x].toInt() and 0xFF)
            for (x in 0 until w) {
                val a = maxOf(0, x - r); val b = minOf(w, x + r + 1)
                tmp[y * w + x] = (pre[b] - pre[a]) / (b - a)
            }
        }
        val out = ByteArray(w * h)
        for (x in 0 until w) {
            for (y in 0 until h) pre[y + 1] = pre[y] + tmp[y * w + x]
            for (y in 0 until h) {
                val a = maxOf(0, y - r); val b = minOf(h, y + r + 1)
                out[y * w + x] = ((pre[b] - pre[a]) / (b - a)).toByte()
            }
        }
        return out
    }
}
