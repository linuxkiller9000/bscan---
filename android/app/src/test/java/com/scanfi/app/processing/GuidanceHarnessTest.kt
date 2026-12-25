package com.scanfi.app.processing

import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * What the camera would say to him, photo by photo, over his own ten photos.
 *
 * A manual harness: `-Dotsu.dir` points at a directory of `.gray` files and it skips without it.
 */
class GuidanceHarnessTest {

    @Test
    fun sayWhatTheCameraWouldAdvise() {
        val dir = System.getProperty("otsu.dir")?.let(::File)
        assumeTrue("no -Dotsu.dir", dir != null && dir.isDirectory)
        if (dir == null) return

        val report = StringBuilder()
        for (file in dir.listFiles { f -> f.extension == "gray" }?.sortedBy { it.name } ?: emptyList()) {
            val bytes = file.readBytes()
            val w = (bytes[0].toInt() and 0xFF) or ((bytes[1].toInt() and 0xFF) shl 8) or
                ((bytes[2].toInt() and 0xFF) shl 16) or ((bytes[3].toInt() and 0xFF) shl 24)
            val h = (bytes[4].toInt() and 0xFF) or ((bytes[5].toInt() and 0xFF) shl 8) or
                ((bytes[6].toInt() and 0xFF) shl 16) or ((bytes[7].toInt() and 0xFF) shl 24)
            val gray = bytes.copyOfRange(8, bytes.size)
            val det = QuadDetector.detectAll(gray, w, h)
            val reason = CropGuidance.reason(gray, w, h, det)
            report.appendLine(
                "%s: pages=%d proposal=%b -> %s".format(
                    file.nameWithoutExtension, det.pages.size, det.isProposal, reason?.name ?: "nothing to say",
                ),
            )
        }
        File(System.getProperty("otsu.report") ?: "/tmp/guidance-report.txt").writeText(report.toString())
    }
}
