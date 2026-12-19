package com.bscan.app.feature.update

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
}
