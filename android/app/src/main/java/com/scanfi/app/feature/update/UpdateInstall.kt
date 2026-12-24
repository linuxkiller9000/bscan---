package com.scanfi.app.feature.update

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

/**
 * What pressing Install opens.
 *
 * Two outcomes, both the system's: Android's own installer for the checked APK, or, when this app has not been
 * allowed to install anything yet, the one Settings page that grants it. The app cannot install anything itself and
 * cannot grant itself the permission; all it can do is take the person to the right switch instead of leaving them
 * to find it.
 */
internal object UpdateInstall {

    fun intent(context: Context, file: File, canInstall: Boolean): Intent =
        if (canInstall) {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            // ACTION_MANAGE_UNKNOWN_APP_SOURCES exists from Android 8, which is this app's floor.
            Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = android.net.Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
}
