package com.scanfi.app.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The Arabic text layer needs real glyph ids, so the font's own character map has to be read correctly.
 * Runs against the font that ships in the APK.
 */
class TrueTypeCmapTest {

    private val font: ByteArray by lazy { File("src/main/assets/fonts/NotoNaskhArabic-Regular.ttf").readBytes() }

    @Test
    fun arabicLettersHaveGlyphs() {
        val map = TrueTypeCmap.glyphIds(font)
        assertTrue("the font must cover Arabic", map.size > 200)
        // Alef, lam, meem, hah: the letters of the alphabet the recogniser reads.
        for (cp in intArrayOf(0x0627, 0x0644, 0x0645, 0x062D)) {
            val gid = map[cp]
            assertTrue("U+%04X must have a glyph".format(cp), gid != null && gid > 0)
        }
    }

    @Test
    fun arabicDigitsAndPunctuationAreCovered() {
        val map = TrueTypeCmap.glyphIds(font)
        // Arabic-Indic digits and the Arabic comma: both appear in his worksheets.
        for (cp in intArrayOf(0x0660, 0x0665, 0x060C)) {
            assertTrue("U+%04X must have a glyph".format(cp), (map[cp] ?: 0) > 0)
        }
        // This font is Arabic-only, which is why a Latin line keeps using the built-in font.
        assertEquals("no Latin letters in an Arabic-only font", null, map[0x0041])
    }

    @Test
    fun differentCharactersGetDifferentGlyphs() {
        val map = TrueTypeCmap.glyphIds(font)
        val alef = map[0x0627]!!
        val lam = map[0x0644]!!
        assertTrue("two letters must not share one glyph", alef != lam)
        assertEquals(alef, map[0x0627])
    }

    @Test
    fun aBrokenFontDoesNotCrashTheExport() {
        assertTrue(TrueTypeCmap.glyphIds(ByteArray(10)).isEmpty())
        assertTrue(TrueTypeCmap.glyphIds(ByteArray(0)).isEmpty())
    }
}
