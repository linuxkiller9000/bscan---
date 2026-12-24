package com.scanfi.app.core.model

import com.scanfi.app.ocr.OcrLine

/**
 * A page photographed sideways is read by turning the whole image upright first, which is how a turned page
 * becomes an ordinary page of lines instead of a heap of fragments. The lines that come back are in the
 * turned image's coordinates; this maps them back onto the page he actually photographed, so the same-layout
 * document still draws them where they are, turned.
 */
object PageRotation {

    /** Where a point of the original lands in the image turned clockwise by [degrees]. */
    fun forward(x: Float, y: Float, degrees: Int): Pair<Float, Float> = when (degrees.mod(360)) {
        90 -> (1f - y) to x
        180 -> (1f - x) to (1f - y)
        270 -> y to (1f - x)
        else -> x to y
    }

    /** Where a point of the turned image came from on the original page. */
    fun back(x: Float, y: Float, degrees: Int): Pair<Float, Float> = when (degrees.mod(360)) {
        90 -> y to (1f - x)
        180 -> (1f - x) to (1f - y)
        270 -> (1f - y) to x
        else -> x to y
    }

    /** A line read in the turned image, expressed on the original page and drawn turned. */
    fun back(line: OcrLine, degrees: Int): OcrLine {
        val deg = degrees.mod(360)
        if (deg == 0) return line
        val (ax, ay) = back(line.left, line.top, deg)
        val (bx, by) = back(line.right, line.bottom, deg)
        return line.copy(
            left = minOf(ax, bx).coerceIn(0f, 1f),
            top = minOf(ay, by).coerceIn(0f, 1f),
            right = maxOf(ax, bx).coerceIn(0f, 1f),
            bottom = maxOf(ay, by).coerceIn(0f, 1f),
            rotationDegrees = deg,
        )
    }
}
