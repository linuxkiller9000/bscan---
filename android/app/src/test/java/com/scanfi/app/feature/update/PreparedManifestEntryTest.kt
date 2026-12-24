package com.scanfi.app.feature.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The exact entry docs/RELEASE-0.6.5.md says will be published. Pinned here so the file the release applies is proven
 * readable by the app's own parser before it is applied, not after: both published bases must find their patch, and a
 * phone on anything else must fall back to the whole APK.
 */
class PreparedManifestEntryTest {

    private val prepared = """
{
  "versionCode": 65,
  "versionName": "0.6.5",
  "apkUrl": "https://github.com/linuxkiller9000/bscan---/releases/download/v0.6.5/BScan-v0.6.5.apk",
  "apkBytes": 89735109,
  "sha256": "a50bef3061e7e487a518fc9b70f3768d601d06fee41d1e990385eda837c3ef9b",
  "patchFromVersionCode": 64,
  "patchFromSha256": "f056aaad010e0548679f2d0055beae6f46711469265cf7eca952eabd02b04e17",
  "patchUrl": "https://github.com/linuxkiller9000/bscan---/releases/download/v0.6.5/BScan-v0.6.4-to-v0.6.5.patch",
  "patchBytes": 8338870,
  "patchSha256": "f7e9520fc684ea1c2c6d5a67abb8a898bcffa0310b46f49639d6dd4aed7c19bb",
  "patches": [
    {
      "fromVersionCode": 64,
      "fromSha256": "f056aaad010e0548679f2d0055beae6f46711469265cf7eca952eabd02b04e17",
      "url": "https://github.com/linuxkiller9000/bscan---/releases/download/v0.6.5/BScan-v0.6.4-to-v0.6.5.patch",
      "bytes": 8338870,
      "sha256": "f7e9520fc684ea1c2c6d5a67abb8a898bcffa0310b46f49639d6dd4aed7c19bb"
    },
    {
      "fromVersionCode": 63,
      "fromSha256": "f01781b85185e24270a3ec72fdf64a6a5df22ec3c336ead3370a08dce196674b",
      "url": "https://github.com/linuxkiller9000/bscan---/releases/download/v0.6.5/BScan-v0.6.3-to-v0.6.5.patch",
      "bytes": 8338868,
      "sha256": "26bb6994bdc862a42fe80f190ac966165bcff2da38039d3f97ebf83e0c2037ea"
    }
  ]
}
    """.trimIndent()

    @Test
    fun `the prepared 0-6-5 entry serves both published bases`() {
        val m = UpdateManifest.parse(prepared)!!
        assertEquals(65, m.versionCode)
        assertEquals("0.6.5", m.versionName)
        assertEquals(89735109L, m.apkBytes)
        assertEquals("a50bef3061e7e487a518fc9b70f3768d601d06fee41d1e990385eda837c3ef9b", m.sha256)

        val from64 = m.patchFor(64)!!
        assertEquals("f056aaad010e0548679f2d0055beae6f46711469265cf7eca952eabd02b04e17", from64.fromSha256)
        assertEquals(8338870L, from64.bytes)

        val from63 = m.patchFor(63)!!
        assertEquals("f01781b85185e24270a3ec72fdf64a6a5df22ec3c336ead3370a08dce196674b", from63.fromSha256)
        assertEquals(8338868L, from63.bytes)

        assertNull(m.patchFor(62))
        assertEquals(2, m.allPatches.size)
    }
}
