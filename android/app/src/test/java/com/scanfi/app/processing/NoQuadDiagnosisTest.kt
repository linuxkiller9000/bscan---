package com.scanfi.app.processing

import java.io.File
import kotlin.math.hypot
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Why does the detector refuse a photo? For each page photo, this prints the largest region the mask produces and the
 * first rule from `QuadDetector.score` that rejects it.
 *
 * The rules are copied here with the same numbers so a refusal can be named. They are not re-derived: if `score`
 * changes, this harness must change with it, and it says so here rather than pretending to be the detector.
 *
 * Manual harness: `-Dotsu.dir` points at a directory of `.gray` files and it skips without it.
 */
class NoQuadDiagnosisTest {

    private data class Rule(val name: String, val failed: Boolean, val detail: String)

    @Test
    fun sayWhyEachPageWasRefused() {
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

            val detection = QuadDetector.detectAll(gray, w, h)
            if (detection.pages.isNotEmpty() && !detection.isProposal) {
                report.appendLine("${file.nameWithoutExtension}: found a page, nothing to explain")
                continue
            }
            val (threshold, _) = QuadDetector.thresholds(gray, w, h)
            val blurred = blur(gray, w, h)
            val rc = maxOf(1, Math.round(0.008f * maxOf(w, h)))
            val ro = maxOf(1, Math.round(0.006f * maxOf(w, h)))
            report.appendLine("${file.nameWithoutExtension}: threshold=$threshold")
            for (bright in listOf(true, false)) {
                val raw = BooleanArray(w * h) { ((blurred[it].toInt() and 0xFF) > threshold) == bright }
                val mask = QuadDetector.cleanMask(raw, w, h, rc, ro)
                val regions = components(mask, w, h).filter { it.area.toFloat() / (w * h) >= 0.06f }
                report.appendLine("  ${if (bright) "bright" else "dark"} mask: ${regions.size} region(s) over 6%")
                for (region in regions.sortedByDescending { it.area }.take(2)) {
                    val areaFrac = region.area.toFloat() / (w * h)
                    val quad = Quad(
                        floatArrayOf(
                            region.tl.first.toFloat() / (w - 1), region.tl.second.toFloat() / (h - 1),
                            region.tr.first.toFloat() / (w - 1), region.tr.second.toFloat() / (h - 1),
                            region.br.first.toFloat() / (w - 1), region.br.second.toFloat() / (h - 1),
                            region.bl.first.toFloat() / (w - 1), region.bl.second.toFloat() / (h - 1),
                        ),
                    )
                    val area = quad.area()
                    val sides = FloatArray(4) {
                        val j = (it + 1) % 4
                        hypot((quad.x(j) - quad.x(it)) * w, (quad.y(j) - quad.y(it)) * h)
                    }
                    val shortest = sides.min()
                    val aspect = maxOf(sides[0], sides[2]) / maxOf(1e-3f, maxOf(sides[1], sides[3]))
                    val border = 0.01f * maxOf(w, h)
                    var touches = 0
                    val xs = (0..3).map { quad.x(it) * (w - 1) }
                    val ys = (0..3).map { quad.y(it) * (h - 1) }
                    if (xs.min() <= border) touches = touches or 1
                    if (xs.max() >= w - 1 - border) touches = touches or 2
                    if (ys.min() <= border) touches = touches or 4
                    if (ys.max() >= h - 1 - border) touches = touches or 8
                    val nearFrame = quad.x(0) < 0.08f && quad.y(0) < 0.08f &&
                        quad.x(1) > 0.92f && quad.y(1) < 0.08f &&
                        quad.x(2) > 0.92f && quad.y(2) > 0.92f &&
                        quad.x(3) < 0.08f && quad.y(3) > 0.92f

                    val rules = listOf(
                        Rule("fills the frame (areaFrac > 0.80)", areaFrac > 0.80f, "areaFrac=%.2f".format(areaFrac)),
                        Rule("quad area outside 0.06..0.97", area < 0.06f || area > 0.97f, "area=%.2f".format(area)),
                        Rule("ragged blob (fill < 0.72)", areaFrac / area < 0.72f, "fill=%.2f".format(areaFrac / area)),
                        Rule("touches the frame but not as a full page", touches != 0 && !nearFrame, "touches=$touches"),
                        Rule("shortest side < 10% of the frame", shortest < 0.1f * maxOf(w, h),
                            "shortest=%.0fpx".format(shortest)),
                        Rule("long side over 4x the short side", sides.max() > 4f * shortest,
                            "%.1fx".format(sides.max() / shortest)),
                        Rule("aspect outside 0.35..2.2", aspect < 0.35f || aspect > 2.2f, "aspect=%.2f".format(aspect)),
                    )
                    val first = rules.firstOrNull { it.failed }
                    report.appendLine(
                        "    region %.0f%% of the frame: %s".format(
                            100 * areaFrac,
                            first?.let { "refused - ${it.name} (${it.detail})" } ?: "would pass every page rule",
                        ),
                    )
                }
            }
        }
        File(System.getProperty("otsu.report") ?: "/tmp/no-quad-report.txt").writeText(report.toString())
    }

    private class Region(
        val area: Int,
        val tl: Pair<Int, Int>, val tr: Pair<Int, Int>, val br: Pair<Int, Int>, val bl: Pair<Int, Int>,
    )

    /** Connected regions with the extreme corners, the same way QuadDetector.regionQuads finds them. */
    private fun components(mask: BooleanArray, w: Int, h: Int): List<Region> {
        val visited = BooleanArray(mask.size)
        val queue = IntArray(mask.size)
        val out = ArrayList<Region>()
        for (start in mask.indices) {
            if (!mask[start] || visited[start]) continue
            var head = 0; var tail = 0
            queue[tail++] = start; visited[start] = true
            var area = 0
            var tlV = Int.MAX_VALUE; var brV = Int.MIN_VALUE; var trV = Int.MIN_VALUE; var blV = Int.MAX_VALUE
            var tl = start; var br = start; var tr = start; var bl = start
            while (head < tail) {
                val p = queue[head++]
                area++
                val x = p % w; val y = p / w
                val s = x + y; val d = x - y
                if (s < tlV) { tlV = s; tl = p }
                if (s > brV) { brV = s; br = p }
                if (d > trV) { trV = d; tr = p }
                if (d < blV) { blV = d; bl = p }
                if (x > 0 && mask[p - 1] && !visited[p - 1]) { visited[p - 1] = true; queue[tail++] = p - 1 }
                if (x < w - 1 && mask[p + 1] && !visited[p + 1]) { visited[p + 1] = true; queue[tail++] = p + 1 }
                if (y > 0 && mask[p - w] && !visited[p - w]) { visited[p - w] = true; queue[tail++] = p - w }
                if (y < h - 1 && mask[p + w] && !visited[p + w]) { visited[p + w] = true; queue[tail++] = p + w }
            }
            fun pos(p: Int) = (p % w) to (p / w)
            out += Region(area, pos(tl), pos(tr), pos(br), pos(bl))
        }
        return out
    }

    /** The detector's own box blur, reproduced: the real one is private. */
    private fun blur(gray: ByteArray, w: Int, h: Int): ByteArray {
        val r = maxOf(1, Math.round(0.008f * maxOf(w, h)))
        val tmp = IntArray(w * h)
        for (y in 0 until h) {
            var sum = 0
            for (x in -r..r) sum += gray[y * w + x.coerceIn(0, w - 1)].toInt() and 0xFF
            for (x in 0 until w) {
                tmp[y * w + x] = sum / (2 * r + 1)
                sum += (gray[y * w + (x + r + 1).coerceIn(0, w - 1)].toInt() and 0xFF) -
                    (gray[y * w + (x - r).coerceIn(0, w - 1)].toInt() and 0xFF)
            }
        }
        val out = ByteArray(w * h)
        for (x in 0 until w) {
            var sum = 0
            for (y in -r..r) sum += tmp[y.coerceIn(0, h - 1) * w + x]
            for (y in 0 until h) {
                out[y * w + x] = (sum / (2 * r + 1)).toByte()
                sum += tmp[(y + r + 1).coerceIn(0, h - 1) * w + x] - tmp[(y - r).coerceIn(0, h - 1) * w + x]
            }
        }
        return out
    }
}
