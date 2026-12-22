package com.scanfi.app.feature.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateManifestTest {

    private val good = """
        {"versionCode":62,"versionName":"0.6.2",
         "apkUrl":"https://github.com/linuxkiller9000/bscan---/releases/download/v0.6.2/BScan-v0.6.2.apk",
         "apkBytes":89674169,"sha256":"${"a".repeat(64)}"}
    """.trimIndent()

    @Test
    fun `a published file is read`() {
        val m = UpdateManifest.parse(good)!!
        assertEquals(62, m.versionCode)
        assertEquals("0.6.2", m.versionName)
        assertEquals(89_674_169L, m.apkBytes)
        assertTrue(m.isNewerThan(61))
        assertFalse(m.isNewerThan(62))
        assertFalse(m.isNewerThan(99))
    }

    @Test
    fun `an insecure url is refused`() {
        assertNull(UpdateManifest.parse(good.replace("https://", "http://")))
    }

    @Test
    fun `a missing checksum is refused`() {
        assertNull(UpdateManifest.parse(good.replace("a".repeat(64), "abc")))
    }

    private val patched = good.trimEnd().removeSuffix("}") + """
        ,"patchFromVersionCode":61,
         "patchFromSha256":"${"b".repeat(64)}",
         "patchUrl":"https://github.com/linuxkiller9000/bscan---/releases/download/v0.6.2/BScan-v0.6.2.patch",
         "patchBytes":8311695,
         "patchSha256":"${"c".repeat(64)}"}
    """.trimIndent()

    @Test
    fun `a published patch is read and pins the exact installed build`() {
        val m = UpdateManifest.parse(patched)!!
        val patch = m.patchFor(61)!!
        assertEquals(61, patch.fromVersionCode)
        assertEquals("b".repeat(64), patch.fromSha256)
        assertEquals(8_311_695L, patch.bytes)
        // Only the exact base build gets the delta; anything else takes the whole APK.
        assertNull(m.patchFor(60))
        assertNull(m.patchFor(62))
        assertNull(UpdateManifest.parse(good)!!.patchFor(61))
    }

    @Test
    fun `a patch without its base checksum is refused`() {
        assertNull(UpdateManifest.parse(patched.replace("\"patchFromSha256\":\"${"b".repeat(64)}\",", "")))
        assertNull(UpdateManifest.parse(patched.replace("b".repeat(64), "abc")))
    }

    @Test
    fun `a nonsense file is refused instead of crashing`() {
        assertNull(UpdateManifest.parse("not json at all"))
        assertNull(UpdateManifest.parse("{}"))
        assertNull(UpdateManifest.parse("""{"versionCode":0,"versionName":"","apkUrl":"","apkBytes":0,"sha256":""}"""))
    }

    private val twoBases = good.trimEnd().removeSuffix("}") + """
        ,"patches":[
           {"fromVersionCode":61,"fromSha256":"${"b".repeat(64)}",
            "url":"https://github.com/linuxkiller9000/bscan---/releases/download/v0.6.2/BScan-v0.6.1-to-v0.6.2.patch",
            "bytes":8311695,"sha256":"${"c".repeat(64)}"},
           {"fromVersionCode":60,"fromSha256":"${"d".repeat(64)}",
            "url":"https://github.com/linuxkiller9000/bscan---/releases/download/v0.6.2/BScan-v0.6.0-to-v0.6.2.patch",
            "bytes":9000001,"sha256":"${"e".repeat(64)}"}
         ]}
    """.trimIndent()

    @Test
    fun `each published base gets its own patch`() {
        val m = UpdateManifest.parse(twoBases)!!
        assertEquals(2, m.allPatches.size)
        assertEquals(8_311_695L, m.patchFor(61)!!.bytes)
        assertEquals("d".repeat(64), m.patchFor(60)!!.fromSha256)
        assertEquals(9_000_001L, m.patchFor(60)!!.bytes)
        // A phone on a build with no patch still has to take the whole APK, and the app's own fields are the
        // app's own even though a patch entry carries bytes and sha256 of its own.
        assertNull(m.patchFor(59))
        assertEquals(89_674_169L, m.apkBytes)
        assertEquals("a".repeat(64), m.sha256)
        assertEquals(62, m.versionCode)
    }

    @Test
    fun `a broken entry is dropped and the rest still work`() {
        val broken = twoBases.replace("\"bytes\":9000001", "\"bytes\":0")
        val m = UpdateManifest.parse(broken)!!
        assertEquals(1, m.allPatches.size)
        assertEquals(61, m.patchFor(61)!!.fromVersionCode)
        assertNull(m.patchFor(60))
    }

    @Test
    fun `the older single-patch shape and the array agree`() {
        val single = UpdateManifest.parse(patched)!!
        assertEquals(1, single.allPatches.size)
        assertEquals(61, single.allPatches.single().fromVersionCode)
    }
}
