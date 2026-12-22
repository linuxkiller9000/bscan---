package com.scanfi.app.core.data

import com.scanfi.app.core.data.search.SearchText
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchTextTest {

    @Test
    fun arabicDiacriticsAreIgnoredSoTheWordStillMatches() {
        assertEquals("محاضرة", SearchText.normalize("مُحَاضَرَة"))
        assertEquals("الدرس الأول", SearchText.normalize("الدَّرْس الأوَّل"))
    }

    @Test
    fun theTatweelIsIgnored() {
        assertEquals("محاضرة", SearchText.normalize("محاـضرة"))
    }

    @Test
    fun sqlWildcardsInWhatHeTypesAreNotWildcards() {
        // Without escaping, "100%" would match every page in the library.
        assertEquals("100\\%", SearchText.normalize("100%"))
        assertEquals("a\\_b", SearchText.normalize("a_b"))
        assertEquals("c\\\\d", SearchText.normalize("c\\d"))
    }

    @Test
    fun runsOfSpacesCollapse() {
        assertEquals("the page", SearchText.normalize("  the   page  "))
    }
}
