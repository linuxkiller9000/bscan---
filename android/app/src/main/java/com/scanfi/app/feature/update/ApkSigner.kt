package com.scanfi.app.feature.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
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
        val flags = signerFlags()
        val archive = pm.getPackageArchiveInfo(apk.absolutePath, flags) ?: return false
        if (archive.packageName != context.packageName) return false
        val downloaded = signers(archive)
        val installed = signers(pm.getPackageInfo(context.packageName, flags))
        if (downloaded.isNullOrEmpty() || installed.isNullOrEmpty()) return false
        return downloaded == installed
    }

    /**
     * The flag that asks for signing certificates. `GET_SIGNING_CERTIFICATES` arrived in API 28; the app declares a
     * minimum of 26, so the older flag is used below that rather than asking for a constant the platform does not
     * have. Getting this wrong is not a lint nit: on a 26 or 27 phone the newer flag and `signingInfo` are absent,
     * and the update check would fail or throw there.
     */
    private fun signerFlags(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }

    /** The SHA-256 of every certificate that signed this package, on either side of the API 28 split. */
    private fun signers(info: PackageInfo): Set<String>? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners?.map { digest(it.toByteArray()) }?.toSet()
        } else {
            @Suppress("DEPRECATION")
            info.signatures?.map { digest(it.toByteArray()) }?.toSet()
        }

    /** The SHA-256 of one signing certificate, as hex. Public so a test can pin the comparison itself. */
    fun digest(certificate: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(certificate).joinToString("") { "%02x".format(it) }

    /** Same set of certificates, no matter the order. */
    fun sameSigners(a: Set<String>, b: Set<String>): Boolean = a.isNotEmpty() && a == b
}
