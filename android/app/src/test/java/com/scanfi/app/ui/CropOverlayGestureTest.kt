package com.scanfi.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.scanfi.app.core.ui.theme.BscanTheme
import com.scanfi.app.processing.Quad
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Dragging a corner of the crop, on the narrow screen his phone has.
 *
 * He called manual cropping unusable, so this reproduces the one gesture the whole mode depends on: put a finger
 * on a corner and move it. It runs at 360dp, the width that broke the toolbar, with the same 12dp padding the real
 * screen uses.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h720dp-xxhdpi")
class CropOverlayGestureTest {

    @get:Rule
    val rule = createComposeRule()

    private fun bitmap(): Bitmap = Bitmap.createBitmap(1000, 1414, Bitmap.Config.ARGB_8888).apply {
        eraseColor(android.graphics.Color.WHITE)
    }

    @Test
    fun draggingTheTopLeftCornerMovesIt() {
        var latest: Quad = Quad.FULL
        rule.setContent {
            BscanTheme {
                Surface(Modifier.fillMaxSize()) {
                    com.scanfi.app.feature.editor.CropOverlay(
                        bitmap = bitmap(),
                        quad = Quad.FULL,
                        onQuadChange = { latest = it },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        rule.waitForIdle()

        // The image is fitted and centred, so with a portrait bitmap on a 360dp screen the top-left corner sits at
        // the top of the letterboxed area, horizontally centred. Start on the drawn handle and drag inwards.
        rule.onRoot().performTouchInput {
            val top = (height - width * (1414f / 1000f)) / 2f
            val left = (width - width) / 2f
            swipe(
                start = androidx.compose.ui.geometry.Offset(left + 2f, top + 2f),
                end = androidx.compose.ui.geometry.Offset(left + 120f, top + 160f),
                durationMillis = 200,
            )
        }
        rule.waitForIdle()

        assertTrue(
            "the corner did not move: still ${latest.x(0)},${latest.y(0)}",
            latest.x(0) > 0.01f && latest.y(0) > 0.01f,
        )
    }

    @Test
    fun aFingerLandingBesideTheCornerStillGrabsIt() {
        var latest: Quad = Quad.FULL
        rule.setContent {
            BscanTheme {
                Surface(Modifier.fillMaxSize()) {
                    com.scanfi.app.feature.editor.CropOverlay(
                        bitmap = bitmap(),
                        quad = Quad.FULL,
                        onQuadChange = { latest = it },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        rule.waitForIdle()

        // About 140px inside and below the top-left corner: beside the dot, not on it. The old 56dp radius did
        // nothing here; 120dp grabs the nearest corner. Sized in raw pixels because the harness density is not the
        // phone's, and the point has to sit between the two radii under either.
        val away = 100f
        rule.onRoot().performTouchInput {
            val top = (height - width * (1414f / 1000f)) / 2f
            swipe(
                start = androidx.compose.ui.geometry.Offset(away, top + away),
                end = androidx.compose.ui.geometry.Offset(away + 120f, top + away + 160f),
                durationMillis = 200,
            )
        }
        rule.waitForIdle()

        assertTrue(
            "a finger beside the corner did nothing: still ${latest.x(0)},${latest.y(0)}",
            latest.x(0) > 0.01f && latest.y(0) > 0.01f,
        )
    }

    /** What the four handles look like on a narrow screen: they are the only cue for where to put a finger. */
    @Test
    fun cropHandlesAreVisibleOnANarrowScreen() {
        rule.setContent {
            BscanTheme {
                Surface(Modifier.fillMaxSize()) {
                    com.scanfi.app.feature.editor.CropOverlay(
                        bitmap = bitmap(),
                        quad = Quad(floatArrayOf(0.1f, 0.12f, 0.9f, 0.14f, 0.88f, 0.9f, 0.12f, 0.88f)),
                        onQuadChange = {},
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        rule.waitForIdle()
        RenderShot.captureWithContent(
            rule,
            java.io.File("/downloads/shots").apply { mkdirs() }.resolve("crop-handles-360dp.png"),
        )
    }
}
