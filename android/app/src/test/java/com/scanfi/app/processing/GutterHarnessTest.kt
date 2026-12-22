package com.scanfi.app.processing

import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Runs the real detector over real photos of pages, to answer one question with evidence: does it ever split a
 * page that is not a spread?
 *
 * A manual harness, not a CI test: it needs photos that are not in this repository. `-Dgutter.dir` points at a
 * directory of `.gray` files (4-byte little-endian width, 4-byte height, then one byte per pixel); it skips when
 * the property is absent. `tools/gutter-harness.sh` prepares them from the photos and runs this.
 */
class GutterHarnessTest {

    @Test
    fun reportWhatTheDetectorDoesWithEachPhoto() {
        val dir = System.getProperty("gutter.dir")?.let(::File)
        assumeTrue("no -Dgutter.dir", dir != null && dir.isDirectory)
        if (dir == null) return
        val report = StringBuilder()
        dir.listFiles { f -> f.extension == "gray" }?.sortedBy { it.name }?.forEach { file ->
            val bytes = file.readBytes()
            val w = (bytes[0].toInt() and 0xFF) or ((bytes[1].toInt() and 0xFF) shl 8) or
                ((bytes[2].toInt() and 0xFF) shl 16) or ((bytes[3].toInt() and 0xFF) shl 24)
            val h = (bytes[4].toInt() and 0xFF) or ((bytes[5].toInt() and 0xFF) shl 8) or
                ((bytes[6].toInt() and 0xFF) shl 16) or ((bytes[7].toInt() and 0xFF) shl 24)
            val gray = bytes.copyOfRange(8, bytes.size)
            val detection = QuadDetector.detectAll(gray, w, h)
            val pages = detection.pages.joinToString(" | ") { q ->
                val xs = (0..3).map { q.x(it) }
                val ys = (0..3).map { q.y(it) }
                "x %.2f..%.2f y %.2f..%.2f".format(xs.min(), xs.max(), ys.min(), ys.max())
            }
            report.appendLine("${file.nameWithoutExtension}: pages=${detection.pages.size} proposal=${detection.isProposal} $pages")
        }
        File(System.getProperty("gutter.report") ?: "/tmp/gutter-report.txt").writeText(report.toString())
    }
}
