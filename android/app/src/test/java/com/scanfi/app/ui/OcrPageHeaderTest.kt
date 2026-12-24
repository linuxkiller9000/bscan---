package com.scanfi.app.ui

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
import com.scanfi.app.core.data.storage.SampledBitmapLoader
import com.scanfi.app.core.model.ScanPage
import com.scanfi.app.core.ui.theme.BscanTheme
import com.scanfi.app.feature.ocr.PageThumb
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
        // The thumbnail box only: 16dp padding, then the 44x60 dp image.
        RenderShot.captureWithContent(rule, dir.resolve("ocr-page-thumb.png"), boxDp = intArrayOf(16, 16, 44, 60))
    }
}
