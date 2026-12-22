package com.scanfi.app.processing

import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Does leaving bin 0 out of the Otsu histogram give a better page split than what BScan does now?
 *
 * The technique comes from a student repo (zero-bin-edge): drop the zero bin so a sparse edge map's spike of "no
 * gradient" pixels does not drag the threshold. BScan does not build an edge map; its one Otsu runs on a blurred
 * photograph. This runs the real detector over real page photos at both thresholds and says whether anything changes.
 *
 * A manual harness, not a CI test: it needs photos that are not in this repository. `-Dotsu.dir` points at a
 * directory of `.gray` files (4-byte little-endian width, 4-byte height, then one byte per pixel) and skips without it.
 */
class ZeroExcludedOtsuHarnessTest {

    @Test
    fun compareBothThresholdsOnEveryPage() {
        val dir = System.getProperty("otsu.dir")?.let(::File)
        assumeTrue("no -Dotsu.dir", dir != null && dir.isDirectory)
        if (dir == null) return

        val report = StringBuilder()
        var shifted = 0
        var changed = 0
        val files = dir.listFiles { f -> f.extension == "gray" }?.sortedBy { it.name } ?: emptyList()
        for (file in files) {
            val bytes = file.readBytes()
            val w = (bytes[0].toInt() and 0xFF) or ((bytes[1].toInt() and 0xFF) shl 8) or
                ((bytes[2].toInt() and 0xFF) shl 16) or ((bytes[3].toInt() and 0xFF) shl 24)
            val h = (bytes[4].toInt() and 0xFF) or ((bytes[5].toInt() and 0xFF) shl 8) or
                ((bytes[6].toInt() and 0xFF) shl 16) or ((bytes[7].toInt() and 0xFF) shl 24)
            val gray = bytes.copyOfRange(8, bytes.size)

            val (current, zeroExcluded) = QuadDetector.thresholds(gray, w, h)
            val a = QuadDetector.detectAll(gray, w, h, thresholdOverride = current)
            val b = QuadDetector.detectAll(gray, w, h, thresholdOverride = zeroExcluded)
            val same = a.pages.size == b.pages.size && a.isProposal == b.isProposal &&
                a.pages.zip(b.pages).all { (p, q) -> (0..3).all { p.x(it) == q.x(it) && p.y(it) == q.y(it) } }
            if (current != zeroExcluded) shifted++
            if (!same) changed++
            report.appendLine(
                "%s: otsu=%d zeroExcluded=%d shift=%d pages %d/%d proposal %b/%b same=%b".format(
                    file.nameWithoutExtension, current, zeroExcluded, zeroExcluded - current,
                    a.pages.size, b.pages.size, a.isProposal, b.isProposal, same,
                ),
            )
        }
        report.appendLine("pages=$  shifted=$shifted  detectionChanged=$changed".replace("$ ", ""))
        File(System.getProperty("otsu.report") ?: "/tmp/zero-otsu-report.txt").writeText(report.toString())
    }
}
