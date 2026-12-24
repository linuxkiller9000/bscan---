package com.scanfi.app.feature.update

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * The only place in the app that opens a socket.
 *
 * Everything it does is started by the person pressing "Check for updates" in Settings: fetch a small JSON file,
 * then - only after the size has been shown and agreed to - fetch the APK and check it against the published
 * SHA-256. It never runs on its own, never reports anything anywhere, and never touches the scan, OCR, search or
 * export code.
 */
class UpdateClient(
    private val manifestUrl: String,
    private val connectTimeoutMs: Int = 15_000,
    private val readTimeoutMs: Int = 30_000,
) {

    /** The published manifest, or null when the file is missing, unreachable or malformed. */
    fun fetchManifest(): UpdateManifest? {
        val body = runCatching { get(manifestUrl).decodeToString() }.getOrNull() ?: return null
        return UpdateManifest.parse(body)
    }

    /**
     * Downloads [manifest]'s APK to [target] and returns the file only when its SHA-256 matches the published one.
     * A mismatch deletes the download: an APK that is not the one that was published never reaches the installer.
     */
    fun download(manifest: UpdateManifest, target: File, onProgress: (Long, Long) -> Unit = { _, _ -> }): File? {
        val connection = open(manifest.apkUrl)
        return try {
            val total = connection.contentLengthLong.takeIf { it > 0 } ?: manifest.apkBytes
            val digest = MessageDigest.getInstance("SHA-256")
            var written = 0L
            connection.inputStream.use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        written += read
                        onProgress(written, total)
                    }
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (actual != manifest.sha256) {
                target.delete()
                null
            } else {
                target
            }
        } catch (e: IOException) {
            target.delete()
            null
        } finally {
            connection.disconnect()
        }
    }

    private fun get(url: String): ByteArray {
        val connection = open(url)
        return try {
            connection.inputStream.use { it.readBytes() }
        } finally {
            connection.disconnect()
        }
    }

    private fun open(url: String): HttpURLConnection {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = connectTimeoutMs
        connection.readTimeout = readTimeoutMs
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("Accept", "application/json, application/octet-stream")
        connection.connect()
        if (connection.responseCode !in 200..299) {
            connection.disconnect()
            throw IOException("HTTP ${connection.responseCode}")
        }
        return connection
    }
}
