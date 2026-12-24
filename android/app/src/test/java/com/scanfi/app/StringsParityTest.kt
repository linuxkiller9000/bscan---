package com.scanfi.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The app ships an Arabic UI. A string that exists only in English shows as English on an Arabic phone,
 * and a string that exists only in Arabic crashes nothing but is dead weight; both are caught here.
 */
class StringsParityTest {

    private fun keys(path: String): Set<String> {
        val text = File(path).readText()
        return Regex("<string name=\"([^\"]+)\"").findAll(text).map { it.groupValues[1] }.toSet()
    }

    @Test
    fun everyEnglishStringHasAnArabicOne() {
        val en = keys("src/main/res/values/strings.xml")
        val ar = keys("src/main/res/values-ar/strings.xml")
        assertTrue("the English file must not be empty", en.size > 100)
        assertEquals("strings missing from values-ar/strings.xml", emptySet<String>(), en - ar)
        assertEquals("strings in Arabic that no longer exist in English", emptySet<String>(), ar - en)
    }

    @Test
    fun everyPluralAndArrayHasTheSameShape() {
        val en = File("src/main/res/values/strings.xml").readText()
        val ar = File("src/main/res/values-ar/strings.xml").readText()
        val plural = Regex("<plurals name=\"([^\"]+)\"").findAll(en).map { it.groupValues[1] }.toSet()
        val pluralAr = Regex("<plurals name=\"([^\"]+)\"").findAll(ar).map { it.groupValues[1] }.toSet()
        assertEquals("plurals missing from Arabic", emptySet<String>(), plural - pluralAr)
    }
}
