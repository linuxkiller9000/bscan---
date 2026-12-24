package com.scanfi.app.processing

import com.scanfi.app.core.model.PageEdits
import com.scanfi.app.core.model.ScanFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PixelOpsTest {
    private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    @Test fun lutIdentityLeavesPixelsAlone() {
        val lut = PixelOps.brightnessContrastLut(0f, 1f)
        for (i in 0..255) assertEquals(i, lut[i])
    }

    @Test fun brightnessRaisesAndClamps() {
        val lut = PixelOps.brightnessContrastLut(0.2f, 1f)
        assertEquals(51 + 100, lut[100])
        assertEquals(255, lut[250])
    }

    @Test fun contrastPushesAwayFromMidGray() {
        val lut = PixelOps.brightnessContrastLut(0f, 2f)
        assertEquals(128, lut[128])
        assertTrue(lut[160] > 160)
        assertTrue(lut[100] < 100)
    }

    @Test fun grayscaleMakesChannelsEqual() {
        val px = intArrayOf(rgb(200, 30, 90), rgb(0, 255, 0))
        PixelOps.toGrayscaleInPlace(px)
        for (p in px) {
            assertEquals((p shr 16) and 0xFF, (p shr 8) and 0xFF)
            assertEquals((p shr 8) and 0xFF, p and 0xFF)
        }
    }

    @Test fun adaptiveBlackWhiteSeparatesTextFromShadowedPaper() {
        val w = 120; val h = 80
        val px = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val paper = 150 + x // light gradient simulating uneven lighting
            val v = if (y in 38..41 && x in 20..100) 40 else paper.coerceAtMost(250)
            px[y * w + x] = rgb(v, v, v)
        }
        PixelOps.adaptiveBlackWhite(px, w, h)
        assertEquals(0xFF000000.toInt(), px[39 * w + 60]) // text is black
        assertEquals(0xFFFFFFFF.toInt(), px[10 * w + 10]) // dark-ish left paper is white
        assertEquals(0xFFFFFFFF.toInt(), px[10 * w + 110]) // bright right paper is white
    }

    @Test fun otsuSplitsTwoPopulations() {
        val g = ByteArray(1000) { if (it < 500) 30 else 220.toByte() }
        val t = PixelOps.otsuThreshold(g)
        assertTrue(t in 30..219)
    }

    @Test fun pageColorOriginalWithoutAdjustmentsIsNoOp() {
        val px = intArrayOf(rgb(10, 20, 30), rgb(200, 100, 50))
        val copy = px.copyOf()
        PageColor.apply(px, 2, 1, PageEdits())
        assertTrue(px.contentEquals(copy))
    }

    @Test fun pageColorBlackWhiteOutputsOnlyBlackOrWhite() {
        val w = 40; val h = 40
        val px = IntArray(w * h) { rgb((it * 7) % 256, (it * 13) % 256, (it * 3) % 256) }
        PageColor.apply(px, w, h, PageEdits(filter = ScanFilter.BLACK_WHITE))
        assertTrue(px.all { it == 0xFF000000.toInt() || it == 0xFFFFFFFF.toInt() })
    }
}
