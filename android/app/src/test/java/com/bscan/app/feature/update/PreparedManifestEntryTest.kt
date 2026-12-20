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
  "sha256": "6d789eda11bc5c58e7fa783d50cd824b7ca56c42a4da578dc637a79c738a16fc",
  "patchFromVersionCode": 64,
  "patchFromSha256": "f056aaad010e0548679f2d0055beae6f46711469265cf7eca952eabd02b04e17",
  "patchUrl": "https://github.com/linuxkiller9000/bscan---/releases/download/v0.6.5/BScan-v0.6.4-to-v0.6.5.patch",
  "patchBytes": 8337842,
  "patchSha256": "8d1a2e0a771e5a00d34f1b9880310ded1a21a79e2e0f281eb7948e71e808cebf",
  "patches": [
    {"fromVersionCode": 64, "fromSha256": "f056aaad010e0548679f2d0055beae6f46711469265cf7eca952eabd02b04e17",
     "url": "https://github.com/linuxkiller9000/bscan---/releases/download/v0.6.5/BScan-v0.6.4-to-v0.6.5.patch",
     "bytes": 8337842, "sha256": "8d1a2e0a771e5a00d34f1b9880310ded1a21a79e2e0f281eb7948e71e808cebf"},
    {"fromVersionCode": 63, "fromSha256": "f01781b85185e24270a3ec72fdf64a6a5df22ec3c336ead3370a08dce196674b",
     "url": "https://github.com/linuxkiller9000/bscan---/releases/download/v0.6.5/BScan-v0.6.3-to-v0.6.5.patch",
     "bytes": 8337840, "sha256": "0d40fe08a80fe31993386cab9737febd06ecaece00164e9c63ca1db1b3736b3f"}
  ]
}
    """.trimIndent()

    @Test
    fun `the prepared 0-6-5 entry serves both published bases`() {
        val m = UpdateManifest.parse(prepared)!!
        assertEquals(65, m.versionCode)
        assertEquals("0.6.5", m.versionName)
        assertEquals(89735109L, m.apkBytes)
        assertEquals("6d789eda11bc5c58e7fa783d50cd824b7ca56c42a4da578dc637a79c738a16fc", m.sha256)

        val from64 = m.patchFor(64)!!
        assertEquals("f056aaad010e0548679f2d0055beae6f46711469265cf7eca952eabd02b04e17", from64.fromSha256)
        assertEquals(8337842L, from64.bytes)

        val from63 = m.patchFor(63)!!
        assertEquals("f01781b85185e24270a3ec72fdf64a6a5df22ec3c336ead3370a08dce196674b", from63.fromSha256)
        assertEquals(8337840L, from63.bytes)

        assertNull(m.patchFor(62))
        assertEquals(2, m.allPatches.size)
    }
}
