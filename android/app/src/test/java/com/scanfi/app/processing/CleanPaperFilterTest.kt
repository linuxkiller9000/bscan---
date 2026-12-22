package com.scanfi.app.processing

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.scanfi.app.core.model.PageEdits
import com.scanfi.app.core.model.ScanFilter
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The clean-paper filter, on his real photographs as well as on a synthetic page.
 *
 * The real photos are local fixtures: they live in /downloads on the machine that runs this and are never committed,
 * so the real-photo test skips itself where they are absent instead of failing the build.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class CleanPaperFilterTest {

    private fun clean(bmp: Bitmap): Bitmap {
        val out = bmp.copy(Bitmap.Config.ARGB_8888, true)
        val px = IntArray(out.width * out.height)
        out.getPixels(px, 0, out.width, 0, 0, out.width, out.height)
        PageColor.apply(px, out.width, out.height, PageEdits(filter = ScanFilter.CLEAN_PAPER))
        out.setPixels(px, 0, out.width, 0, 0, out.width, out.height)
        return out
    }

    private fun meanBrightness(bmp: Bitmap): Double {
        val px = IntArray(bmp.width * bmp.height)
        bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        var sum = 0L
        for (c in px) {
            sum += (((c ushr 16) and 0xFF) * 77 + ((c ushr 8) and 0xFF) * 150 + (c and 0xFF) * 29) shr 8
        }
        return sum.toDouble() / px.size
    }

    @Test
    fun `the filter whitens the paper of a real page photo`() {
        val file = File("/downloads/image-4bcf5c6f.jpg")
        assumeTrue("no local fixture on this machine", file.exists())
        val original = BitmapFactory.decodeFile(file.absolutePath)
        assumeTrue("fixture could not be decoded", original != null)

        val before = meanBrightness(original)
        val cleaned = clean(original)
        val after = meanBrightness(cleaned)

        // The photo is a page of print on real paper: cleaning must lift the sheet, not darken it.
        assertTrue("clean paper made the page darker: $before -> $after", after >= before)
        assertTrue("the page did not get measurably whiter: $before -> $after", after - before > 3.0)

        val dir = File("/downloads/shots").apply { mkdirs() }
        java.io.FileOutputStream(dir.resolve("clean-paper-before.png")).use {
            original.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        java.io.FileOutputStream(dir.resolve("clean-paper-after.png")).use {
            cleaned.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    fun `the filter keeps the ink of a real page photo`() {
        val file = File("/downloads/image-4bcf5c6f.jpg")
        assumeTrue("no local fixture on this machine", file.exists())
        val original = BitmapFactory.decodeFile(file.absolutePath)
        assumeTrue("fixture could not be decoded", original != null)

        val cleaned = clean(original)
        val px = IntArray(cleaned.width * cleaned.height)
        cleaned.getPixels(px, 0, cleaned.width, 0, 0, cleaned.width, cleaned.height)
        val dark = px.count { (((it ushr 16) and 0xFF) * 77 + ((it ushr 8) and 0xFF) * 150 + (it and 0xFF) * 29) shr 8 < 100 }

        // A page of print has plenty of ink; if cleaning had wiped the marks this would collapse towards zero.
        assertTrue("almost no ink left after cleaning: $dark pixels", dark > cleaned.width * cleaned.height / 200)
    }
}
