package com.scanfi.app.export

/**
 * Reads a TrueType font's character map: Unicode code point to glyph id. That mapping is what lets the
 * searchable PDF write real glyphs for Arabic and tell a reader which character each glyph stands for.
 *
 * Only what the PDF layer needs: the cmap subtables a modern font uses (format 4 for the basic plane and
 * format 12 for the rest). Anything unreadable returns an empty map rather than guessing.
 */
object TrueTypeCmap {

    fun glyphIds(font: ByteArray): Map<Int, Int> {
        val cmapOffset = tableOffset(font, "cmap") ?: return emptyMap()
        val count = u16(font, cmapOffset + 2)
        var best4 = -1
        var best12 = -1
        for (i in 0 until count) {
            val rec = cmapOffset + 4 + i * 8
            val platform = u16(font, rec)
            val encoding = u16(font, rec + 2)
            val offset = cmapOffset + i32(font, rec + 4)
            val unicode = platform == 0 || (platform == 3 && (encoding == 1 || encoding == 10))
            if (!unicode) continue
            when (u16(font, offset)) {
                4 -> if (best4 < 0) best4 = offset
                12 -> if (best12 < 0) best12 = offset
            }
        }
        val out = HashMap<Int, Int>(4096)
        if (best12 >= 0) readFormat12(font, best12, out)
        if (best4 >= 0) readFormat4(font, best4, out)
        return out
    }

    private fun readFormat4(font: ByteArray, off: Int, out: MutableMap<Int, Int>) {
        val segX2 = u16(font, off + 6)
        val seg = segX2 / 2
        val endBase = off + 14
        val startBase = endBase + segX2 + 2
        val deltaBase = startBase + segX2
        val rangeBase = deltaBase + segX2
        for (s in 0 until seg) {
            val end = u16(font, endBase + s * 2)
            val start = u16(font, startBase + s * 2)
            if (start > end || start == 0xFFFF) continue
            val delta = u16(font, deltaBase + s * 2)
            val rangeOffset = u16(font, rangeBase + s * 2)
            for (cp in start..end) {
                if (out.containsKey(cp)) continue
                val gid = if (rangeOffset == 0) {
                    (cp + delta) and 0xFFFF
                } else {
                    val addr = rangeBase + s * 2 + rangeOffset + (cp - start) * 2
                    if (addr + 1 >= font.size) continue
                    val g = u16(font, addr)
                    if (g == 0) 0 else (g + delta) and 0xFFFF
                }
                if (gid != 0) out[cp] = gid
            }
        }
    }

    private fun readFormat12(font: ByteArray, off: Int, out: MutableMap<Int, Int>) {
        val groups = i32(font, off + 12)
        for (g in 0 until groups) {
            val rec = off + 16 + g * 12
            if (rec + 12 > font.size) return
            val start = i32(font, rec)
            val end = i32(font, rec + 4)
            val startGid = i32(font, rec + 8)
            if (end < start || end - start > 0x10FFFF) continue
            for (cp in start..end) {
                if (!out.containsKey(cp)) out[cp] = startGid + (cp - start)
            }
        }
    }

    private fun tableOffset(font: ByteArray, tag: String): Int? {
        if (font.size < 12) return null
        val numTables = u16(font, 4)
        for (i in 0 until numTables) {
            val rec = 12 + i * 16
            if (rec + 16 > font.size) return null
            val name = String(font, rec, 4, Charsets.ISO_8859_1)
            if (name == tag) return i32(font, rec + 8)
        }
        return null
    }

    private fun u16(b: ByteArray, at: Int): Int {
        if (at < 0 || at + 2 > b.size) return 0
        return ((b[at].toInt() and 0xFF) shl 8) or (b[at + 1].toInt() and 0xFF)
    }

    private fun i32(b: ByteArray, at: Int): Int {
        if (at < 0 || at + 4 > b.size) return 0
        return ((b[at].toInt() and 0xFF) shl 24) or ((b[at + 1].toInt() and 0xFF) shl 16) or
            ((b[at + 2].toInt() and 0xFF) shl 8) or (b[at + 3].toInt() and 0xFF)
    }
}
