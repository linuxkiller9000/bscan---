package com.scanfi.app.ui

import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertTrue

/**
 * Captures a screenshot only once the region that matters actually has content in it.
 *
 * A single capture after `waitForIdle()` is not enough when the thing being photographed loads off the main
 * thread: it lands on the loading spinner and the shot shows an empty box. That happened once and an empty
 * thumbnail was reported as a rendered page. This helper keeps capturing until the region shows variation,
 * keeps that shot, and fails when it never does, so an empty box cannot be presented as evidence.
 */
object RenderShot {

    /**
     * @param boxDp the region to watch, as left, top, width, height in dp; null watches the whole image.
     * @param minVariation the fraction of the region that must differ from its first pixel.
     */
    fun captureWithContent(
        rule: ComposeContentTestRule,
        target: File,
        boxDp: IntArray? = null,
        minVariation: Double = 0.05,
        attempts: Int = 40,
    ) {
        target.parentFile?.mkdirs()
        var best = 0.0
        repeat(attempts) {
            rule.onRoot().captureRoboImage(target.absolutePath)
            val variation = variation(target, boxDp)
            if (variation > best) best = variation
            if (variation >= minVariation) {
                println("shot ${target.name}: variation %.3f".format(variation))
                return
            }
            Thread.sleep(50)
            rule.waitForIdle()
        }
        rule.onRoot().captureRoboImage(target.absolutePath)
        val final = variation(target, boxDp)
        println("shot ${target.name}: variation %.3f (best %.3f) - content never arrived".format(final, best))
        assertTrue(
            "the shot %s has nothing in it (variation %.3f)".format(target.name, final),
            final >= minVariation,
        )
    }

    private fun variation(file: File, boxDp: IntArray?): Double {
        val bitmap = BitmapFactory.decodeFile(file.absolutePath) ?: return 0.0
        val density = 3f
        val x0 = boxDp?.let { (it[0] * density).toInt() } ?: 0
        val y0 = boxDp?.let { (it[1] * density).toInt() } ?: 0
        val w = boxDp?.let { (it[2] * density).toInt() } ?: bitmap.width
        val h = boxDp?.let { (it[3] * density).toInt() } ?: bitmap.height
        val width = minOf(w, bitmap.width - x0)
        val height = minOf(h, bitmap.height - y0)
        if (width <= 0 || height <= 0) {
            bitmap.recycle()
            return 0.0
        }
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, x0, y0, width, height)
        val first = pixels[0]
        var varied = 0
        for (px in pixels) {
            if (abs(Color.red(px) - Color.red(first)) + abs(Color.green(px) - Color.green(first)) +
                abs(Color.blue(px) - Color.blue(first)) > 30
            ) {
                varied++
            }
        }
        bitmap.recycle()
        return varied.toDouble() / pixels.size
    }
}
