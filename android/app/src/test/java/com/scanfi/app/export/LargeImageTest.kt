package com.scanfi.app.export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.scanfi.app.models.ModelStore
import com.scanfi.app.processing.ImageInspector
import com.scanfi.app.processing.PageRenderer
import com.scanfi.app.processing.UvDocCorrector
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** A big photo must be sampled down, never decoded at full size into memory. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class LargeImageTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun samplingKeepsTheLongEdgeAtTheCap() {
        // The number the decoder uses, checked directly: a 4000 px photo at a 1600 px cap decodes at 2000
        // or less, which is the whole point of sampling (a full decode of that photo is 48 MB).
        assertEquals(2, ImageInspector.calculateInSampleSize(4000, 3000, 1600))
        assertEquals(4, ImageInspector.calculateInSampleSize(8000, 6000, 1600))
        assertEquals(1, ImageInspector.calculateInSampleSize(1600, 1200, 1600))
    }

    @Test
    fun aLargePhotoIsDecodedWithinTheCap() = runBlocking {
        val f = File(tmp.newFolder("pages"), "big.jpg")
        val bmp = Bitmap.createBitmap(2400, 3200, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawColor(Color.WHITE)
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        bmp.recycle()
        val renderer = PageRenderer(UvDocCorrector(ModelStore(RuntimeEnvironment.getApplication())))
        val decoded = renderer.decodeOriented(f.path, 1600)
        try {
            assertTrue("long edge must respect the cap, was ${decoded.width}x${decoded.height}",
                maxOf(decoded.width, decoded.height) <= 1600)
        } finally {
            decoded.recycle()
        }
    }
}
