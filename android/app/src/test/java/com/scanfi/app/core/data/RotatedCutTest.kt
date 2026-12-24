package com.scanfi.app.core.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.scanfi.app.core.model.PageEdits
import com.scanfi.app.core.model.ScanFilter
import com.scanfi.app.models.ModelStore
import com.scanfi.app.processing.PageRenderer
import com.scanfi.app.processing.Quad
import com.scanfi.app.processing.UvDocCorrector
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
 * Cutting a page that has been rotated: the cut has to be left/right on the page as he sees it.
 *
 * The renderer crops first and rotates afterwards, so a crop is expressed in the un-rotated image. That means a
 * "vertical" cut in crop coordinates shows up as a horizontal cut on a page he has turned 90 degrees - which is a
 * cut across the text instead of beside it. This test measures which way the cut lands on screen.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class RotatedCutTest {

    @Test
    fun aCutOnARotatedPageSplitsItSideways() {
        val path = System.getProperty("split.photo")
        assumeTrue("no -Dsplit.photo", path != null && File(path).isFile)
        val context = RuntimeEnvironment.getApplication()
        val renderer = PageRenderer(UvDocCorrector(ModelStore(context)))

        // The page is shown rotated a quarter turn. The crop is applied before the rotation, so the repository
        // cuts across the crop for a turned page; that is what makes the cut look left/right on screen.
        val rotated = PageEdits(filter = ScanFilter.ORIGINAL, rotationDegrees = 90)
        val (left, right) = Quad.FULL.splitHorizontally(0.5f)
        val whole = runBlocking { renderer.render(path!!, rotated, 320) }
        val firstHalf = runBlocking { renderer.render(path, rotated.copy(crop = left), 320) }
        val secondHalf = runBlocking { renderer.render(path, rotated.copy(crop = right), 320) }

        // On screen the page is landscape now. A left/right cut makes two tall halves; a cut across the text makes
        // two wide halves, and that is the bug this test exists to catch.
        val wholeIsLandscape = whole.width > whole.height
        assertTrue("the rotated page should be landscape, was ${whole.width}x${whole.height}", wholeIsLandscape)
        val halfIsTall = firstHalf.height > firstHalf.width
        assertTrue(
            "the half came out ${firstHalf.width}x${firstHalf.height}: the cut ran across the text instead of beside it",
            halfIsTall,
        )
        assertTrue("both halves should be tall", secondHalf.height > secondHalf.width)
        // And the cut that used to be made - a vertical one in crop space - is the one that ran through the text,
        // which is why the axis now depends on the rotation.
        val (oldLeft, _) = Quad.FULL.splitVertically(0.5f)
        val oldHalf = runBlocking { renderer.render(path, rotated.copy(crop = oldLeft), 320) }
        assertTrue(
            "a vertical crop cut should be the wrong one on a turned page, was ${oldHalf.width}x${oldHalf.height}",
            oldHalf.width > oldHalf.height,
        )
    }
}
