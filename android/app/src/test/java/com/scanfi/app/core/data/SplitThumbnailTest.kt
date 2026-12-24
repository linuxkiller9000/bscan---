package com.scanfi.app.core.data

import android.graphics.BitmapFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.scanfi.app.core.model.PageEdits
import com.scanfi.app.core.model.ScanFilter
import com.scanfi.app.processing.PageRenderer
import com.scanfi.app.processing.Quad
import com.scanfi.app.processing.UvDocCorrector
import com.scanfi.app.models.ModelStore
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The two thumbnails a cut produces, rendered through the same renderer the app uses.
 *
 * A manual harness: it needs one of his spread photos, which stays out of the repository, so it skips unless
 * -Dsplit.photo points at one. It writes both images so they can be looked at, because "each half shows its own
 * crop" is a claim about pixels.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class SplitThumbnailTest {

    @Test
    fun eachHalfRendersItsOwnCrop() {
        val path = System.getProperty("split.photo")
        assumeTrue("no -Dsplit.photo", path != null && File(path).isFile)
        val context = RuntimeEnvironment.getApplication()
        val renderer = PageRenderer(UvDocCorrector(ModelStore(context)))
        val (left, right) = Quad.FULL.splitVertically(0.78f)

        val out = File("/downloads/shots").apply { mkdirs() }
        runBlocking {
            val leftBitmap = renderer.render(path!!, PageEdits(filter = ScanFilter.ORIGINAL, crop = left), 320)
            val rightBitmap = renderer.render(path, PageEdits(filter = ScanFilter.ORIGINAL, crop = right), 320)
            File(out, "split-thumb-left.png").outputStream().use {
                leftBitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
            File(out, "split-thumb-right.png").outputStream().use {
                rightBitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
            // The left half is 78% of the page, the right 22%: the images must differ in shape, not be the
            // same photo twice.
            assertTrue("the halves rendered identical", leftBitmap.width > rightBitmap.width * 2)
            println("left ${leftBitmap.width}x${leftBitmap.height} right ${rightBitmap.width}x${rightBitmap.height}")
        }
        val decoded = BitmapFactory.decodeFile(File(out, "split-thumb-left.png").absolutePath)
        assertTrue("the left thumbnail was not written", decoded != null && decoded.width > 0)
    }
}
