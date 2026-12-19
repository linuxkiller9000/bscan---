package com.bscan.app.feature.update

import android.content.Context
import android.content.pm.PackageManager
import java.io.File
import java.security.MessageDigest

/**
 * Is this downloaded APK the same app, signed by the same key, as the one already installed?
 *
 * A SHA-256 only proves the bytes arrived intact. This proves they are ours: same package name, and a signing
 * certificate identical to the installed app's. Anything else is refused before the installer is even offered.
 */
object ApkSigner {

    fun matchesInstalled(context: Context, apk: File): Boolean {
        val pm = context.packageManager
        val archive = pm.getPackageArchiveInfo(apk.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
            ?: return false
        if (archive.packageName != context.packageName) return false
        val downloaded = archive.signingInfo?.apkContentsSigners?.map { digest(it.toByteArray()) }?.toSet()
        val installed = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            .signingInfo?.apkContentsSigners?.map { digest(it.toByteArray()) }?.toSet()
        if (downloaded.isNullOrEmpty() || installed.isNullOrEmpty()) return false
        return downloaded == installed
    }

    /** The SHA-256 of one signing certificate, as hex. Public so a test can pin the comparison itself. */
    fun digest(certificate: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(certificate).joinToString("") { "%02x".format(it) }

    /** Same set of certificates, no matter the order. */
    fun sameSigners(a: Set<String>, b: Set<String>): Boolean = a.isNotEmpty() && a == b
}
