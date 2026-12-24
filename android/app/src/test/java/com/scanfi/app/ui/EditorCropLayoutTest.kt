package com.scanfi.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.scanfi.app.AppContainer
import com.scanfi.app.core.ui.theme.BscanTheme
import com.scanfi.app.feature.editor.EditorMode
import com.scanfi.app.feature.editor.EditorScreen
import com.scanfi.app.feature.editor.EditorViewModel
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The real editor, in crop mode, on a 360dp phone: the page has to be big enough to drag a corner on.
 *
 * This is not a mock-up of the screen - it builds the app's own container, puts a page in the real database and
 * opens the real EditorScreen with the real view model, so the numbers in the render are the numbers he sees.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h720dp-xxhdpi")
class EditorCropLayoutTest {

    @get:Rule
    val rule = createComposeRule()

    private fun samplePhoto(): File {
        val file = File.createTempFile("bscan-page-", ".jpg")
        val bmp = Bitmap.createBitmap(900, 1250, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.rgb(238, 234, 214))
        val ink = Paint().apply { color = Color.rgb(40, 40, 44) }
        for (line in 0 until 14) {
            canvas.drawRect(80f, 120f + line * 70f, 820f, 132f + line * 70f, ink)
        }
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        return file
    }

    @Test
    fun thePageGetsMostOfTheScreenInCropMode() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val container = AppContainer(context)
        val page = runBlocking {
            val projectId = container.projectRepository.addCapturedPage(null, samplePhoto()).getOrThrow()
            val project = container.projectRepository.observeProject(projectId).firstOrNull()
            project!!.pages.first()
        }

        rule.setContent {
            BscanTheme {
                Surface(Modifier.fillMaxSize()) {
                    val vm = androidx.lifecycle.viewmodel.compose.viewModel<EditorViewModel>(
                        factory = object : androidx.lifecycle.ViewModelProvider.Factory {
                            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                                @Suppress("UNCHECKED_CAST")
                                return EditorViewModel(page.projectId, page.id, container) as T
                            }
                        },
                    )
                    vm.setMode(EditorMode.CROP)
                    EditorScreen(viewModel = vm, onBack = {}, onOpenPage = null)
                }
            }
        }
        rule.waitForIdle()
        RenderShot.captureWithContent(
            rule,
            File("/downloads/shots").apply { mkdirs() }.resolve("editor-crop-360dp.png"),
        )
    }
}
