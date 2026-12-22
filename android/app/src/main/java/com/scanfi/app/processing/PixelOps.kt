package com.scanfi.app.processing

/** Pure pixel math on ARGB int arrays and 8-bit gray arrays. No Android classes, so it runs in JVM tests. */
object PixelOps {

    fun luma(argb: Int): Int {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        return (r * 77 + g * 151 + b * 28) shr 8
    }

    fun toGray(argb: IntArray): ByteArray = ByteArray(argb.size) { luma(argb[it]).toByte() }

    /** contrast 1.0 = unchanged, brightness in -1..1 (fraction of full range). */
    fun brightnessContrastLut(brightness: Float, contrast: Float): IntArray {
        val lut = IntArray(256)
        for (i in 0..255) {
            val v = ((i - 128f) * contrast + 128f) + brightness * 255f
            lut[i] = v.toInt().coerceIn(0, 255)
        }
        return lut
    }

    fun applyLut(argb: IntArray, lut: IntArray) {
        for (i in argb.indices) {
            val p = argb[i]
            val r = lut[(p shr 16) and 0xFF]
            val g = lut[(p shr 8) and 0xFF]
            val b = lut[p and 0xFF]
            argb[i] = (p and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or b
        }
    }

    fun toGrayscaleInPlace(argb: IntArray) {
        for (i in argb.indices) {
            val l = luma(argb[i])
            argb[i] = (argb[i] and 0xFF000000.toInt()) or (l shl 16) or (l shl 8) or l
        }
    }

    /**
     * Document black and white: local-mean adaptive threshold using an integral image,
     * which copes with shadows and uneven light. Output pixels are pure black or white.
     */
    fun adaptiveBlackWhite(argb: IntArray, w: Int, h: Int, windowFraction: Float = 0.06f, bias: Int = 10) {
        require(argb.size == w * h)
        val gray = toGray(argb)
        val iw = w + 1
        val integral = LongArray(iw * (h + 1))
        for (y in 0 until h) {
            var rowSum = 0L
            for (x in 0 until w) {
                rowSum += gray[y * w + x].toInt() and 0xFF
                integral[(y + 1) * iw + (x + 1)] = integral[y * iw + (x + 1)] + rowSum
            }
        }
        val half = maxOf(8, (maxOf(w, h) * windowFraction).toInt() / 2)
        for (y in 0 until h) {
            val y0 = maxOf(0, y - half); val y1 = minOf(h, y + half + 1)
            for (x in 0 until w) {
                val x0 = maxOf(0, x - half); val x1 = minOf(w, x + half + 1)
                val sum = integral[y1 * iw + x1] - integral[y0 * iw + x1] - integral[y1 * iw + x0] + integral[y0 * iw + x0]
                val mean = (sum / ((x1 - x0).toLong() * (y1 - y0))).toInt()
                val v = gray[y * w + x].toInt() and 0xFF
                argb[y * w + x] = if (v < mean - bias) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
            }
        }
    }

    /**
     * Otsu's split. [excludeZero] drops bin 0 from the histogram, which is what a sparse edge map needs - there most
     * pixels have no gradient at all and that spike drags the threshold. It is off by default because this histogram
     * is a blurred photograph, not an edge map: measured on the owner's pages, bin 0 holds 0.00-0.33% of the pixels
     * there, and excluding it moves the threshold by at most one grey level. See tools/ocr-lab/zero-otsu.py.
     */
    fun otsuThreshold(gray: ByteArray, excludeZero: Boolean = false): Int {
        val hist = IntArray(256)
        for (b in gray) hist[b.toInt() and 0xFF]++
        if (excludeZero) hist[0] = 0
        val total = gray.size.toLong()
        var sumAll = 0L
        for (i in 0..255) sumAll += i.toLong() * hist[i]
        var wB = 0L; var sumB = 0L; var best = 0.0; var thr = 128
        for (t in 0..255) {
            wB += hist[t]
            if (wB == 0L) continue
            val wF = total - wB
            if (wF == 0L) break
            sumB += t.toLong() * hist[t]
            val mB = sumB.toDouble() / wB
            val mF = (sumAll - sumB).toDouble() / wF
            val between = wB.toDouble() * wF * (mB - mF) * (mB - mF)
            if (between > best) { best = between; thr = t }
        }
        return thr
    }
}
