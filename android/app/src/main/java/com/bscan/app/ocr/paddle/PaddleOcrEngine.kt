package com.bscan.app.ocr.paddle

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.graphics.Bitmap
import android.graphics.Rect
import com.bscan.app.core.model.OcrSpeed
import com.bscan.app.models.BundledModel
import com.bscan.app.models.ModelIntegrityException
import com.bscan.app.models.ModelStore
import com.bscan.app.ocr.OcrEngine
import com.bscan.app.ocr.OcrException
import com.bscan.app.ocr.OcrLanguageChoice
import com.bscan.app.ocr.OcrResult
import com.bscan.app.ocr.OcrTextCleaner
import com.bscan.app.ocr.PaddleScript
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
 * Runs on the ONNX Runtime already in the app. Sessions are created per call and closed again, so the
 * weights are not kept in memory between pages.
 */
class PaddleOcrEngine(private val store: ModelStore) : OcrEngine {

    override suspend fun recognize(
        bitmap: Bitmap,
        language: OcrLanguageChoice,
        script: PaddleScript,
        speed: OcrSpeed,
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
            val dict = dictFile.readText(Charsets.UTF_8).split('\n')
            val dict2 = dictFile2?.readText(Charsets.UTF_8)?.split('\n')
            val env = OrtEnvironment.getEnvironment()
            val opts = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(4)
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT)
            }
            var det: OrtSession? = null
            var rec: OrtSession? = null
            var rec2: OrtSession? = null
            try {
                det = env.createSession(detFile.absolutePath, opts)
                rec = env.createSession(recFile.absolutePath, opts)
                if (recFile2 != null) rec2 = env.createSession(recFile2.absolutePath, opts)
                onProgress(5)
                val boxes = detect(env, det, bitmap, speed.detLimit)
                currentCoroutineContext().ensureActive()
                val lines = LineGrouper.groupInColumns(boxes)
                val breaks = LineGrouper.paragraphBreaks(lines)
                val text = StringBuilder()
                var confSum = 0f; var confN = 0
                lines.forEachIndexed { li, line ->
                    currentCoroutineContext().ensureActive()
                    val parts = line.map { b ->
                        val (t, c) = recognizeBox(env, rec, bitmap, b, dict)
                        // AUTO: the second model gets a say only when it is more sure of its own reading.
                        val (best, conf) = if (rec2 != null && dict2 != null) {
                            val (t2, c2) = recognizeBox(env, rec2, bitmap, b, dict2)
                            // The Latin model has no Arabic letters, so on an Arabic line it can only produce
                            // noise. It wins only when the Arabic reading has no Arabic letters at all (a
                            // German line inside an Arabic document) or when it is far more confident.
                            val arabicReading = t.any { it.isArabicScript() }
                            val takeLatin = if (arabicReading) c2 > c + 0.15f else c2 > c
                            if (takeLatin) t2 to c2 else t to c
                        } else {
                            t to c
                        }
                        if (best.isNotBlank()) { confSum += conf; confN++ }
                        best
                    }.filter { it.isNotBlank() }
                    if (parts.isNotEmpty()) {
                        if (text.isNotEmpty()) text.append(if (breaks[li]) "\n\n" else "\n")
                        text.append(BidiOrder.visualToLogical(parts.joinToString(" ")))
                    }
                    onProgress(5 + (90 * (li + 1)) / lines.size)
                }
                onProgress(100)
                OcrResult(OcrTextCleaner.clean(text.toString()), if (confN == 0) 0 else (confSum / confN * 100).roundToInt(), language)
            } catch (e: CancellationException) {
                throw e
            } catch (e: OcrException) {
                throw e
            } catch (t: Throwable) {
                throw OcrException("OCR failed: ${t.message}", t)
            } finally {
                runCatching { det?.close() }
                runCatching { rec?.close() }
                runCatching { rec2?.close() }
                runCatching { opts.close() }
            }
        }

    private fun detect(env: OrtEnvironment, det: OrtSession, bmp: Bitmap, detLimit: Int): List<TextBox> {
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
                val boxes = DbPostProcess.boxes(prob, nw, nh)
                val sx = bmp.width.toFloat() / nw; val sy = bmp.height.toFloat() / nh
                return boxes.map { TextBox(it.x0 * sx, it.y0 * sy, it.x1 * sx, it.y1 * sy, it.score) }
            }
        }
    }

    private fun recognizeBox(env: OrtEnvironment, rec: OrtSession, bmp: Bitmap, b: TextBox, dict: List<String>): Pair<String, Float> {
        val x0 = max(0, b.x0.toInt()); val y0 = max(0, b.y0.toInt())
        val x1 = min(bmp.width, ceil(b.x1).toInt()); val y1 = min(bmp.height, ceil(b.y1).toInt())
        if (x1 - x0 < 4 || y1 - y0 < 4) return "" to 0f
        val crop = Bitmap.createBitmap(bmp, x0, y0, x1 - x0, y1 - y0)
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
