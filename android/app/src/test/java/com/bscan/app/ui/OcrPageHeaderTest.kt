package com.bscan.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bscan.app.core.data.storage.SampledBitmapLoader
import com.bscan.app.core.model.ScanPage
import com.bscan.app.core.ui.theme.BscanTheme
import com.bscan.app.feature.ocr.PageThumb
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The page thumbnail that sits next to a page's text on the reading screen. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class OcrPageHeaderTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun theThumbRendersNextToThePageNumber() {
        val page = ScanPage(
            id = "p2", projectId = "p", pageOrder = 1, displayName = "Page 2",
            originalFilePath = "/downloads/image-4bcf5c6f.jpg", thumbnailFilePath = null,
            widthPx = 2400, heightPx = 3200, fileSizeBytes = 1, mimeType = "image/jpeg", createdAtEpochMs = 0,
        )
        rule.setContent {
            BscanTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            PageThumb(page = page, bitmapLoader = SampledBitmapLoader(), onClick = {})
                            Text("Page 2", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        val dir = java.io.File("/downloads/shots").apply { mkdirs() }
        val target = dir.resolve("ocr-page-thumb.png")

        // The image loads off the main thread, so a single capture can land before it arrives and record a
        // placeholder. That is exactly the shot that made the thumbnail look broken: capture until the pixels
        // inside the thumbnail box show a page, then keep that one, and fail if it never arrives.
        var best = 0.0
        repeat(40) {
            rule.onRoot().captureRoboImage(target.absolutePath)
            val ink = thumbnailInk(target)
            if (ink > best) best = ink
            if (ink > 0.05) return@repeat
            Thread.sleep(50)
            rule.waitForIdle()
        }
        rule.onRoot().captureRoboImage(target.absolutePath)
        val finalInk = thumbnailInk(target)
        println("thumbnail ink fraction = %.3f (best seen %.3f) at $target".format(finalInk, best))
        org.junit.Assert.assertTrue(
            "the thumbnail must show the page, not a placeholder (ink fraction %.3f)".format(finalInk),
            finalInk > 0.05,
        )
    }

    /** How much of the thumbnail box is neither the card colour nor a flat fill: a placeholder scores ~0. */
    private fun thumbnailInk(file: java.io.File): Double {
        val bitmap = android.graphics.BitmapFactory.decodeFile(file.absolutePath) ?: return 0.0
        val density = 3f
        val x0 = (16 * density).toInt() + 4
        val y0 = (16 * density).toInt() + 4
        val w = (44 * density).toInt() - 8
        val h = (60 * density).toInt() - 8
        var varied = 0
        var total = 0
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, x0, y0, w, h)
        val first = pixels.firstOrNull() ?: return 0.0
        for (px in pixels) {
            total++
            val dr = kotlin.math.abs(android.graphics.Color.red(px) - android.graphics.Color.red(first))
            val dg = kotlin.math.abs(android.graphics.Color.green(px) - android.graphics.Color.green(first))
            val db = kotlin.math.abs(android.graphics.Color.blue(px) - android.graphics.Color.blue(first))
            if (dr + dg + db > 30) varied++
        }
        bitmap.recycle()
        return if (total == 0) 0.0 else varied.toDouble() / total
    }
}
