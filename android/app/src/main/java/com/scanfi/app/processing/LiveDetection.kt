package com.scanfi.app.processing

import kotlin.math.abs
import kotlin.math.max

/** Camera frame helpers that work on the raw luminance plane, so they run on the JVM in tests. */
object FrameLuma {
    class Gray(val data: ByteArray, val width: Int, val height: Int)

    /**
     * Shrinks a camera Y plane to about [target] px on the long edge and rotates it upright.
     * [rotationDegrees] is the clockwise turn that makes the sensor image upright (ImageInfo.rotationDegrees).
     */
    fun downscaleUpright(y: ByteArray, rowStride: Int, srcW: Int, srcH: Int, rotationDegrees: Int, target: Int = 256): Gray {
        val rot = ((rotationDegrees % 360) + 360) % 360
        val uprightW = if (rot == 90 || rot == 270) srcH else srcW
        val uprightH = if (rot == 90 || rot == 270) srcW else srcH
        val scale = max(uprightW, uprightH).toFloat() / target
        val ow = max(16, (uprightW / scale).toInt())
        val oh = max(16, (uprightH / scale).toInt())
        val out = ByteArray(ow * oh)
        for (oy in 0 until oh) {
            val uy = minOf(uprightH - 1, (oy * scale).toInt())
            for (ox in 0 until ow) {
                val ux = minOf(uprightW - 1, (ox * scale).toInt())
                val sx: Int; val sy: Int
                when (rot) {
                    90 -> { sx = uy; sy = srcH - 1 - ux }
                    180 -> { sx = srcW - 1 - ux; sy = srcH - 1 - uy }
                    270 -> { sx = srcW - 1 - uy; sy = ux }
                    else -> { sx = ux; sy = uy }
                }
                out[oy * ow + ox] = y[sy * rowStride + sx]
            }
        }
        return Gray(out, ow, oh)
    }
}

/**
 * Smooths the per-frame page outline and decides when the page has been held still long enough to
 * capture. Pure logic with an injected clock, so it is unit tested.
 */
class StabilityTracker(
    private val holdMs: Long = 1000L,
    private val moveTolerance: Float = 0.025f,
    private val lostAfterMs: Long = 400L,
    private val minArea: Float = 0.2f,
) {
    data class State(val quad: Quad?, val stableFraction: Float, val isStable: Boolean)

    private var smooth: FloatArray? = null
    private var anchor: FloatArray? = null
    private var anchorSince = 0L
    private var lastSeen = 0L
    private var needsRearm = false
    private var captureAnchor: FloatArray? = null

    fun update(quad: Quad?, nowMs: Long): State {
        if (quad == null || quad.area() < minArea) {
            if (nowMs - lastSeen > lostAfterMs) {
                smooth = null; anchor = null
                if (needsRearm) { needsRearm = false; captureAnchor = null }
            }
            return State(smooth?.let { Quad(it) }, 0f, false)
        }
        lastSeen = nowMs
        val s = smooth
        val blended = if (s == null) quad.pts.copyOf() else FloatArray(8) { s[it] * 0.5f + quad.pts[it] * 0.5f }
        smooth = blended
        val a = anchor
        if (a == null || maxShift(a, blended) > moveTolerance) {
            anchor = blended.copyOf(); anchorSince = nowMs
        }
        val ca = captureAnchor
        if (needsRearm && ca != null && maxShift(ca, blended) > 0.12f) { needsRearm = false; captureAnchor = null }
        val held = nowMs - anchorSince
        val fraction = if (needsRearm) 0f else (held.toFloat() / holdMs).coerceIn(0f, 1f)
        return State(Quad(blended), fraction, !needsRearm && held >= holdMs)
    }

    /** Call right after capturing: no new auto capture until the page leaves view or clearly moves. */
    fun markCaptured() {
        needsRearm = true
        captureAnchor = smooth?.copyOf()
        anchor = null
    }

    fun reset() { smooth = null; anchor = null; needsRearm = false; captureAnchor = null }

    private fun maxShift(a: FloatArray, b: FloatArray): Float {
        var m = 0f
        for (i in 0 until 8) m = max(m, abs(a[i] - b[i]))
        return m
    }
}
