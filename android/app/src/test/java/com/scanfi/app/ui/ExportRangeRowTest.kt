package com.scanfi.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.scanfi.app.core.ui.theme.BscanTheme
import com.scanfi.app.export.PageRange
import com.scanfi.app.feature.export.PageRangeRow
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The page-range row has to be legible and show the ends and the count without crowding. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ExportRangeRowTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun theRangeRowRenders() {
        rule.setContent {
            BscanTheme {
                // On the app's own background and surface, like the export screen: a bare Column here would
                // render with the light-theme default text colour and show a contrast problem that is not there.
                androidx.compose.material3.Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.background) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        PageRangeRow(range = PageRange(12, 20), pageCount = 60, enabled = true, onChange = { _, _ -> })
                    }
                }
            }
        }
        rule.waitForIdle()
        val dir = java.io.File("/downloads/shots").apply { mkdirs() }
        rule.onRoot().captureRoboImage(dir.resolve("export-range.png").absolutePath)
        println("wrote " + dir.resolve("export-range.png").absolutePath)
    }
}
