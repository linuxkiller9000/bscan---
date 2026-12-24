package com.scanfi.app.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.scanfi.app.core.data.storage.SampledBitmapLoader
import com.scanfi.app.core.model.ScanPage
import com.scanfi.app.core.model.ScanProject
import com.scanfi.app.core.ui.components.ProjectListItemCard
import com.scanfi.app.core.ui.theme.BscanTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The unread line sits inside a card that is itself clickable. Tapping the line must open the reading screen and
 * must not also open the project, which is what a nested click that leaks would do.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ProjectCardClickTest {

    @get:Rule
    val rule = createComposeRule()

    private fun project(): ScanProject {
        val unread = ScanPage(
            id = "u1", projectId = "p", pageOrder = 0, displayName = "Page 1",
            originalFilePath = "/tmp/u1.jpg", thumbnailFilePath = null,
            widthPx = 100, heightPx = 140, fileSizeBytes = 1, mimeType = "image/jpeg", createdAtEpochMs = 0,
        )
        return ScanProject(
            id = "p", name = "Chemistry", createdAtEpochMs = 0, updatedAtEpochMs = 0,
            pageCount = 1, coverThumbnailPath = null, pages = listOf(unread),
        )
    }

    @Test
    fun tappingTheUnreadLineReadsAndDoesNotOpenTheProject() {
        val opened = ArrayList<String>()
        rule.setContent {
            BscanTheme {
                ProjectListItemCard(
                    project = project(),
                    bitmapLoader = SampledBitmapLoader(),
                    onClick = { opened += "card" },
                    onReadUnreadClick = { opened += "read" },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        rule.onNodeWithText("1 page not read yet - tap to read them").performClick()
        rule.waitForIdle()
        assertEquals(listOf("read"), opened)
    }

    @Test
    fun tappingElsewhereOnTheCardStillOpensTheProject() {
        val opened = ArrayList<String>()
        rule.setContent {
            BscanTheme {
                ProjectListItemCard(
                    project = project(),
                    bitmapLoader = SampledBitmapLoader(),
                    onClick = { opened += "card" },
                    onReadUnreadClick = { opened += "read" },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        rule.onNodeWithText("Chemistry").performClick()
        rule.waitForIdle()
        assertEquals(listOf("card"), opened)
    }
}
