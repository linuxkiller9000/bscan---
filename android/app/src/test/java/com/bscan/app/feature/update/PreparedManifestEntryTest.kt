package com.bscan.app.feature.update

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
  "sha256": "7dabadf89f96ed0fa4cad7b0d2e2f4479fecd2a212b19d8c33118b4662d6a335",
  "patchFromVersionCode": 64,
  "patchFromSha256": "f056aaad010e0548679f2d0055beae6f46711469265cf7eca952eabd02b04e17",
  "patchUrl": "https://github.com/linuxkiller9000/bscan---/releases/download/v0.6.5/BScan-v0.6.4-to-v0.6.5.patch",
  "patchBytes": 8337397,
  "patchSha256": "144e0642b0becb6b29d9e8eec224c58c69544dc3269dc4ef0fdde35ef1d62289",
  "patches": [
    {
      "fromVersionCode": 64,
      "fromSha256": "f056aaad010e0548679f2d0055beae6f46711469265cf7eca952eabd02b04e17",
      "url": "https://github.com/linuxkiller9000/bscan---/releases/download/v0.6.5/BScan-v0.6.4-to-v0.6.5.patch",
      "bytes": 8337397,
      "sha256": "144e0642b0becb6b29d9e8eec224c58c69544dc3269dc4ef0fdde35ef1d62289"
    },
    {
      "fromVersionCode": 63,
      "fromSha256": "f01781b85185e24270a3ec72fdf64a6a5df22ec3c336ead3370a08dce196674b",
      "url": "https://github.com/linuxkiller9000/bscan---/releases/download/v0.6.5/BScan-v0.6.3-to-v0.6.5.patch",
      "bytes": 8337395,
      "sha256": "accd15bf1680dde72fe0206029b46f58b8c90fbfbad56471cf6af5ff823a98ea"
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
        assertEquals("7dabadf89f96ed0fa4cad7b0d2e2f4479fecd2a212b19d8c33118b4662d6a335", m.sha256)

        val from64 = m.patchFor(64)!!
        assertEquals("f056aaad010e0548679f2d0055beae6f46711469265cf7eca952eabd02b04e17", from64.fromSha256)
        assertEquals(8337397L, from64.bytes)

        val from63 = m.patchFor(63)!!
        assertEquals("f01781b85185e24270a3ec72fdf64a6a5df22ec3c336ead3370a08dce196674b", from63.fromSha256)
        assertEquals(8337395L, from63.bytes)

        assertNull(m.patchFor(62))
        assertEquals(2, m.allPatches.size)
    }
}
