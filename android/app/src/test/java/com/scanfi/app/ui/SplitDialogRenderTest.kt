package com.scanfi.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.isDialog
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.scanfi.app.core.ui.theme.BscanTheme
import com.scanfi.app.feature.editor.SplitDialog
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The cut dialog at 360dp: the sentence, the position, and the slider a thumb can actually grab. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h740dp-xxhdpi")
class SplitDialogRenderTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun theDialogRendersWithTheCutPosition() {
        rule.setContent {
            BscanTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    SplitDialog(
                        cutAt = 0.78f,
                        // A page photographed at an angle: the cut has to follow the crop, not the box.
                        crop = com.scanfi.app.processing.Quad(
                            floatArrayOf(0.12f, 0.06f, 0.86f, 0.12f, 0.94f, 0.90f, 0.06f, 0.84f),
                        ),
                        // A stand-in page: two columns of "text" so the cut line can be seen crossing the page.
                        preview = Bitmap.createBitmap(240, 320, Bitmap.Config.ARGB_8888).apply {
                            val paint = Paint().apply { color = Color.rgb(250, 250, 245) }
                            Canvas(this).drawRect(0f, 0f, 240f, 320f, paint)
                            paint.color = Color.rgb(40, 40, 40)
                            for (row in 0 until 9) {
                                val y = 20f + row * 30f
                                Canvas(this).drawRect(18f, y, 130f, y + 6f, paint)
                                Canvas(this).drawRect(150f, y, 220f, y + 6f, paint)
                            }
                        },
                        onCutChange = {},
                        onConfirm = {},
                        onDismiss = {},
                    )
                }
            }
        }
        rule.waitForIdle()
        val out = File("/downloads/shots/split-dialog-360dp.png")
        out.parentFile?.mkdirs()
        // The dialog lives in its own window, so the frame has two roots; capture the dialog itself.
        rule.onNode(isDialog()).captureRoboImage(out.absolutePath)
        println("wrote " + out.absolutePath)
    }

    /**
     * The same dialog over one of his real spread photos, so the cut line is judged on a page rather than on a
     * synthetic one. Skips unless -Dsplit.photo points at a photo, which stays out of the repository.
     */
    @Test
    fun theCutLineOnARealSpreadPhoto() {
        val path = System.getProperty("split.photo")
        org.junit.Assume.assumeTrue("no -Dsplit.photo", path != null && File(path).isFile)
        val photo = BitmapFactory.decodeFile(path)
        org.junit.Assume.assumeTrue("photo could not be decoded", photo != null)
        rule.setContent {
            BscanTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    SplitDialog(cutAt = 0.78f, preview = photo, onCutChange = {}, onConfirm = {}, onDismiss = {})
                }
            }
        }
        rule.waitForIdle()
        val out = File("/downloads/shots/split-dialog-real-spread.png")
        rule.onNode(isDialog()).captureRoboImage(out.absolutePath)
        println("wrote " + out.absolutePath)
    }

    /**
     * The same dialog in Arabic, right to left. He reads the app in Arabic, and a slider that runs the wrong way or a
     * cut line drawn on the wrong side is the kind of thing only a picture shows.
     */
    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w360dp-h740dp-xxhdpi")
    fun theDialogRendersRightToLeftInArabic() {
        arabicShot(0.78f, "split-dialog-360dp-ar.png")
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w360dp-h740dp-xxhdpi")
    fun theArabicSliderAndTheCutAgreeAtTheOtherEnd() {
        arabicShot(0.2f, "split-dialog-360dp-ar-low.png")
    }

    private fun arabicShot(cutAt: Float, name: String) {
        rule.setContent {
            BscanTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    SplitDialog(
                        cutAt = cutAt,
                        crop = com.scanfi.app.processing.Quad(
                            floatArrayOf(0.12f, 0.06f, 0.86f, 0.12f, 0.94f, 0.90f, 0.06f, 0.84f),
                        ),
                        preview = Bitmap.createBitmap(240, 320, Bitmap.Config.ARGB_8888).apply {
                            val paint = Paint().apply { color = Color.rgb(250, 250, 245) }
                            Canvas(this).drawRect(0f, 0f, 240f, 320f, paint)
                            paint.color = Color.rgb(40, 40, 40)
                            for (row in 0 until 9) {
                                val y = 20f + row * 30f
                                Canvas(this).drawRect(18f, y, 130f, y + 6f, paint)
                                Canvas(this).drawRect(150f, y, 220f, y + 6f, paint)
                            }
                        },
                        onCutChange = {},
                        onConfirm = {},
                        onDismiss = {},
                    )
                }
            }
        }
        rule.waitForIdle()
        val out = File("/downloads/shots/" + name)
        out.parentFile?.mkdirs()
        rule.onNode(isDialog()).captureRoboImage(out.absolutePath)
        println("wrote " + out.absolutePath)
    }
}
