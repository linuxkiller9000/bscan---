package com.scanfi.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.text.TextPaint
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * What the two headings actually measure: ink height, x-height and how much ink each letter puts down.
 * The numbers decide the size compensation, so the two headings read as equals instead of "feels lighter".
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class ArabicHeadingMetricsTest {

    private fun paint(sizeSp: Float, density: Float, bold: Boolean, fake: Boolean) = TextPaint().apply {
        textSize = sizeSp * density
        typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
        isFakeBoldText = fake
        color = Color.BLACK
        isAntiAlias = true
    }

    /** Ink coverage inside the glyph box: the honest proxy for how heavy the stroke looks. */
    private fun ink(text: String, p: TextPaint): Triple<Int, Int, Double> {
        val bounds = Rect()
        p.getTextBounds(text, 0, text.length, bounds)
        val w = (p.measureText(text).toInt() + 4).coerceAtLeast(1)
        val h = (bounds.height() + 4).coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        canvas.drawText(text, 2f, 2f - bounds.top, p)
        var dark = 0
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        for (px in pixels) if (Color.red(px) < 128) dark++
        bitmap.recycle()
        return Triple(bounds.width(), bounds.height(), dark.toDouble() / (bounds.width() * bounds.height()))
    }

    @Test
    fun printHeadingMetrics() {
        val density = 3f
        val latin = "Chemistry chapter 2"
        val arabic = "كيمياء عضوية"
        for (bold in listOf(false, true)) {
            val lp = paint(14f, density, bold, fake = false)
            val ap = paint(14f, density, bold, fake = false)
            val (lw, lh, ld) = ink(latin, lp)
            val (aw, ah, ad) = ink(arabic, ap)
            println(
                "bold=$bold latin inkW=$lw inkH=$lh density=%.4f | arabic inkW=$aw inkH=$ah density=%.4f".format(ld, ad),
            )
        }
        // x-height against the Arabic body height: the thing that makes one line look smaller than the other.
        val lp = paint(14f, density, true, false)
        val ap = paint(14f, density, true, false)
        val lx = Rect().also { lp.getTextBounds("x", 0, 1, it) }
        val ax = Rect().also { ap.getTextBounds("م", 0, 1, it) }
        val lcap = Rect().also { lp.getTextBounds("H", 0, 1, it) }
        println("x-height latin=${lx.height()} arabicBody=${ax.height()} capHeight latin=${lcap.height()}")
        println("factor to match body height = %.3f".format(lx.height().toFloat() / ax.height().toFloat()))

        // Candidates: the size and weight compensations, measured the same way as the Latin reference.
        val target = ink(latin, paint(14f, density, true, false)).third
        println("target latin bold density=%.4f".format(target))
        for (size in listOf(14f, 15f, 16f, 17f)) {
            val faces = listOf("bold" to Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD), "black" to Typeface.create("sans-serif-black", Typeface.BOLD))
            for ((wName, weight) in faces) {
                for (fake in listOf(false, true)) {
                    val p2 = TextPaint().apply {
                        textSize = size * density
                        typeface = weight
                        isFakeBoldText = fake
                        color = Color.BLACK
                        isAntiAlias = true
                    }
                    val (_, h, d) = ink(arabic, p2)
                    val body = Rect().also { p2.getTextBounds("م", 0, 1, it) }.height()
                    println("arabic size=%.1f %s fake=%s inkH=%d body=%d density=%.4f".format(size, wName, fake, h, body, d))
                }
            }
        }
    }
}
