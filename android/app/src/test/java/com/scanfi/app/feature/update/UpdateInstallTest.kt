package com.scanfi.app.feature.update

import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * What the Install press opens, in both states of the Android 11 permission. Static evidence for the handoff: this
 * proves the intent the app builds, not what a device does with it.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class UpdateInstallTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun apk(): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        return File(dir, "BScan-0.6.4.apk").apply { writeBytes(ByteArray(16)) }
    }

    @Test
    fun withoutThePermissionItOpensTheSwitchThatGrantsIt() {
        val intent = UpdateInstall.intent(context, apk(), canInstall = false)
        assertEquals(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, intent.action)
        assertEquals("package:${context.packageName}", intent.data.toString())
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }

    @Test
    fun withThePermissionItHandsTheApkToTheInstaller() {
        val intent = UpdateInstall.intent(context, apk(), canInstall = true)
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("application/vnd.android.package-archive", intent.type)
        assertEquals("content", intent.data?.scheme)
        assertEquals("${context.packageName}.files", intent.data?.authority)
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }

    @Test
    fun theInstallPermissionIsInTheManifestForTheSystemToRead() {
        // The intent alone is not enough: Android 8+ refuses the prompt to an app that does not declare this.
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        assertTrue(
            info.requestedPermissions.orEmpty().contains("android.permission.REQUEST_INSTALL_PACKAGES"),
        )
    }
}
