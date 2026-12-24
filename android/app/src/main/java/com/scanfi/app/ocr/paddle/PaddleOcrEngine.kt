package com.scanfi.app.ocr.paddle

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.graphics.Bitmap
import android.graphics.Rect
import com.scanfi.app.core.model.OcrSpeed
import com.scanfi.app.core.model.detectionLimit
import com.scanfi.app.core.model.PageRotation
import com.scanfi.app.models.BundledModel
import com.scanfi.app.models.ModelIntegrityException
import com.scanfi.app.models.ModelStore
import com.scanfi.app.ocr.OcrEngine
import com.scanfi.app.ocr.OcrException
import com.scanfi.app.ocr.OcrLanguageChoice
import com.scanfi.app.ocr.OcrLine
import com.scanfi.app.ocr.OcrResult
import com.scanfi.app.ocr.OcrTextCleaner
import com.scanfi.app.ocr.PaddleScript
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.nio.FloatBuffer
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Offline PaddleOCR PP-OCRv5 (mobile): a text detector plus two recognition models, Arabic and Latin.
 * Runs on the ONNX Runtime already in the app. One session per model is kept for the life of the process
 * (see [SessionCache]): loading the weights again for every page cost time on every page and doubled the
 * memory when two pages were in flight.
 */
class PaddleOcrEngine(private val store: ModelStore) : OcrEngine {

    /**
     * What the last reading was actually given, in one line, for the diagnostics report.
     *
     * The question this answers is the one no test could: the size of the bitmap the engine received, how tall
     * the lines in it were, how many boxes the detector found and how many survived, and which model and
     * dictionary read them. Without it, a page that comes back as nonsense cannot be told apart from a page that
     * was handed to the engine too small to read.
     */
    @Volatile
    var lastRunSummary: String? = null
        private set

    /** One ONNX session per model file, kept for the life of the process. */
    private val sessions = SessionCache<OrtSession> { path ->
        val opts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(4)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT)
        }
        try {
            OrtEnvironment.getEnvironment().createSession(path, opts)
        } finally {
            opts.close()
        }
    }

    /** The character lists, read once rather than per page. */
    private val dictionaries = SessionCache<List<String>> { path ->
        java.io.File(path).readText(Charsets.UTF_8).split('\n')
    }

    override suspend fun recognize(
        bitmap: Bitmap,
        language: OcrLanguageChoice,
        script: PaddleScript,
        speed: OcrSpeed,
        keepShortReadings: Boolean,
        onProgress: (Int) -> Unit,
    ): OcrResult =
        withContext(Dispatchers.Default) {
            val detFile: java.io.File; val recFile: java.io.File; val dictFile: java.io.File
            var recFile2: java.io.File? = null; var dictFile2: java.io.File? = null
            try {
                detFile = store.ensure(BundledModel.PPOCR_DET)
                when (script) {
                    PaddleScript.LATIN -> {
                        recFile = store.ensure(BundledModel.PPOCR_REC_LATIN)
                        dictFile = store.ensure(BundledModel.PPOCR_DICT_LATIN)
                    }
                    PaddleScript.ARABIC -> {
                        recFile = store.ensure(BundledModel.PPOCR_REC_AR)
                        dictFile = store.ensure(BundledModel.PPOCR_DICT)
                    }
                    PaddleScript.AUTO -> {
                        recFile = store.ensure(BundledModel.PPOCR_REC_AR)
                        dictFile = store.ensure(BundledModel.PPOCR_DICT)
                        recFile2 = store.ensure(BundledModel.PPOCR_REC_LATIN)
                        dictFile2 = store.ensure(BundledModel.PPOCR_DICT_LATIN)
                    }
                }
            } catch (e: ModelIntegrityException) {
                throw OcrException(e.message ?: "OCR model is damaged", e)
            } catch (e: Exception) {
                throw OcrException("Could not prepare OCR models: ${e.message}", e)
            }
            val dict = dictionaries.get(dictFile.absolutePath)
            val dict2 = dictFile2?.let { dictionaries.get(it.absolutePath) }
            val env = OrtEnvironment.getEnvironment()
            // One session per model for the life of the process: they used to be built and closed for every
            // page, so every page paid to load a 4.8 MB detector and an 8 MB recogniser again.
            val det = sessions.get(detFile.absolutePath)
            val rec = sessions.get(recFile.absolutePath)
            val rec2 = recFile2?.let { sessions.get(it.absolutePath) }
            try {
                onProgress(5)
                val first = detect(env, det, bitmap, detectionLimit(speed, max(bitmap.width, bitmap.height)))
                currentCoroutineContext().ensureActive()
                // A page photographed sideways is a page of turned lines. Reading each box turned gave
                // fragments; turning the whole page upright first gives ordinary lines (measured on his
                // pages). The lines are mapped back onto the photo afterwards so same layout still works.
                val turned = first.size >= 6 && first.count { it.isVertical() } > first.size * 0.55f
                if (turned) {
                    var best: OcrResult? = null
                    var bestDegrees = 90
                    for (degrees in intArrayOf(90, 270)) {
                        val rotated = rotate(bitmap, degrees)
                        val read = try {
                            readPage(env, det, rec, rec2, rotated, dict, dict2, language, speed, keepShortReadings, onProgress)
                        } finally {
                            rotated.recycle()
                        }
                        // Characters times confidence: length alone prefers a page of garbage, which is
                        // exactly what a wrongly turned dense Arabic page produced.
                        if (best == null || scoreOf(read) > scoreOf(best)) {
                            best = read
                            bestDegrees = degrees
                        }
                    }
                    val winner = best!!
                    return@withContext winner.copy(lines = winner.lines.map { PageRotation.back(it, bestDegrees) })
                }
                return@withContext readPage(env, det, rec, rec2, bitmap, dict, dict2, language, speed, keepShortReadings, onProgress)
            } catch (e: CancellationException) {
                throw e
            } catch (e: OcrException) {
                throw e
            } catch (t: Throwable) {
                throw OcrException("OCR failed: ${t.message}", t)
            } finally {
                // The sessions stay open: closing them here is what made every page reload the models.
            }
        }


    /** Detect and read one (already upright) image: the whole page, upright lines plus any turned block. */
    private suspend fun readPage(
        env: OrtEnvironment,
        det: OrtSession,
        rec: OrtSession,
        rec2: OrtSession?,
        bmp: Bitmap,
        dict: List<String>,
        dict2: List<String>?,
        language: OcrLanguageChoice,
        speed: OcrSpeed,
        keepShortReadings: Boolean,
        onProgress: (Int) -> Unit,
    ): OcrResult {
        val limit = detectionLimit(speed, max(bmp.width, bmp.height))
        val firstFound = detectFound(env, det, bmp, limit)
        currentCoroutineContext().ensureActive()
        // A page a few degrees off reads as confident nonsense with upright boxes, so it is straightened first
        // and detected again. Only pages that are actually tilted pay for the second pass.
        val tilt = PageDeskew.tilt(firstFound)
        val straightened = if (kotlin.math.abs(tilt) >= PageDeskew.MIN_ANGLE) deskewBitmap(bmp, tilt) else null
        val readBmp = straightened ?: bmp
        val boxes = if (straightened != null) {
            detect(env, det, readBmp, limit)
        } else {
            firstFound.map { it.box }
        }
        // Lines are placed back on the photo he took, not on the straightened canvas.
        fun onPhoto(b: TextBox): TextBox = if (straightened != null) {
            PageDeskew.mapBack(b, tilt, bmp.width, bmp.height, readBmp.width, readBmp.height)
        } else {
            b
        }
        try {
        // Text set sideways is not part of the page's line flow; it gets its own pass and its own block.
        val (verticalBoxes, uprightBoxes) = boxes.partition { it.isVertical() }
        // Which script this page is written in, from up to four lines read with the Arabic model (which
        // carries Latin characters too). Every line is then read with that one model, and only a line whose
        // text holds letters but none of the page's script is re-read with the other model. Measured on his
        // pages: an English page re-reads 0 of 47 lines, an Arabic worksheet 7 of 44, and the result matches
        // the best single model for the page at that model's own cost.
        val dominantArabic = if (rec2 == null || dict2 == null) true else {
            // A page whose only text runs down it - a book spine, a cover title - has no upright boxes to
            // probe, and defaulting to Latin there would read Arabic sideways text with the wrong model.
            val probe = (if (uprightBoxes.isNotEmpty()) uprightBoxes else verticalBoxes).take(4)
            probe.any { b ->
                runCatching { recognizeBox(env, rec, readBmp, b, dict, 0, 0f).first }
                    .getOrDefault("").any { it.isArabicScript() }
            }
        }
        // Columns are read in the page's own direction: the right-hand column first on an Arabic page.
        val lines = LineGrouper.groupInColumns(uprightBoxes, rightToLeft = dominantArabic)
        val breaks = LineGrouper.paragraphBreaks(lines)
        val text = StringBuilder()
        // Every kept line keeps its box, so the text document can put the words back where they were.
        val placed = ArrayList<OcrLine>()
        var confSum = 0f; var confN = 0

        if (verticalBoxes.isNotEmpty()) {
            val sideText = StringBuilder()
            // A line of turned text is often several boxes: group them, then join their words.
            for (group in LineGrouper.groupVertical(verticalBoxes)) {
                currentCoroutineContext().ensureActive()
                var box: TextBox? = null
                var rotation = 90
                val parts = group.map { b ->
                    val reading = readLine(env, rec, rec2, readBmp, b, dict, dict2, vertical = true, dominantArabic = dominantArabic)
                    if (reading != null && OcrLineFilter.keep(reading.text, reading.confidence, keepShortReadings)) {
                confSum += reading.confidence; confN++
                box = box?.union(b) ?: b
                rotation = reading.rotationDegrees
                reading.text
                    } else ""
                }.filter { it.isNotBlank() }
                if (parts.isNotEmpty()) {
                    val logical = BidiOrder.visualToLogical(parts.joinToString(" "))
                    if (sideText.isNotEmpty()) sideText.append('\n')
                    sideText.append(logical)
                    box?.let { placed += placedLine(logical, onPhoto(it), rotation, bmp) }
                }
            }
            if (sideText.isNotEmpty()) text.append(sideText).append("\n\n")
        }
        lines.forEachIndexed { li, line ->
            currentCoroutineContext().ensureActive()
            var box: TextBox? = null
            var rotation = 0
            val parts = line.map { b ->
                val reading = readLine(env, rec, rec2, readBmp, b, dict, dict2, vertical = false, dominantArabic = dominantArabic)
                if (reading != null && OcrLineFilter.keep(reading.text, reading.confidence, keepShortReadings)) {
                    confSum += reading.confidence; confN++
                    box = box?.union(b) ?: b
                    if (reading.rotationDegrees != 0) rotation = reading.rotationDegrees
                    reading.text
                } else ""
            }.filter { it.isNotBlank() }
            if (parts.isNotEmpty()) {
                val logical = BidiOrder.visualToLogical(parts.joinToString(" "))
                if (text.isNotEmpty()) text.append(if (breaks[li]) "\n\n" else "\n")
                text.append(logical)
                box?.let { placed += placedLine(logical, onPhoto(it), rotation, bmp) }
            }
            onProgress(5 + (90 * (li + 1)) / lines.size)
        }
        onProgress(100)
        val heights = uprightBoxes.map { it.height }.sorted()
        val medianLine = if (heights.isEmpty()) 0f else heights[heights.size / 2]
        val script = if (dominantArabic) "arabic" else "latin"
        lastRunSummary = buildString {
            append("bitmap ").append(bmp.width).append('x').append(bmp.height)
            append(", det ").append(detectionLimit(speed, max(bmp.width, bmp.height)))
            append(", boxes ").append(boxes.size)
            append(", upright ").append(uprightBoxes.size)
            append(", median line ").append(medianLine.roundToInt()).append(" px")
            append(", lines kept ").append(placed.size)
            append(", chars ").append(text.length)
            append(", conf ").append(if (confN == 0) 0 else (confSum / confN * 100).roundToInt())
            append(", model ").append(script)
            append(", dict ").append(if (dominantArabic) dict.size else (dict2?.size ?: 0))
            append(", tilt ").append(tilt.roundToInt()).append(" deg")
            if (straightened != null) append(" (straightened)")
        }
        return OcrResult(
            OcrTextCleaner.clean(text.toString()),
            if (confN == 0) 0 else (confSum / confN * 100).roundToInt(),
            language,
            placed,
        )
        } finally {
            if (straightened != null) straightened.recycle()
        }
    }

    /** How much good text a reading produced: characters weighted by mean confidence. */
    private fun scoreOf(result: OcrResult): Long =
        result.text.length.toLong() * result.confidence.coerceAtLeast(0)

    /** The page turned by [degrees] clockwise, as a new bitmap the caller recycles. */
    /** The box reduced to the rows that actually carry this line's ink; unchanged when there is nothing to trim. */
    private fun trimToInk(box: Bitmap): Bitmap {
        val w = box.width; val h = box.height
        if (w < 4 || h < 12) return box
        val px = IntArray(w * h)
        box.getPixels(px, 0, w, 0, 0, w, h)
        val rows = com.scanfi.app.ocr.paddle.InkTrim.rows(px, w, h) ?: return box
        val top = rows.first
        val height = rows.last - rows.first + 1
        if (height >= h || top < 0 || top + height > h) return box
        val cut = Bitmap.createBitmap(box, 0, top, w, height)
        if (cut !== box) box.recycle()
        return cut
    }

    /**
     * The page turned upright by [degrees], on a canvas big enough that no corner is cut off. Used before the
     * detector runs: upright boxes around a slanted line swallow the lines above and below it.
     */
    private fun deskewBitmap(src: Bitmap, degrees: Float): Bitmap {
        val rad = Math.toRadians(degrees.toDouble())
        val cos = kotlin.math.abs(kotlin.math.cos(rad)); val sin = kotlin.math.abs(kotlin.math.sin(rad))
        val w = (src.width * cos + src.height * sin).toInt().coerceAtLeast(src.width)
        val h = (src.width * sin + src.height * cos).toInt().coerceAtLeast(src.height)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(out)
        canvas.drawColor(android.graphics.Color.WHITE)
        val m = android.graphics.Matrix().apply {
            postTranslate(-src.width / 2f, -src.height / 2f)
            postRotate(-degrees)
            postTranslate(w / 2f, h / 2f)
        }
        canvas.drawBitmap(src, m, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
        return out
    }

    private fun rotate(src: Bitmap, degrees: Int): Bitmap {
        val m = android.graphics.Matrix().apply { postRotate(degrees.toFloat()) }
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
    }

    private fun detect(env: OrtEnvironment, det: OrtSession, bmp: Bitmap, detLimit: Int): List<TextBox> =
        detectFound(env, det, bmp, detLimit).map { it.box }

    private fun detectFound(
        env: OrtEnvironment,
        det: OrtSession,
        bmp: Bitmap,
        detLimit: Int,
    ): List<DbPostProcess.Found> {
        val long = max(bmp.width, bmp.height)
        val scale = if (long > detLimit) detLimit.toFloat() / long else 1f
        val nw = max(32, (bmp.width * scale / 32f).roundToInt() * 32)
        val nh = max(32, (bmp.height * scale / 32f).roundToInt() * 32)
        val small = Bitmap.createScaledBitmap(bmp, nw, nh, true)
        val px = IntArray(nw * nh)
        small.getPixels(px, 0, nw, 0, 0, nw, nh)
        if (small !== bmp) small.recycle()
        // Paddle normalises a BGR array with the ImageNet constants as listed (R,G,B order of constants on B,G,R data).
        val data = FloatArray(3 * nw * nh)
        val mean = floatArrayOf(0.485f, 0.456f, 0.406f)
        val std = floatArrayOf(0.229f, 0.224f, 0.225f)
        val plane = nw * nh
        for (i in 0 until plane) {
            val p = px[i]
            val b = (p and 0xFF) / 255f; val g = ((p shr 8) and 0xFF) / 255f; val r = ((p shr 16) and 0xFF) / 255f
            data[i] = (b - mean[0]) / std[0]
            data[plane + i] = (g - mean[1]) / std[1]
            data[2 * plane + i] = (r - mean[2]) / std[2]
        }
        OnnxTensor.createTensor(env, FloatBuffer.wrap(data), longArrayOf(1, 3, nh.toLong(), nw.toLong())).use { input ->
            det.run(mapOf(det.inputNames.first() to input)).use { out ->
                val t = out[0] as OnnxTensor
                val buf = t.floatBuffer
                val prob = FloatArray(nw * nh)
                buf.get(prob)
                val found = DbPostProcess.found(prob, nw, nh)
                val sx = bmp.width.toFloat() / nw; val sy = bmp.height.toFloat() / nh
                return found.map {
                    it.copy(box = TextBox(it.box.x0 * sx, it.box.y0 * sy, it.box.x1 * sx, it.box.y1 * sy, it.box.score))
                }
            }
        }
    }

    /**
     * Reads one box with the best orientation and model. Sideways boxes are tried both ways round; an
     * upright box that reads badly gets one upside-down attempt. Both extra passes are rare by design.
     */
    private fun bestReading(
        env: OrtEnvironment,
        rec: OrtSession,
        rec2: OrtSession?,
        bmp: Bitmap,
        b: TextBox,
        dict: List<String>,
        dict2: List<String>?,
        vertical: Boolean,
        pad: Float = 0f,
        dominantArabic: Boolean = true,
    ): Reading {
        fun read(session: OrtSession, chars: List<String>, rotation: Int): Reading {
            val (t, c) = recognizeBox(env, session, bmp, b, chars, rotation, pad)
            return Reading(t, c, rotation)
        }

        fun bestFor(session: OrtSession, chars: List<String>): Reading {
            if (vertical) {
                // Down the page or up it: the crop is square either way once turned, so try both.
                val cw = read(session, chars, 90)
                val ccw = read(session, chars, 270)
                return if (ccw.confidence > cw.confidence) ccw else cw
            }
            val upright = read(session, chars, 0)
            if (upright.confidence >= 0.45f) return upright
            // Upside-down print costs one more pass, and only on a line that already read badly.
            val flipped = read(session, chars, 180)
            return if (flipped.confidence > upright.confidence + 0.15f) flipped else upright
        }

        if (rec2 == null || dict2 == null) return bestFor(rec, dict)
        // One model per line, chosen by the page's script; the other model is asked only when this line
        // clearly is not written in the page's script, which is what a German sentence inside an Arabic
        // document or an English heading over an Arabic table looks like.
        val primarySession = if (dominantArabic) rec else rec2
        val primaryDict = if (dominantArabic) dict else dict2
        val otherSession = if (dominantArabic) rec2 else rec
        val otherDict = if (dominantArabic) dict2 else dict
        val primary = bestFor(primarySession, primaryDict)
        val letters = primary.text.filter { it.isLetter() }
        if (letters.isEmpty()) return primary
        val rightScript = if (dominantArabic) letters.any { it.isArabicScript() } else letters.any { it.code < 128 }
        if (rightScript) return primary
        val other = bestFor(otherSession, otherDict)
        return if (other.confidence > primary.confidence) other else primary
    }

    /**
     * Reads one line and refuses to pass garbage on. A reading that is mostly one repeated letter is retried
     * once on a wider crop; if it still looks like noise the line is dropped rather than shown as text.
     */
    private fun readLine(
        env: OrtEnvironment,
        rec: OrtSession,
        rec2: OrtSession?,
        bmp: Bitmap,
        b: TextBox,
        dict: List<String>,
        dict2: List<String>?,
        vertical: Boolean,
        dominantArabic: Boolean,
    ): Reading? {
        val first = bestReading(env, rec, rec2, bmp, b, dict, dict2, vertical, dominantArabic = dominantArabic)
        if (!OcrLineFilter.looksLikeGarbage(first.text)) return first
        val wider = bestReading(env, rec, rec2, bmp, b, dict, dict2, vertical, pad = 0.15f, dominantArabic = dominantArabic)
        if (!OcrLineFilter.looksLikeGarbage(wider.text) && wider.confidence > first.confidence) return wider
        return null
    }

    /** One recogniser's answer, with the turn that produced it. */
    private data class Reading(val text: String, val confidence: Float, val rotationDegrees: Int)

    /** A kept line with its box normalised against the page it was read from. */
    private fun placedLine(text: String, box: TextBox, rotation: Int, bmp: Bitmap): OcrLine {
        val w = max(1, bmp.width).toFloat(); val h = max(1, bmp.height).toFloat()
        return OcrLine(
            text = text,
            left = (box.x0 / w).coerceIn(0f, 1f),
            top = (box.y0 / h).coerceIn(0f, 1f),
            right = (box.x1 / w).coerceIn(0f, 1f),
            bottom = (box.y1 / h).coerceIn(0f, 1f),
            rotationDegrees = rotation,
        )
    }

    private fun recognizeBox(
        env: OrtEnvironment,
        rec: OrtSession,
        bmp: Bitmap,
        b: TextBox,
        dict: List<String>,
        rotationDegrees: Int = 0,
        pad: Float = 0f,
    ): Pair<String, Float> {
        // [pad] widens the crop for a second attempt: a tight box can cut the ascenders off a line the
        // detector under-shot, and the recogniser then repeats one letter.
        val padX = b.width * pad; val padY = b.height * pad
        val x0 = max(0, (b.x0 - padX).toInt()); val y0 = max(0, (b.y0 - padY).toInt())
        val x1 = min(bmp.width, ceil(b.x1 + padX).toInt()); val y1 = min(bmp.height, ceil(b.y1 + padY).toInt())
        if (x1 - x0 < 4 || y1 - y0 < 4) return "" to 0f
        var raw = Bitmap.createBitmap(bmp, x0, y0, x1 - x0, y1 - y0)
        // The detector's box is taller than the line: unclip grows a full-width line by about three quarters of
        // its own height on each side, which reaches into the line above and below, and after the resize the
        // recogniser is handed two half-lines. Trimming to the box's own ink first is worth 37.1% character error
        // down to 11.0% on the harness, and it is the single largest error in the read path.
        // Only for upright text: on a crop that will be turned 90 or 270 degrees the ink runs down the columns,
        // so row trimming would be measuring the wrong axis.
        if (rotationDegrees == 0 || rotationDegrees == 180) raw = trimToInk(raw)
        // Sideways text is turned upright before it reaches a recogniser that expects a wide line.
        val crop = if (rotationDegrees == 0) raw else {
            val m = android.graphics.Matrix().apply { postRotate(rotationDegrees.toFloat()) }
            Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true).also { if (it !== raw) raw.recycle() }
        }
        val rw = min(MAX_REC_WIDTH, max(16, ceil(REC_HEIGHT * crop.width.toFloat() / crop.height).toInt()))
        val scaled = Bitmap.createScaledBitmap(crop, rw, REC_HEIGHT, true)
        if (scaled !== crop) crop.recycle()
        val px = IntArray(rw * REC_HEIGHT)
        scaled.getPixels(px, 0, rw, 0, 0, rw, REC_HEIGHT)
        scaled.recycle()
        val plane = rw * REC_HEIGHT
        val data = FloatArray(3 * plane)
        for (i in 0 until plane) {
            val p = px[i]
            data[i] = ((p and 0xFF) / 255f - 0.5f) / 0.5f
            data[plane + i] = (((p shr 8) and 0xFF) / 255f - 0.5f) / 0.5f
            data[2 * plane + i] = (((p shr 16) and 0xFF) / 255f - 0.5f) / 0.5f
        }
        OnnxTensor.createTensor(env, FloatBuffer.wrap(data), longArrayOf(1, 3, REC_HEIGHT.toLong(), rw.toLong())).use { input ->
            rec.run(mapOf(rec.inputNames.first() to input)).use { out ->
                val t = out[0] as OnnxTensor
                val shape = t.info.shape
                val steps = shape[1].toInt(); val classes = shape[2].toInt()
                val logits = FloatArray(steps * classes)
                t.floatBuffer.get(logits)
                return CtcDecoder.decode(logits, steps, classes, dict)
            }
        }
    }

    private companion object {
        const val REC_HEIGHT = 48
        const val MAX_REC_WIDTH = 3200
    }
}

/** Arabic-script code points, used to decide whether a Latin reading can be an improvement. */
private fun Char.isArabicScript(): Boolean =
    this in '\u0600'..'\u06FF' || this in '\u0750'..'\u077F' || this in '\uFB50'..'\uFDFF' || this in '\uFE70'..'\uFEFF'
