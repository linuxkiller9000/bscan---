package com.scanfi.app.feature.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The builds already on his phone must still be able to read the file we are about to publish.
 *
 * 0.6.3 and 0.6.4 shipped before the manifest could carry a list of patches. Their parser is reproduced here word for
 * word from the source that built them, and this test feeds it the exact entry docs/RELEASE-0.6.5.md says will be
 * published - the same JSON as a test resource, written by tools/release-entry.py so it cannot drift.
 *
 * What it proves: the old parser still reads the file (so an update is offered at all), still finds the base it names,
 * and simply cannot see the array. That last part is the known cost, asserted here rather than assumed: a phone on the
 * other base takes the whole APK until it is on a build that understands the array.
 */
class ShippedManifestParserCompatibilityTest {

    private val entry: String by lazy {
        javaClass.classLoader!!.getResourceAsStream("prepared-update-entry.json")!!
            .bufferedReader().use { it.readText() }
    }

    /** A patch as the shipped parser builds it. */
    private data class OldPatch(
        val fromVersionCode: Int,
        val fromSha256: String,
        val url: String,
        val bytes: Long,
        val sha256: String,
    )

    private data class OldManifest(
        val versionCode: Int,
        val versionName: String,
        val apkUrl: String,
        val apkBytes: Long,
        val sha256: String,
        val patch: OldPatch?,
    ) {
        fun patchFor(installedVersionCode: Int): OldPatch? =
            patch?.takeIf { it.fromVersionCode == installedVersionCode }
    }

    /** Copied from UpdateManifest.kt at commit aea0323, which built 0.6.4. Do not tidy it: it is the shipped code. */
    private fun shippedParse(json: String): OldManifest? {
        fun field(name: String): String? {
            val pattern = "\"" + name + "\"\\s*:\\s*\"([^\"]*)\""
            return Regex(pattern).find(json)?.groupValues?.get(1)
        }

        fun number(name: String): Long? {
            val pattern = "\"" + name + "\"\\s*:\\s*(-?\\d+)"
            return Regex(pattern).find(json)?.groupValues?.get(1)?.toLongOrNull()
        }

        val versionCode = number("versionCode") ?: return null
        val versionName = field("versionName") ?: return null
        val apkUrl = field("apkUrl") ?: return null
        val apkBytes = number("apkBytes") ?: return null
        val sha256 = field("sha256") ?: return null
        val patchFrom = number("patchFromVersionCode")
        val patchFromSha = field("patchFromSha256")
        val patchUrl = field("patchUrl")
        val patchBytes = number("patchBytes")
        val patchSha = field("patchSha256")
        val fields = listOf(patchFrom, patchFromSha, patchUrl, patchBytes, patchSha)
        val present = fields.count { it != null }
        val patch = when {
            present == 0 -> null
            present == fields.size -> {
                if (patchFrom!! <= 0 || !patchUrl!!.startsWith("https://")) return null
                if (patchBytes!! <= 0 || patchSha!!.length != 64) return null
                if (patchFromSha!!.length != 64) return null
                OldPatch(patchFrom.toInt(), patchFromSha.lowercase(), patchUrl, patchBytes, patchSha.lowercase())
            }
            else -> return null
        }
        if (versionCode <= 0 || versionCode > Int.MAX_VALUE) return null
        if (versionName.isBlank()) return null
        if (!apkUrl.startsWith("https://")) return null
        if (apkBytes <= 0) return null
        if (sha256.length != 64) return null
        return OldManifest(versionCode.toInt(), versionName, apkUrl, apkBytes, sha256.lowercase(), patch)
    }

    @Test
    fun theShippedParserStillReadsTheEntryWeAreAboutToPublish() {
        val old = shippedParse(entry)
        assertNotNull("a phone on 0.6.3 or 0.6.4 would be told there is no update at all", old)
        assertEquals(65, old!!.versionCode)
        assertEquals("0.6.5", old.versionName)
        assertEquals(89_735_109L, old.apkBytes)
        assertEquals("a50bef3061e7e487a518fc9b70f3768d601d06fee41d1e990385eda837c3ef9b", old.sha256)

        val patch = old.patchFor(64)
        assertNotNull("the base the entry names must find its patch", patch)
        assertEquals("f056aaad010e0548679f2d0055beae6f46711469265cf7eca952eabd02b04e17", patch!!.fromSha256)
        assertEquals(8_338_870L, patch.bytes)

        // The known cost, asserted so nobody mistakes it for a bug later: the old parser cannot see the array, so the
        // other base gets the whole APK until that phone is running a build that understands the array.
        assertNull(old.patchFor(63))
    }

    @Test
    fun theAppItselfServesBothBasesFromTheSameFile() {
        val manifest = UpdateManifest.parse(entry)!!
        assertEquals(8_338_870L, manifest.patchFor(64)!!.bytes)
        assertEquals(8_338_868L, manifest.patchFor(63)!!.bytes)
    }
}
