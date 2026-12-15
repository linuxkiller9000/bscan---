package com.bscan.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The manifest is the promise: one camera permission, no network, no storage. A pass over Android 11 behaviour is
 * worth little if the next change quietly adds a permission that only matters on a newer phone.
 */
class ManifestPermissionsTest {

    // Comments are stripped first: the manifest carries a note saying there is deliberately no INTERNET
    // permission, and a naive text search would read that note as the permission itself.
    private val manifest: String =
        File("src/main/AndroidManifest.xml").readText()
            .replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")

    private val permissions: List<String> =
        Regex("<uses-permission[^>]*android:name=\"([^\"]+)\"").findAll(manifest).map { it.groupValues[1] }.toList()

    @Test
    fun `the app asks for the camera and nothing else`() {
        assertEquals(listOf("android.permission.CAMERA"), permissions)
    }

    @Test
    fun `no network permission`() {
        assertFalse(manifest.contains("android.permission.INTERNET"))
    }

    @Test
    fun `no storage permission`() {
        permissions.none { it.contains("STORAGE") || it.contains("MANAGE_EXTERNAL") }
            .let { assertTrue("storage permissions are not needed: picked files arrive with their own grant", it) }
    }

    @Test
    fun `the camera is not required hardware`() {
        // A device without a camera can still open, read and export: only the camera screen is closed to it.
        assertTrue(manifest.contains("android.hardware.camera"))
        assertTrue(manifest.contains("android:required=\"false\""))
    }
}
