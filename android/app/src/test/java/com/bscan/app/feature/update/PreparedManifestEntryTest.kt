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
  "apkBytes": 89735025,
  "sha256": "a466cfc5cd858903eccc397d09cafc1b7fa391b0e5e9d368e8ec5b7028235a12",
  "patchFromVersionCode": 64,
  "patchFromSha256": "f056aaad010e0548679f2d0055beae6f46711469265cf7eca952eabd02b04e17",
  "patchUrl": "https://github.com/linuxkiller9000/bscan---/releases/download/v0.6.5/BScan-v0.6.4-to-v0.6.5.patch",
  "patchBytes": 8336695,
  "patchSha256": "5e74a7ecc237eefb9993f94cd259bde4b561208628df36c3e0593eb986ea15cc",
  "patches": [
    {"fromVersionCode": 64, "fromSha256": "f056aaad010e0548679f2d0055beae6f46711469265cf7eca952eabd02b04e17",
     "url": "https://github.com/linuxkiller9000/bscan---/releases/download/v0.6.5/BScan-v0.6.4-to-v0.6.5.patch",
     "bytes": 8336695, "sha256": "5e74a7ecc237eefb9993f94cd259bde4b561208628df36c3e0593eb986ea15cc"},
    {"fromVersionCode": 63, "fromSha256": "f01781b85185e24270a3ec72fdf64a6a5df22ec3c336ead3370a08dce196674b",
     "url": "https://github.com/linuxkiller9000/bscan---/releases/download/v0.6.5/BScan-v0.6.3-to-v0.6.5.patch",
     "bytes": 8336693, "sha256": "22f99346366bff99178d6dbb72490bfd45a89e77edf7e38593b928ae8115debc"}
  ]
}
    """.trimIndent()

    @Test
    fun `the prepared 0-6-5 entry serves both published bases`() {
        val m = UpdateManifest.parse(prepared)!!
        assertEquals(65, m.versionCode)
        assertEquals("0.6.5", m.versionName)
        assertEquals(89_735_025L, m.apkBytes)
        assertEquals("a466cfc5cd858903eccc397d09cafc1b7fa391b0e5e9d368e8ec5b7028235a12", m.sha256)

        val from64 = m.patchFor(64)!!
        assertEquals("f056aaad010e0548679f2d0055beae6f46711469265cf7eca952eabd02b04e17", from64.fromSha256)
        assertEquals(8_336_695L, from64.bytes)

        val from63 = m.patchFor(63)!!
        assertEquals("f01781b85185e24270a3ec72fdf64a6a5df22ec3c336ead3370a08dce196674b", from63.fromSha256)
        assertEquals(8_336_693L, from63.bytes)

        assertNull(m.patchFor(62))
        assertEquals(2, m.allPatches.size)
    }
}
