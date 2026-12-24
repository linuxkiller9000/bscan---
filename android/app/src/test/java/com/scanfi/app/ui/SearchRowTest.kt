package com.scanfi.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.scanfi.app.core.data.db.PageSearchRow
import com.scanfi.app.core.ui.theme.BscanTheme
import com.scanfi.app.feature.projects.SearchHitRow
import com.scanfi.app.feature.projects.hasArabicLetters
import com.scanfi.app.feature.projects.headingFor
import com.scanfi.app.feature.projects.snippetAround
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
    fun theSnippetIsShownAroundWhatHeTypedNotAroundThePageTitle() {
        // The title words appear at the start; the word he searched for is far down the page.
        val text = "صفحة ٣ كيمياء عضوية\n" + "تمارين على الذرات. ".repeat(20) + "وهنا الحديث عن المحاضرة الأولى."
        val snippet = snippetAround(text, "المحاضرة")
        assertTrue("the snippet must land on the match: $snippet", snippet.contains("المحاضرة الأولى"))
        assertTrue("and it must not be the top of the page", !snippet.contains("تمارين على الذرات. تمارين على الذرات. تمارين على الذرات. تمارين على الذرات. تمارين على الذرات. تمارين على الذرات. تمارين على الذرات. تمارين على الذرات. تمارين على الذرات. تمارين على الذرات. تمارين على الذرات. تمارين على الذرات. تمارين على الذرات. تمارين على الذرات. تمارين على الذرات. تمارين على الذرات. تمارين على الذرات. تمارين على الذرات. تمارين على الذرات. "))
    }

    @Test
    fun theSnippetFindsTheWordEvenWhenThePagePrintsItWithHarakat() {
        val text = "سؤال: " + "تمارين. ".repeat(15) + "ثم شرح المُحَاضَرَة الأولى في الفصل."
        val snippet = snippetAround(text, "المحاضرة")
        assertTrue("the marks in the page must not hide the match: $snippet", snippet.contains("المُحَاضَرَة"))
    }

    @Test
    fun anArabicHeadingAsksForTheHeaviestWeightAndALatinOneDoesNot() {
        val heading = androidx.compose.ui.text.TextStyle(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
        assertEquals(
            androidx.compose.ui.text.font.FontWeight.Black,
            headingFor("كيمياء عضوية", heading).fontWeight,
        )
        assertEquals(
            androidx.compose.ui.text.font.FontWeight.Bold,
            headingFor("Chemistry chapter 2", heading).fontWeight,
        )
        assertTrue(hasArabicLetters("صفحة ٣"))
        assertTrue(!hasArabicLetters("Page 3"))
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
                        query = "المحاضرة",
                        onClick = {},
                    )
                    SearchHitRow(
                        PageSearchRow("p2", "proj2", "Chemistry chapter 2", "Page 4", 3,
                            "Methane reacts with chlorine through a series of substitution reactions."),
                        query = "chlorine",
                        onClick = {},
                    )
                    SearchHitRow(PageSearchRow("p3", "proj2", "Chemistry chapter 2", "Page 9", 8, null), query = "chlorine", onClick = {})
                }
            }
        }
        rule.onRoot().captureRoboImage("/downloads/shots/search-results.png")
    }
}
