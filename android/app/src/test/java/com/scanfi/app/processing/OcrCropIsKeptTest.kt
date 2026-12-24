package com.scanfi.app.processing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.scanfi.app.core.model.PageEdits
import com.scanfi.app.models.ModelStore
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The crop he sets has to be the shape the reading actually uses.
 *
 * He photographed a page, cropped it, and the extract told him it had "used the whole image (no crop applied or
 * found)" and returned two words at 44% confidence. That message was the app lying about its own state: the flag it
 * printed was "did I auto-crop", which is false when the person's own crop was used. This test pins the real answer,
 * on the real code path, with a real crop: the bitmap that reaches the recogniser must be the cropped one, and the
 * report must say so.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OcrCropIsKeptTest {

    private fun pageFile(width: Int = 400, height: Int = 600): File {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawColor(Color.WHITE)
        val file = File.createTempFile("scanfi-page-", ".jpg")
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        bmp.recycle()
        return file
    }

    private fun renderer(): PageRenderer {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return PageRenderer(UvDocCorrector(ModelStore(context)))
    }

    @Test
    fun `a crop he set is the shape the reading uses, and it says so`() = runBlocking {
        val file = pageFile()
        // The left half of the page: half as wide as the photo, the same height.
        val crop = Quad(floatArrayOf(0f, 0f, 0.5f, 0f, 0.5f, 1f, 0f, 1f))
        val prepared = renderer().prepareForOcr(file.absolutePath, PageEdits(crop = crop), OcrPrepMode.AUTO_GRAY)
        try {
            assertEquals(PageRenderer.CropSource.USER_CROP, prepared.source)
            val aspect = prepared.bitmap.width.toFloat() / prepared.bitmap.height
            // The source photo is 0.667 wide-per-tall; the left half is 0.333. Anything near the photo's own shape
            // would mean the crop was dropped on the way to the recogniser.
            assertTrue("reading used a ${prepared.bitmap.width}x${prepared.bitmap.height} image: $aspect", aspect < 0.45f)
        } finally {
            prepared.bitmap.recycle()
            file.delete()
        }
    }

    @Test
    fun `without a crop it does not claim one`() = runBlocking {
        val file = pageFile()
        val prepared = renderer().prepareForOcr(file.absolutePath, PageEdits.NONE, OcrPrepMode.AUTO_GRAY)
        try {
            assertNotEquals(PageRenderer.CropSource.USER_CROP, prepared.source)
        } finally {
            prepared.bitmap.recycle()
            file.delete()
        }
    }


    /**
     * What was in shot but outside the page must never reach the recogniser.
     *
     * His photo had a header and a table around the page, and the reading came back with text that was not the
     * page. The guard is the input itself: the bitmap handed to the engine is built only from inside his corners,
     * so nothing outside them can appear in the result. Blue here stands for "outside the page" because it cannot
     * be produced by any pixel of the page: if one blue pixel survived, the frame was read.
     */
    @Test
    fun `nothing outside his corners reaches the reading`() = runBlocking {
        val bmp = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        // The page: black lines, the way print looks.
        val ink = android.graphics.Paint().apply { color = Color.BLACK; strokeWidth = 3f }
        for (y in 40 until 560 step 30) canvas.drawLine(20f, y.toFloat(), 180f, y.toFloat(), ink)
        // Outside the page: the header, the table, the desk - everything that is not the document.
        canvas.drawRect(200f, 0f, 400f, 600f, android.graphics.Paint().apply { color = Color.rgb(0, 0, 255) })
        val file = File.createTempFile("scanfi-outside-", ".png")
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()

        val crop = Quad(floatArrayOf(0f, 0f, 0.5f, 0f, 0.5f, 1f, 0f, 1f))
        val input = renderer().prepareReading(file.absolutePath, PageEdits(crop = crop), OcrPrepMode.AS_EDITED)
        try {
            assertTrue("the reading was refused", input is PageRenderer.OcrInput.Ready)
            val page = input as PageRenderer.OcrInput.Ready
            assertEquals(PageRenderer.CropSource.USER_CROP, page.source)
            val px = IntArray(page.bitmap.width * page.bitmap.height)
            page.bitmap.getPixels(px, 0, page.bitmap.width, 0, 0, page.bitmap.width, page.bitmap.height)
            val blue = px.count { c ->
                val r = (c shr 16) and 0xFF; val g = (c shr 8) and 0xFF; val b = c and 0xFF
                b > 200 && r < 60 && g < 60
            }
            assertEquals("pixels from outside the page reached the reading", 0, blue)
            val dark = px.count { c ->
                val r = (c shr 16) and 0xFF; val g = (c shr 8) and 0xFF; val b = c and 0xFF
                r < 90 && g < 90 && b < 90
            }
            assertTrue("the page's own print did not survive the crop", dark > 200)
            page.bitmap.recycle()
        } finally {
            file.delete()
        }
    }

    /**
     * With no crop and no page found, the reading is refused instead of being taken from the whole photograph.
     * This is the state his screen was in when it reported 44% confidence on two words.
     */
    @Test
    fun `no crop and no page found is refused, not read from the frame`() = runBlocking {
        val file = pageFile()
        val input = renderer().prepareReading(file.absolutePath, PageEdits.NONE, OcrPrepMode.AUTO_GRAY)
        try {
            assertTrue("the whole frame was read anyway: $input", input is PageRenderer.OcrInput.NoPage)
        } finally {
            file.delete()
        }
    }

    @Test
    fun `as edited always reports what it used`() = runBlocking {
        val file = pageFile()
        val crop = Quad(floatArrayOf(0.25f, 0.25f, 0.75f, 0.25f, 0.75f, 0.75f, 0.25f, 0.75f))
        val prepared = renderer().prepareForOcr(file.absolutePath, PageEdits(crop = crop), OcrPrepMode.AS_EDITED)
        try {
            assertEquals(PageRenderer.CropSource.USER_CROP, prepared.source)
        } finally {
            prepared.bitmap.recycle()
            file.delete()
        }
    }
}
