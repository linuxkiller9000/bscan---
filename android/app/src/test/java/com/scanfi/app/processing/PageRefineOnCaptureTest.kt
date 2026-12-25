package com.scanfi.app.processing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.scanfi.app.boundary.BoundaryResult
import com.scanfi.app.boundary.BoundaryRouter
import com.scanfi.app.boundary.BoundarySource
import com.scanfi.app.boundary.CornerRefine
import com.scanfi.app.boundary.PageBoundary
import com.scanfi.app.boundary.PageBoundaryProvider
import com.scanfi.app.models.ModelStore
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The second look happens on a captured photograph, and nowhere else.
 *
 * He holds the phone over a page and the outline has to keep up frame by frame, so the live detection stays at one
 * pass; the photograph he actually took gets a second one, because that is the run whose corners decide the crop and
 * therefore the text. This pins which path gets which, on the real [PageRenderer], so a later change to either one
 * cannot quietly give the camera two passes or the capture one.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PageRefineOnCaptureTest {

    private class CountingProvider(private val answer: () -> BoundaryResult) : PageBoundaryProvider {
        override val source = BoundarySource.MODEL
        override val isAvailable = true
        var calls = 0
            private set

        override fun detect(gray: ByteArray, width: Int, height: Int): BoundaryResult {
            calls++
            return answer()
        }
    }

    private fun page(width: Int = 400, height: Int = 600): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawColor(Color.WHITE)
        return bmp
    }

    private fun renderer(router: BoundaryRouter): PageRenderer {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return PageRenderer(UvDocCorrector(ModelStore(context)), router)
    }

    private val pageQuad = com.scanfi.app.processing.Quad(floatArrayOf(0.2f, 0.2f, 0.8f, 0.2f, 0.8f, 0.8f, 0.2f, 0.8f))

    @Test
    fun `a captured photograph is looked at twice`() {
        val model = CountingProvider { BoundaryResult.Found(listOf(PageBoundary(pageQuad, BoundarySource.MODEL, 0.9f))) }
        val router = BoundaryRouter(model)
        val bmp = page()
        try {
            val result = renderer(router).locatePage(bmp) as BoundaryResult.Found
            assertEquals(2, model.calls)
            // The second answer is said in the crop's coordinates, so what comes back is that answer mapped onto the
            // photograph - not the raw crop coordinates, which would put the page somewhere it is not.
            val expected = CornerRefine.mapBack(pageQuad, CornerRefine.expandedCrop(pageQuad))
            assertEquals(expected.serialize(), result.pages.single().quad.serialize())
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun `a live frame is looked at once, because the router itself never refines`() {
        val model = CountingProvider { BoundaryResult.Found(listOf(PageBoundary(pageQuad, BoundarySource.MODEL, 0.9f))) }
        val router = BoundaryRouter(model)
        val gray = ByteArray(256 * 256) { 0x7F }
        val result = router.detect(gray, 256, 256) as BoundaryResult.Found
        assertEquals(1, model.calls)
        assertEquals(pageQuad.serialize(), result.pages.single().quad.serialize())
    }

    @Test
    fun `a photograph the first look could not read is not looked at again`() {
        val model = CountingProvider {
            BoundaryResult.Unsure(com.scanfi.app.processing.CropReason.FIT_THE_PAGE, BoundarySource.MODEL)
        }
        val bmp = page()
        try {
            renderer(BoundaryRouter(model)).locatePage(bmp)
            assertEquals(1, model.calls)
        } finally {
            bmp.recycle()
        }
    }
}
