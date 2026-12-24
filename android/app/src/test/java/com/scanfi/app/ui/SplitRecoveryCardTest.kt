package com.scanfi.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.scanfi.app.core.data.repository.SplitRecovery
import com.scanfi.app.core.ui.theme.BscanTheme
import com.scanfi.app.feature.importmedia.SplitRecoveryCard
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The way back from a cut, on a 360dp phone, in both states: undoable, and blocked with the reason. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h740dp-xxhdpi")
class SplitRecoveryCardTest {

    @get:Rule
    val rule = createComposeRule()

    private fun shoot(name: String, recovery: SplitRecovery) {
        rule.setContent {
            BscanTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        SplitRecoveryCard(recovery = recovery, onUndo = {}, onCopyText = {})
                    }
                }
            }
        }
        rule.waitForIdle()
        val out = File("/downloads/shots/$name")
        out.parentFile?.mkdirs()
        rule.onRoot().captureRoboImage(out.absolutePath)
        println("wrote " + out.absolutePath)
    }

    @Test
    fun undoableShowsBothWaysBack() {
        shoot("split-recovery-undoable.png", SplitRecovery("a", "b", canUndo = true, blockedReason = null, preCutText = "text"))
    }

    @Test
    fun blockedShowsTheReasonAndOnlyTheText() {
        shoot(
            "split-recovery-blocked.png",
            SplitRecovery("a", "b", canUndo = false, blockedReason = "the right half was read or corrected", preCutText = "text"),
        )
    }
}
