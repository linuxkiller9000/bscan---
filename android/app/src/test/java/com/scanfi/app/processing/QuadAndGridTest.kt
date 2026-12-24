package com.scanfi.app.processing

import com.scanfi.app.core.model.PageEdits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuadAndGridTest {
    @Test fun fullQuadIsFullFrameAndValid() {
        assertTrue(Quad.FULL.isFullFrame)
        assertTrue(Quad.FULL.isValid())
    }

    @Test fun serializeRoundTrips() {
        val q = Quad(floatArrayOf(0.1f, 0.2f, 0.9f, 0.1f, 0.95f, 0.9f, 0.05f, 0.85f))
        val parsed = Quad.parse(q.serialize())!!
        for (i in 0 until 8) assertEquals(q.pts[i], parsed.pts[i], 1e-4f)
        assertNull(Quad.parse("1,2,3"))
        assertNull(Quad.parse(null))
    }

    @Test fun bowTieQuadIsInvalid() {
        val bow = Quad(floatArrayOf(0.1f, 0.1f, 0.9f, 0.9f, 0.9f, 0.1f, 0.1f, 0.9f))
        assertFalse(bow.isValid())
    }

    @Test fun outputSizeFollowsEdgeLengths() {
        val q = Quad(floatArrayOf(0.1f, 0.1f, 0.6f, 0.1f, 0.6f, 0.9f, 0.1f, 0.9f))
        val (w, h) = q.outputSize(1000, 2000)
        assertEquals(500, w)
        assertEquals(1600, h)
    }

    @Test fun editsIdentityAndRotationWrap() {
        assertTrue(PageEdits().isIdentity)
        val e = PageEdits().rotatedRight().rotatedRight().rotatedRight().rotatedRight()
        assertEquals(0, e.rotationDegrees)
        assertEquals(270, PageEdits().rotatedLeft().rotationDegrees)
        assertFalse(PageEdits(aiDewarp = true).isIdentity)
    }

    @Test fun identityGridReproducesImage() {
        val w = 8; val h = 6
        val src = IntArray(w * h) { 0xFF000000.toInt() or (it * 3 shl 16) or (it * 2 shl 8) or it }
        val gw = 4; val gh = 3
        val grid = FloatArray(gw * gh * 2)
        for (y in 0 until gh) for (x in 0 until gw) {
            grid[(y * gw + x) * 2] = x.toFloat() / (gw - 1) * 2 - 1
            grid[(y * gw + x) * 2 + 1] = y.toFloat() / (gh - 1) * 2 - 1
        }
        val out = GridWarp.warp(src, w, h, grid, gw, gh, w, h)
        assertTrue(out.contentEquals(src))
    }

    @Test fun flippedGridMirrorsHorizontally() {
        val w = 6; val h = 2
        val src = IntArray(w * h) { 0xFF000000.toInt() or (it % w * 40) }
        val gw = 2; val gh = 2
        val grid = floatArrayOf(1f, -1f, -1f, -1f, 1f, 1f, -1f, 1f)
        val out = GridWarp.warp(src, w, h, grid, gw, gh, w, h)
        for (x in 0 until w) assertEquals(src[w - 1 - x], out[x])
    }

    @Test fun outsideSamplesAreWhite() {
        val src = IntArray(4) { 0xFF000000.toInt() }
        val grid = floatArrayOf(5f, 5f, 5f, 5f, 5f, 5f, 5f, 5f)
        val out = GridWarp.warp(src, 2, 2, grid, 2, 2, 2, 2)
        assertTrue(out.all { it == 0xFFFFFFFF.toInt() })
    }

    @Test fun modelInputSizeKeepsAspectAndSnapsToEight() {
        val (w, h) = UvDocCorrector.modelInputSize(3000, 4000)
        assertEquals(712, h)
        assertEquals(0, w % 8)
        assertEquals(0, h % 8)
        assertEquals(3f / 4f, w.toFloat() / h, 0.02f)
    }
}
