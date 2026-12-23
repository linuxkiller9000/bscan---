package com.scanfi.app.core.update

import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Runs the shipped applier against the real published APKs, at full size.
 *
 * This is a manual harness rather than a CI test: it needs the two ~90 MB APKs and the patch on the machine, so it
 * skips unless -Ddelta.old, -Ddelta.patch and -Ddelta.sha256 point at them. tools/delta-harness.sh runs it and
 * writes what it measured to -Ddelta.report.
 */
class DeltaPatchFullSizeTest {

    @Test
    fun rebuildsThePublishedApkFromThePublishedPatch() {
        val old = File(System.getProperty("delta.old").orEmpty())
        val patch = File(System.getProperty("delta.patch").orEmpty())
        val expected = System.getProperty("delta.sha256").orEmpty()
        assumeTrue("no delta.old/delta.patch/delta.sha256 given", old.isFile && patch.isFile && expected.length == 64)

        val out = File.createTempFile("bscan-rebuilt-", ".apk")
        out.delete()

        // Peak heap sampled from the running JVM, because java.lang.management is not on the Android test
        // classpath. 5 ms sampling over a multi-second rebuild is dense enough to see the real high-water mark.
        val runtime = Runtime.getRuntime()
        val peak = AtomicLong(0)
        val stop = AtomicBoolean(false)
        val sampler = Thread {
            while (!stop.get()) {
                val used = runtime.totalMemory() - runtime.freeMemory()
                if (used > peak.get()) peak.set(used)
                try {
                    Thread.sleep(5)
                } catch (e: InterruptedException) {
                    return@Thread
                }
            }
        }
        sampler.isDaemon = true
        sampler.start()
        val started = System.nanoTime()
        val result = try {
            DeltaPatch.apply(old, patch, out)
        } finally {
            stop.set(true)
            sampler.join(200)
        }
        val seconds = (System.nanoTime() - started) / 1_000_000_000.0
        val peakUsed = peak.get()
        val maxHeap = runtime.maxMemory()

        val actual = sha256(out)
        val report = buildString {
            appendLine("old=${old.length()} bytes")
            appendLine("patch=${patch.length()} bytes (${"%.1f".format(patch.length() * 100.0 / old.length())}% of the old APK)")
            appendLine("rebuilt=${result.bytes} bytes in ${"%.1f".format(seconds)} s")
            appendLine("sha256=$actual")
            appendLine("expected=$expected")
            appendLine("peak heap used=${peakUsed / (1024 * 1024)} MB of max ${maxHeap / (1024 * 1024)} MB (sampled every 5 ms)")
        }
        File(System.getProperty("delta.report") ?: "/tmp/delta-harness.txt").writeText(report)

        assertEquals(expected, actual)
        System.getProperty("delta.new")?.let { assertEquals(File(it).length(), result.bytes) }
        out.delete()
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(256 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
