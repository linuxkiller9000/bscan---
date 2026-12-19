package com.bscan.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.isDialog
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bscan.app.core.ui.theme.BscanTheme
import com.bscan.app.feature.editor.SplitDialog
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
                    SplitDialog(cutAt = 0.78f, onCutChange = {}, onConfirm = {}, onDismiss = {})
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
}
