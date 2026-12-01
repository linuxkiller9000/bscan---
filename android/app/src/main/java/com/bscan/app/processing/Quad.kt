package com.bscan.app.processing

import kotlin.math.hypot

/** Four document corners in normalized image coordinates (0..1), order TL, TR, BR, BL. */
data class Quad(val pts: FloatArray) {
    init { require(pts.size == 8) { "Quad needs 8 values" } }

    fun x(i: Int) = pts[i * 2]
    fun y(i: Int) = pts[i * 2 + 1]

    val isFullFrame: Boolean
        get() = FULL.pts.indices.all { kotlin.math.abs(pts[it] - FULL.pts[it]) < 1e-4f }

    /** Output size in pixels for a perspective crop from an image of the given size. */
    fun outputSize(srcW: Int, srcH: Int): Pair<Int, Int> {
        fun d(a: Int, b: Int) = hypot((x(a) - x(b)) * srcW, (y(a) - y(b)) * srcH)
        val w = Math.round(maxOf(d(0, 1), d(3, 2))).coerceAtLeast(1)
        val h = Math.round(maxOf(d(0, 3), d(1, 2))).coerceAtLeast(1)
        return w to h
    }

    /** Convex and ordered clockwise with a sensible area. Used to reject degenerate handle drags. */
    fun isValid(): Boolean {
        var sign = 0
        for (i in 0 until 4) {
            val a = i; val b = (i + 1) % 4; val c = (i + 2) % 4
            val cross = (x(b) - x(a)) * (y(c) - y(b)) - (y(b) - y(a)) * (x(c) - x(b))
            val s = if (cross > 0) 1 else if (cross < 0) -1 else 0
            if (s == 0) return false
            if (sign == 0) sign = s else if (s != sign) return false
        }
        return area() > 0.02f
    }

    fun area(): Float {
        var a = 0f
        for (i in 0 until 4) {
            val j = (i + 1) % 4
            a += x(i) * y(j) - x(j) * y(i)
        }
        return kotlin.math.abs(a) / 2f
    }

    fun serialize(): String = pts.joinToString(",") { "%.5f".format(java.util.Locale.US, it) }

    override fun equals(other: Any?) = other is Quad && pts.contentEquals(other.pts)
    override fun hashCode() = pts.contentHashCode()

    companion object {
        val FULL = Quad(floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f))

        fun parse(text: String?): Quad? {
            if (text.isNullOrBlank()) return null
            val parts = text.split(',').mapNotNull { it.trim().toFloatOrNull() }
            return if (parts.size == 8) Quad(parts.toFloatArray()) else null
        }
    }
}
