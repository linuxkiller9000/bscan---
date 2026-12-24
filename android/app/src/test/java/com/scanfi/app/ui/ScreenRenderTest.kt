package com.scanfi.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.unit.dp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.scanfi.app.core.model.DocumentStyle
import com.scanfi.app.core.model.ScanPage
import com.scanfi.app.feature.export.SearchablePdfRow
import com.scanfi.app.feature.editor.EditorTopBarActions
import com.scanfi.app.feature.editor.SplitConfirmText
import com.scanfi.app.feature.ocr.EditLineDialog
import com.scanfi.app.feature.ocr.EditablePageText
import com.scanfi.app.feature.ocr.SameLayoutPage
import com.scanfi.app.ocr.OcrLine
import com.scanfi.app.core.ui.theme.BscanTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Renders real screens on the JVM so the layout can be looked at without a phone. Not a golden-image test:
 * it writes PNGs for a human to inspect.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreenRenderTest {

    @get:Rule
    val rule = createComposeRule()

    private val page = ScanPage(
        id = "p1",
        projectId = "proj",
        pageOrder = 0,
        displayName = "Page 1",
        originalFilePath = "/nonexistent.jpg",
        thumbnailFilePath = null,
        widthPx = 960,
        heightPx = 1280,
        fileSizeBytes = 0,
        mimeType = "image/jpeg",
        createdAtEpochMs = 0,
        ocrText = "Chapter 5\nOrganic Chemistry\nBy Saber Hakeem\nPART 2",
        ocrLines = listOf(
            OcrLine("Chapter 5", 0.12f, 0.10f, 0.45f, 0.135f, 0),
            OcrLine("Organic Chemistry", 0.12f, 0.16f, 0.80f, 0.20f, 0),
            OcrLine("By Saber Hakeem", 0.12f, 0.24f, 0.55f, 0.275f, 0),
            OcrLine("PART 2", 0.12f, 0.33f, 0.30f, 0.36f, 0),
            OcrLine("CHEMISTRY", 0.86f, 0.08f, 0.93f, 0.42f, 90),
            OcrLine("المحاضرة الأولى", 0.12f, 0.45f, 0.75f, 0.49f, 0),
            OcrLine("٣ - عدد النواتج", 0.12f, 0.55f, 0.60f, 0.59f, 0),
            OcrLine("this line is deliberately far too long for its box to see what happens", 0.12f, 0.70f, 0.35f, 0.73f, 0),
            // Starts with a Latin letter but is mostly Arabic: first-strong-character would lay it out LTR.
            OcrLine("A) حدد الفكرة التي يجقق مدلول العبارة السابقة", 0.12f, 0.80f, 0.92f, 0.84f, 0),
            OcrLine("5) عدد النواتج الممكنة", 0.12f, 0.88f, 0.75f, 0.92f, 0),
        ),
    )

    /** Somewhere writable: the local shots folder when it exists (this box), a temp dir on CI. */
    private fun shotsDir(): File {
        val preferred = File("/downloads/shots")
        return if (preferred.parentFile?.canWrite() == true) preferred.apply { mkdirs() }
        else File(System.getProperty("java.io.tmpdir"), "bscan-shots").apply { mkdirs() }
    }

    private fun shot(name: String) {
        val dir = shotsDir()
        rule.onRoot().captureRoboImage(dir.resolve("$name.png").absolutePath)
        println("wrote " + dir.resolve("$name.png").absolutePath)
    }

    /**
     * Disabled: with an AlertDialog on screen, Compose never reports idle under Robolectric (it hung for 60 s
     * even when the dialog was rendered on its own, with no click involved), so the shot cannot be captured
     * this way. Not an app bug as far as this shows, but the dialog has still not been seen.
     */
    @org.junit.Ignore("AlertDialog never idles under Robolectric; needs another capture route")
    @Test
    fun editLineDialogRendersOnItsOwn() {
        rule.setContent {
            BscanTheme {
                Surface(Modifier.fillMaxSize()) {
                    EditLineDialog(text = "Organic Chemistry", onSave = {}, onDismiss = {})
                }
            }
        }
        rule.waitForIdle()
        shot("edit-line-dialog")
    }

    /** A project card that has pages nobody read: the line has to be visible and legible, not just present. */
    @Test
    fun aProjectWithUnreadPagesSaysSo() {
        val unread = com.scanfi.app.core.model.ScanPage(
            id = "u1", projectId = "p", pageOrder = 0, displayName = "Page 1",
            originalFilePath = "/tmp/u1.jpg", thumbnailFilePath = null,
            widthPx = 100, heightPx = 140, fileSizeBytes = 1, mimeType = "image/jpeg", createdAtEpochMs = 0,
        )
        val read = unread.copy(id = "u2", pageOrder = 1, displayName = "Page 2", ocrText = "المحاضرة الأولى")
        val project = com.scanfi.app.core.model.ScanProject(
            id = "p", name = "كيمياء عضوية", createdAtEpochMs = 0, updatedAtEpochMs = 0,
            // A real cover, so this shot exercises the image loader instead of an empty placeholder.
            pageCount = 2, coverThumbnailPath = "/downloads/image-4bcf5c6f.jpg", pages = listOf(unread, read),
        )
        rule.setContent {
            BscanTheme {
                Surface(Modifier.fillMaxSize()) {
                    com.scanfi.app.core.ui.components.ProjectListItemCard(
                        project = project,
                        bitmapLoader = com.scanfi.app.core.data.storage.SampledBitmapLoader(),
                        onClick = {},
                        onReadUnreadClick = {},
                    )
                }
            }
        }
        rule.waitForIdle()
        // The cover sits at 12dp padding inside the card, 52x66 dp.
        RenderShot.captureWithContent(rule, shotsDir().resolve("project-card-unread.png"), boxDp = intArrayOf(12, 12, 52, 66))
    }

    /**
     * The editor toolbar on a 360dp phone, which is the narrow case that broke on his Realme: the page arrows used
     * to live in the actions row and squeezed the title into a vertical sliver ("Edi / t / od"). The title has to
     * be readable in one piece here.
     */
    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h720dp-xxhdpi")
    fun editorToolbarFitsOnANarrowPhone() {
        rule.setContent {
            BscanTheme {
                Surface(Modifier.fillMaxSize()) {
                    com.scanfi.app.feature.editor.EditorTopBar(
                        canUndo = true,
                        canUndoSplit = false,
                        canAct = true,
                        onBack = {},
                        onUndo = {},
                        onUndoSplit = {},
                        onSplit = {},
                        onApply = {},
                    )
                }
            }
        }
        rule.waitForIdle()
        shot("editor-toolbar-360dp")
        // The title must still be there in one line, not wrapped into a column of letters.
        rule.onNodeWithText("Edit page").assertIsDisplayed()
    }

    /**
     * Same layout with a line far longer than its box, on a narrow phone: the text may not run off the sheet.
     * The shot is inspected by eye; the clamp itself is unit-tested on `SameLayout.lineWidthLimit`.
     */
    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h720dp-xxhdpi")
    fun sameLayoutClipsALongLineInsideTheSheet() {
        val long = com.scanfi.app.core.model.ScanPage(
            id = "long", projectId = "p", pageOrder = 0, displayName = "Page 1",
            originalFilePath = "/tmp/long.jpg", thumbnailFilePath = null,
            widthPx = 1000, heightPx = 1414, fileSizeBytes = 1, mimeType = "image/jpeg", createdAtEpochMs = 0,
            ocrText = "x",
            ocrLines = listOf(
                OcrLine(
                    "Which of the following describes the compounds (X) and (Y) presented in the table?( ) is unstable, ( ) undergoes",
                    0.05f, 0.20f, 0.55f, 0.23f, 0,
                ),
            ),
        )
        rule.setContent {
            BscanTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(modifier = Modifier.padding(8.dp)) {
                        com.scanfi.app.feature.ocr.SameLayoutPage(
                            page = long,
                            style = com.scanfi.app.core.model.DocumentStyle(),
                            onEditLine = { _, _ -> },
                            onAddLine = {},
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
        shot("same-layout-long-line-360dp")
    }

    /** The support block: the copy button has to be on screen with its explanation, not just in the code. */
    @Test
    fun diagnosticsSectionRenders() {
        rule.setContent {
            BscanTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        com.scanfi.app.feature.settings.DiagnosticsSection(
                            copied = false,
                            copiedMessage = "Copied. Paste it into the chat.",
                            onCopy = {},
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
        shot("diagnostics-section")
    }

    /** The same block in Arabic: the explanation is long, so it has to wrap instead of being cut off. */
    @Test
    @Config(sdk = [34], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
    fun diagnosticsSectionRendersInArabic() {
        rule.setContent {
            BscanTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        com.scanfi.app.feature.settings.DiagnosticsSection(
                            copied = true,
                            copiedMessage = "تم النسخ. الصقه في المحادثة.",
                            onCopy = {},
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
        shot("diagnostics-section-ar")
    }

    /** The crash banner with the copy action next to dismiss: both words have to fit on one line. */
    @Test
    fun crashBannerWithCopyRenders() {
        rule.setContent {
            BscanTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        com.scanfi.app.core.ui.components.BscanErrorBanner(
                            message = "The app stopped last time: java.lang.IllegalStateException: no page",
                            onDismiss = {},
                            onCopy = {},
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
        shot("crash-banner-copy")
    }

    @Test
    fun flowTextPageRenders() {
        rule.setContent {
            BscanTheme {
                Surface(Modifier.fillMaxSize()) {
                    EditablePageText(
                        pageId = page.id,
                        text = page.ocrText.orEmpty(),
                        resetTick = 0,
                        style = DocumentStyle(layoutMode = com.scanfi.app.core.model.TextLayoutMode.FLOW),
                        onEdit = {},
                    )
                }
            }
        }
        rule.waitForIdle()
        shot("flow-text")
    }

    @Test
    fun editorActionsRender() {
        rule.setContent {
            BscanTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column {
                        EditorTopBarActions(canUndo = true, canUndoSplit = false, canAct = true, onUndo = {}, onUndoSplit = {}, onSplit = {}, onApply = {})
                        HorizontalDivider()
                        // The dialog body, drawn outside a Dialog window: the documented workaround, because
                        // the real AlertDialog never reports idle under Robolectric.
                        SplitConfirmText()
                    }
                }
            }
        }
        rule.waitForIdle()
        shot("editor-actions")
    }

    @Test
    fun exportSearchableSwitchRenders() {
        rule.setContent {
            BscanTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        SearchablePdfRow(checked = true, enabled = true, onChange = {})
                    }
                }
            }
        }
        rule.waitForIdle()
        shot("export-searchable")
    }

    @Test
    fun sameLayoutPageRenders() {
        rule.setContent {
            BscanTheme {
                Surface(Modifier.fillMaxSize()) {
                    SameLayoutPage(page = page, style = DocumentStyle(), onEditLine = { _, _ -> }, onAddLine = {})
                }
            }
        }
        rule.waitForIdle()
        shot("same-layout")
    }
}
