package com.bscan.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bscan.app.core.data.db.PageSearchRow
import com.bscan.app.core.ui.theme.BscanTheme
import com.bscan.app.feature.projects.SearchHitRow
import com.bscan.app.feature.projects.snippetAround
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class SearchRowTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun theSnippetShowsTheWordHeSearchedFor() {
        val text = "سؤال ٢٦: المحاضرة الأولى في الكيمياء العضوية، ثم تمارين على الذرات. " + "وتمارين أخرى على الروابط التساهمية والأيونية في الفصل الثاني. ".repeat(4)
        val snippet = snippetAround(text, "محاضرة")
        assertTrue("the snippet must contain what he typed: $snippet", snippet.contains("المحاضرة"))
        assertTrue("and not the whole page", snippet.length < text.length)
    }

    @Test
    fun aPageWithNoTextGivesAnEmptySnippet() {
        assertEquals("", snippetAround("", "anything"))
    }

    @Test
    fun theRowsAreReadable() {
        rule.setContent {
            BscanTheme {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SearchHitRow(
                        PageSearchRow("p1", "proj1", "كيمياء عضوية", "صفحة ٣", 2,
                            "سؤال ٢٦: المحاضرة الأولى في الكيمياء العضوية، ثم تمارين على الذرات"),
                        onClick = {},
                    )
                    SearchHitRow(
                        PageSearchRow("p2", "proj2", "Chemistry chapter 2", "Page 4", 3,
                            "Methane reacts with chlorine through a series of substitution reactions."),
                        onClick = {},
                    )
                    SearchHitRow(PageSearchRow("p3", "proj2", "Chemistry chapter 2", "Page 9", 8, null), onClick = {})
                }
            }
        }
        rule.onRoot().captureRoboImage("/downloads/shots/search-results.png")
    }
}
