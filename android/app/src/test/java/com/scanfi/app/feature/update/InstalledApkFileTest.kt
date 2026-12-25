package com.scanfi.app.feature.update

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.robolectric.annotation.Config
import java.io.File

/** The supplier the settings screen passes: it has to name the installed APK, or the delta path cannot run. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class InstalledApkFileTest {

    @Test
    fun theSupplierNamesTheInstalledApk() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val source = context.applicationInfo.sourceDir
        assertTrue("the platform reports no APK path", source.isNotBlank())
        assertEquals(File(source), installedApkFile(context))
    }
}
