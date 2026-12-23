package com.scanfi.app.processing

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

    /**
     * The two pages of an open book: a cut straight down the middle of this quad, top edge midpoint to
     * bottom edge midpoint. Left half first. Corners are TL, TR, BR, BL, so the cut keeps both halves
     * ordered the same way.
     */
    /**
     * Cut this page into two along a line that runs from the top edge to the bottom edge.
     *
     * [at] is how far along those edges the cut sits: 0.5 is the middle, 0.78 is where the gutter of a book
     * usually is in a photo taken with the target page on the left. Both edges are cut at the same fraction, so
     * a page photographed at an angle still splits into two quads rather than a wedge.
     */
    fun splitVertically(at: Float = 0.5f): Pair<Quad, Quad> {
        val t = at.coerceIn(0.05f, 0.95f)
        val midTopX = x(0) + (x(1) - x(0)) * t; val midTopY = y(0) + (y(1) - y(0)) * t
        val midBottomX = x(3) + (x(2) - x(3)) * t; val midBottomY = y(3) + (y(2) - y(3)) * t
        val left = Quad(floatArrayOf(x(0), y(0), midTopX, midTopY, midBottomX, midBottomY, x(3), y(3)))
        val right = Quad(floatArrayOf(midTopX, midTopY, x(1), y(1), x(2), y(2), midBottomX, midBottomY))
        return left to right
    }

    /**
     * Cut this page into two along a line that runs from the left edge to the right edge.
     *
     * Needed for a page he has turned a quarter turn: the crop is expressed before the rotation, so a cut that has
     * to look left/right on screen is a cut across the crop.
     */
    fun splitHorizontally(at: Float = 0.5f): Pair<Quad, Quad> {
        val t = at.coerceIn(0.05f, 0.95f)
        val midLeftX = x(0) + (x(3) - x(0)) * t; val midLeftY = y(0) + (y(3) - y(0)) * t
        val midRightX = x(1) + (x(2) - x(1)) * t; val midRightY = y(1) + (y(2) - y(1)) * t
        val top = Quad(floatArrayOf(x(0), y(0), x(1), y(1), midRightX, midRightY, midLeftX, midLeftY))
        val bottom = Quad(floatArrayOf(midLeftX, midLeftY, midRightX, midRightY, x(2), y(2), x(3), y(3)))
        return top to bottom
    }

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
