package com.scanfi.app.processing

/**
 * Applies a UVDoc sampling grid to a full-resolution image.
 *
 * The UVDoc network outputs, for every pixel of the flat page, where to read in the photo:
 * a grid of shape H x W x 2 holding (x, y) in -1..1 with align_corners = true.
 * We upscale that grid bilinearly to the requested output size and sample the photo bilinearly.
 * Pixels that fall outside the photo are painted white.
 */
object GridWarp {

    fun warp(
        src: IntArray, sw: Int, sh: Int,
        grid: FloatArray, gw: Int, gh: Int,
        ow: Int, oh: Int,
    ): IntArray {
        require(src.size == sw * sh) { "src size" }
        require(grid.size == gw * gh * 2) { "grid size" }
        val out = IntArray(ow * oh)
        for (oy in 0 until oh) {
            val gyF = if (oh > 1) oy.toFloat() / (oh - 1) * (gh - 1) else 0f
            val gy0 = gyF.toInt().coerceIn(0, gh - 1)
            val gy1 = minOf(gy0 + 1, gh - 1)
            val fy = gyF - gy0
            for (ox in 0 until ow) {
                val gxF = if (ow > 1) ox.toFloat() / (ow - 1) * (gw - 1) else 0f
                val gx0 = gxF.toInt().coerceIn(0, gw - 1)
                val gx1 = minOf(gx0 + 1, gw - 1)
                val fx = gxF - gx0
                val i00 = (gy0 * gw + gx0) * 2
                val i10 = (gy0 * gw + gx1) * 2
                val i01 = (gy1 * gw + gx0) * 2
                val i11 = (gy1 * gw + gx1) * 2
                val nx = bil(grid[i00], grid[i10], grid[i01], grid[i11], fx, fy)
                val ny = bil(grid[i00 + 1], grid[i10 + 1], grid[i01 + 1], grid[i11 + 1], fx, fy)
                val px = (nx + 1f) * 0.5f * (sw - 1)
                val py = (ny + 1f) * 0.5f * (sh - 1)
                out[oy * ow + ox] = if (px < 0f || py < 0f || px > sw - 1 || py > sh - 1) {
                    WHITE
                } else {
                    sample(src, sw, sh, px, py)
                }
            }
        }
        return out
    }

    private const val WHITE = 0xFFFFFFFF.toInt()

    private fun bil(a: Float, b: Float, c: Float, d: Float, fx: Float, fy: Float): Float =
        (a * (1 - fx) + b * fx) * (1 - fy) + (c * (1 - fx) + d * fx) * fy

    private fun sample(src: IntArray, w: Int, h: Int, x: Float, y: Float): Int {
        val x0 = x.toInt().coerceIn(0, w - 1); val y0 = y.toInt().coerceIn(0, h - 1)
        val x1 = minOf(x0 + 1, w - 1); val y1 = minOf(y0 + 1, h - 1)
        val fx = x - x0; val fy = y - y0
        val p00 = src[y0 * w + x0]; val p10 = src[y0 * w + x1]
        val p01 = src[y1 * w + x0]; val p11 = src[y1 * w + x1]
        var res = 0xFF shl 24
        for (shift in intArrayOf(16, 8, 0)) {
            val v = bil(
                ((p00 shr shift) and 0xFF).toFloat(), ((p10 shr shift) and 0xFF).toFloat(),
                ((p01 shr shift) and 0xFF).toFloat(), ((p11 shr shift) and 0xFF).toFloat(), fx, fy,
            )
            res = res or (Math.round(v).coerceIn(0, 255) shl shift)
        }
        return res
    }
}
