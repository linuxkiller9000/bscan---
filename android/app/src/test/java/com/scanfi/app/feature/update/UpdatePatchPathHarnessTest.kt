package com.scanfi.app.feature.update

import android.os.Looper
import com.scanfi.app.core.update.DeltaPatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.robolectric.annotation.Config
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest

/**
 * The delta path, run against the real published files rather than a fixture.
 *
 * This exists because the update path looked complete, passed its tests and had never once run: the view model's
 * `installedApk` supplier defaulted to null and nothing supplied one, so every update downloaded the whole APK.
 * These tests hand it a real installed APK and require the published patch to rebuild the published build byte for
 * byte.
 *
 * It needs the published files, so it is skipped unless a directory is named:
 *
 *     SCANFI_UPDATE_DIR=/tmp/update-harness ./gradlew testReleaseUnitTest --tests '*UpdatePatchPath*'
 *
 * with `base.apk` (the installed build), `new.apk` (the published build), `patch.bin` (the published patch) and
 * `update.json` (the published feed, exactly as served). The files are 94 MB, so they are never committed.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class UpdatePatchPathHarnessTest {

    private val dir = (System.getenv("SCANFI_UPDATE_DIR") ?: System.getProperty("scanfi.updateDir"))?.let(::File)

    private fun files(): Triple<File, File, File> {
        assumeTrue("set SCANFI_UPDATE_DIR to run this harness", dir != null)
        val base = File(dir!!, "base.apk")
        val new = File(dir, "new.apk")
        val patch = File(dir, "patch.bin")
        assumeTrue("base.apk missing in $dir", base.isFile)
        assumeTrue("new.apk missing in $dir", new.isFile)
        assumeTrue("patch.bin missing in $dir", patch.isFile)
        return Triple(base, new, patch)
    }

    private fun feed(): UpdateManifest {
        val manifest = UpdateManifest.parse(File(dir!!, "update.json").readText())
        assertNotNull("the published feed did not parse", manifest)
        return manifest!!
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** The feed, parsed by the app's own parser, must offer this build's base and pin the installed bytes. */
    @Test
    fun theFeedOffersAPatchForTheInstalledApk() {
        val (base, _, patch) = files()
        val manifest = feed()
        // The installed build is the one the feed's legacy fields name, which is what a phone that predates the
        // patches array reads. If those two disagree, an old build resolves nothing.
        val entry = manifest.allPatches.firstOrNull { it.fromVersionCode == manifest.patch?.fromVersionCode }
        assertNotNull("the feed offers no patch from the build its legacy fields name", entry)
        assertEquals(patch.length(), entry!!.bytes)
        assertEquals(sha256(patch), entry.sha256)
        assertEquals("the patch was not built from this installed APK", sha256(base), entry.fromSha256)
    }

    /** The applier that ships must turn the installed APK and the published patch into the published APK. */
    @Test
    fun theShippedApplierRebuildsThePublishedApk() {
        val (base, new, patch) = files()
        val manifest = feed()
        val out = File.createTempFile("rebuilt", ".apk")
        try {
            DeltaPatch.apply(base, patch, out)
            assertEquals("the rebuilt APK is not the published one", manifest.sha256, sha256(out))
            assertEquals(sha256(new), sha256(out))
        } finally {
            out.delete()
        }
    }

    /**
     * The whole path through the view model: a real installed APK file, the real patch served over HTTP, the applier
     * and both hash gates. This is the path that had never run.
     */
    @Test
    fun theViewModelPatchesTheInstalledApk() {
        val (base, _, patch) = files()
        val published = feed()
        val patchBytes = patch.readBytes()
        val feedText = File(dir!!, "update.json").readText()
        val server = ServerSocket(0)
        val port = server.localPort
        // Served verbatim: the app refuses a manifest whose URLs are not https, and rewriting them to a loopback
        // server would make the manifest itself invalid. The patch is therefore fetched from its published URL,
        // which is the same download the phone would make.
        val served = feedText
        val worker = Thread {
            while (!server.isClosed) {
                try {
                    val socket = server.accept()
                    Thread { respond(socket, served.toByteArray(), patchBytes) }.start()
                } catch (e: Exception) {
                    return@Thread
                }
            }
        }.apply { isDaemon = true; start() }
        try {
            // The harness server has to be checked on its own first: a fetch failure inside the view model is
            // swallowed into NO_MANIFEST, which would hide a broken server as a broken updater.
            val direct = java.net.URL("http://127.0.0.1:$port/update.json").openConnection()
                .getInputStream().use { it.readBytes() }.decodeToString()
            assertEquals(served, direct)
            // The same request the client makes, with the same flags, so a failure here names the step.
            val probe = java.net.URL("http://127.0.0.1:$port/update.json").openConnection() as java.net.HttpURLConnection
            probe.connectTimeout = 15_000
            probe.readTimeout = 30_000
            probe.instanceFollowRedirects = true
            probe.setRequestProperty("Accept", "application/json, application/octet-stream")
            probe.connect()
            assertEquals(200, probe.responseCode)
            val probed = probe.inputStream.use { it.readBytes() }.decodeToString()
            probe.disconnect()
            assertEquals(served, probed)
            assertNotNull("the app's own client could not read the feed", UpdateClient("http://127.0.0.1:$port/update.json").fetchManifest())
            val cache = File.createTempFile("updatecache", "").apply { delete(); mkdirs() }
            // The supplier the screen passes reads the app's own APK; under Robolectric that path is not this
            // harness file, so the same expression is fed this build directly. InstalledApkFileTest checks the
            // expression the screen uses.
            val model = UpdateViewModel(
                cacheDir = cache,
                client = UpdateClient("http://127.0.0.1:$port/update.json"),
                installedVersionCode = published.patch!!.fromVersionCode,
                signerMatches = { true },
                installedApk = { base },
            )
            model.check()
            settle { model.state.value.available != null || model.state.value.error != null }
            assertNotNull("the view model did not offer the update: error=${model.state.value.error} upToDate=${model.state.value.upToDate} checking=${model.state.value.checking}", model.state.value.available)
            assertEquals(
                "the delta was not offered, so the whole APK would be downloaded",
                patch.length(),
                model.state.value.patchBytes,
            )
            model.download()
            settle { model.state.value.readyToInstall != null || model.state.value.error != null }
            val ready = model.state.value.readyToInstall
            val st = model.state.value
            assertNotNull(
                "no file was produced; error=${st.error} downloading=${st.downloading} " +
                    "bytes=${st.downloadedBytes}/${st.totalBytes} patchBytes=${st.patchBytes} rejected=${st.patchRejected}",
                ready,
            )
            assertEquals(published.sha256, sha256(ready!!))
            assertTrue("the rebuilt file is not the published size", ready.length() == published.apkBytes)
        } finally {
            server.close()
        }
    }

    /** A response small enough to write by hand: this harness must not need a library the app does not ship. */
    private fun respond(socket: Socket, feed: ByteArray, patch: ByteArray) {
        socket.use { s ->
            val request = s.getInputStream().bufferedReader().readLine() ?: return
            val body = if (request.contains("/patch.bin")) patch else feed
            val head = "HTTP/1.1 200 OK\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
            s.getOutputStream().apply {
                write(head.toByteArray())
                write(body)
                flush()
            }
        }
    }

    /** Robolectric's main looper has to be pumped while the view model's coroutines hop off and back on. */
    private fun settle(done: () -> Boolean) {
        // Generous: this waits on a real 8 MB download from GitHub and two SHA-256 passes over a 94 MB file.
        repeat(3000) {
            shadowOf(Looper.getMainLooper()).idle()
            if (done()) return
            Thread.sleep(20)
        }
    }
}
