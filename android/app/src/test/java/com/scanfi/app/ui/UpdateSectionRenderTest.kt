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
import com.scanfi.app.core.ui.theme.BscanTheme
import com.scanfi.app.feature.update.UpdateManifest
import com.scanfi.app.feature.update.UpdateSection
import com.scanfi.app.feature.update.UpdateUiState
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The Settings update block on a 360dp phone, in the states that carry words a person has to read: an update with a
 * delta available, a download in progress, and a failure. Rendered from the real composable at the real width.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h740dp-xxhdpi")
class UpdateSectionRenderTest {

    @get:Rule
    val rule = createComposeRule()

    private val manifest = UpdateManifest(
        versionCode = 64,
        versionName = "0.6.4",
        apkUrl = "https://github.com/linuxkiller9000/bscan---/releases/download/v0.6.4/BScan-v0.6.4.apk",
        apkBytes = 89_712_345,
        sha256 = "a".repeat(64),
        patch = UpdateManifest.Patch(
            fromVersionCode = 63,
            fromSha256 = "b".repeat(64),
            url = "https://github.com/linuxkiller9000/bscan---/releases/download/v0.6.4/BScan-v0.6.4.patch",
            bytes = 8_412_345,
            sha256 = "c".repeat(64),
        ),
    )

    private fun shoot(name: String, state: UpdateUiState) {
        rule.setContent {
            BscanTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        UpdateSection(state = state, onCheck = {}, onDownload = {}, onDismiss = {})
                    }
                }
            }
        }
        rule.waitForIdle()
        val dir = File("/downloads/shots").apply { mkdirs() }
        rule.onRoot().captureRoboImage(dir.resolve(name).absolutePath)
        println("wrote " + dir.resolve(name).absolutePath)
    }

    @Test
    fun anUpdateWithADeltaShowsTheDeltaSize() {
        shoot("update-section-360dp.png", UpdateUiState(available = manifest, patchBytes = 8_412_345))
    }

    @Test
    fun aDownloadInProgressShowsProgress() {
        shoot(
            "update-section-downloading-360dp.png",
            UpdateUiState(available = manifest, patchBytes = 8_412_345, downloading = true, downloadedBytes = 3_100_000, totalBytes = 8_412_345),
        )
    }

    @Test
    fun aFailureSaysNothingWasInstalled() {
        shoot("update-section-failed-360dp.png", UpdateUiState(available = manifest, patchBytes = 8_412_345, error = "BASE_MISMATCH"))
    }
}
