package com.scanfi.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.scanfi.app.core.model.ScanProject
import com.scanfi.app.core.ui.theme.ScanFiTheme
import com.scanfi.app.feature.home.HomeLibrary
import com.scanfi.app.feature.flow.CameraStep
import com.scanfi.app.feature.flow.CornersStep
import com.scanfi.app.feature.flow.PageStep
import com.scanfi.app.feature.home.ThumbPlaceholder
import com.scanfi.app.processing.Quad
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders the rebuilt screens so they can be looked at before anything is published. Not a golden-image test:
 * it writes PNGs for a human to judge.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ScanFiScreensRenderTest {

    @get:Rule
    val rule = createComposeRule()

    private fun project(id: String, name: String, pages: Int, at: Long, cover: String? = null) = ScanProject(
        id = id,
        name = name,
        createdAtEpochMs = at,
        updatedAtEpochMs = at,
        pageCount = pages,
        coverThumbnailPath = cover,
    )

    /** Writes a stand-in page picture to disk so the library rows are shown the way the app shows them. */
    private fun coverFile(name: String): String {
        val file = java.io.File(System.getProperty("java.io.tmpdir"), name)
        java.io.FileOutputStream(file).use { out ->
            pageBitmap().compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        return file.absolutePath
    }

    /** What the real row does with a stored thumbnail: decode the file and crop it into the card. */
    @Composable
    private fun realThumb(project: ScanProject, modifier: Modifier) {
        val path = project.coverThumbnailPath
        if (path == null) {
            ThumbPlaceholder(modifier)
        } else {
            val bmp = androidx.compose.runtime.remember(path) {
                android.graphics.BitmapFactory.decodeFile(path)?.asImageBitmap()
            }
            if (bmp == null) ThumbPlaceholder(modifier)
            else Image(bitmap = bmp, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier)
        }
    }

    @Test
    fun `home is a library`() {
        val now = System.currentTimeMillis()
        val cover = coverFile("scanfi-cover.png")
        val projects = listOf(
            project("1", "تدريبات الصحة", 4, now, cover),
            project("2", "النصوص المتحرية", 12, now - 86_400_000L, cover),
            project("3", "Chemistry notes", 3, now - 3 * 86_400_000L, cover),
            project("4", "إيصالات ديسمبر", 9, now - 9 * 86_400_000L, cover),
        )
        rule.setContent {
            ScanFiTheme {
                HomeLibrary(
                    projects = projects,
                    onOpen = {},
                    onScan = {},
                    onImport = {},
                    onSettings = {},
                    thumbnail = { p, m -> realThumb(p, m) },
                )
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("/downloads/scanfi-home.png")
    }


    /** A stand-in for a photographed page: a beige sheet with dark lines of print on it. */
    private fun pageBitmap(): Bitmap {
        val bmp = Bitmap.createBitmap(900, 1200, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(AndroidColor.rgb(58, 54, 48))
        val sheet = Paint().apply { color = AndroidColor.rgb(247, 243, 234) }
        c.drawRect(40f, 30f, 860f, 1170f, sheet)
        val ink = Paint().apply { color = AndroidColor.rgb(40, 36, 30); strokeWidth = 6f }
        for (y in 120 until 1100 step 46) c.drawLine(100f, y.toFloat(), 800f, y.toFloat(), ink)
        return bmp
    }

    private val pageQuad = Quad(floatArrayOf(0.08f, 0.06f, 0.94f, 0.09f, 0.92f, 0.95f, 0.06f, 0.92f))

    @Test
    fun `step one is the shot`() {
        val image = pageBitmap().asImageBitmap()
        rule.setContent {
            ScanFiTheme {
                CameraStep(
                    corners = pageQuad,
                    reason = "Too dark. Tap to light",
                    onReasonTap = {},
                    onShutter = {},
                    onClose = {},
                    onLibrary = {},
                ) {
                    Image(
                        bitmap = image,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("/downloads/scanfi-step1-camera.png")
    }

    @Test
    fun `step two is the corners`() {
        val image = pageBitmap().asImageBitmap()
        rule.setContent {
            ScanFiTheme {
                CornersStep(
                    image = image,
                    corners = pageQuad,
                    onCornersChange = {},
                    onNext = {},
                    onBack = {},
                )
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("/downloads/scanfi-step2-corners.png")
    }

    @Test
    fun `step three is the page`() {
        val text = """
            تدريبات الصحة
            المحاضرة ٢

            شتّان ما بين الحافظ للسِّرّ ومَن يجعله حديث المجالس.
            حدد نوع الكلمة التي تحتها خط في العبارة السابقة.
            اسم فعل مضارع بمعنى يفترق. اسم فعل ماض بمعنى افترق.
            اسم فعل أمر بمعنى افترق. اسم فعل ماضٍ بمعنى أسرع.

            قال الشاعر في والده: هيهات أن يأتي الزمان بمثله
            إنّ الزمان بمثله لتخييل
        """.trimIndent()
        rule.setContent {
            ScanFiTheme {
                PageStep(
                    pageNumber = 1,
                    pageCount = 4,
                    text = text,
                    confidence = 89,
                    onCopy = {},
                    onAgain = {},
                    onDone = {},
                    onBack = {},
                )
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("/downloads/scanfi-step3-page.png")
    }

    @Test
    fun `home with nothing in it yet`() {
        rule.setContent {
            ScanFiTheme {
                HomeLibrary(
                    projects = emptyList(),
                    onOpen = {},
                    onScan = {},
                    onImport = {},
                    onSettings = {},
                    thumbnail = { _, m -> ThumbPlaceholder(m) },
                )
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("/downloads/scanfi-home-empty.png")
    }
}
