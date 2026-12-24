package com.scanfi.app.processing

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.graphics.Bitmap
import com.scanfi.app.models.BundledModel
import com.scanfi.app.models.ModelStore
import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.roundToInt

class DewarpException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * UVDoc document flattening with ONNX Runtime (CPU, offline).
 *
 * The bundled model is the Apache-2.0 UVDoc export cut before its final GridSample op
 * (see tools/make_uvdoc_grid.py). Input: float32 NCHW RGB in 0..1, any H and W. Output:
 * sampling grid 1 x H x W x 2 in -1..1. We apply that grid to the photo ourselves at full
 * resolution, so the result is sharp instead of the 488x712 the raw model would return.
 */
class UvDocCorrector(private val store: ModelStore) : AutoCloseable {

    private var env: OrtEnvironment? = null
    private var session: OrtSession? = null

    @Synchronized
    private fun ensureSession(): OrtSession {
        session?.let { return it }
        val file = try {
            store.ensure(BundledModel.UVDOC_GRID)
        } catch (e: Exception) {
            throw DewarpException("Document correction model unavailable: ${e.message}", e)
        }
        val environment = OrtEnvironment.getEnvironment()
        val options = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(4)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT)
        }
        val created = try {
            environment.createSession(file.absolutePath, options)
        } catch (e: Throwable) {
            throw DewarpException("Could not load document correction model: ${e.message}", e)
        }
        env = environment
        session = created
        return created
    }

    /** Flattens [src]. The result has the same aspect as [src] with its long edge at most [maxOutEdge]. */
    @Synchronized
    fun dewarp(src: Bitmap, maxOutEdge: Int): Bitmap {
        val sess = ensureSession()
        val environment = env!!
        val (mw, mh) = modelInputSize(src.width, src.height)
        val small = Bitmap.createScaledBitmap(src, mw, mh, true)
        val pixels = IntArray(mw * mh)
        small.getPixels(pixels, 0, mw, 0, 0, mw, mh)
        if (small !== src) small.recycle()
        val plane = mw * mh
        val data = FloatArray(3 * plane)
        for (i in 0 until plane) {
            val p = pixels[i]
            data[i] = ((p shr 16) and 0xFF) / 255f
            data[plane + i] = ((p shr 8) and 0xFF) / 255f
            data[2 * plane + i] = (p and 0xFF) / 255f
        }
        val grid: FloatArray
        val gh: Int
        val gw: Int
        try {
            OnnxTensor.createTensor(environment, FloatBuffer.wrap(data), longArrayOf(1, 3, mh.toLong(), mw.toLong())).use { input ->
                sess.run(mapOf(INPUT_NAME to input)).use { result ->
                    val tensor = result[0] as OnnxTensor
                    val shape = tensor.info.shape
                    if (shape.size != 4 || shape[3] != 2L) throw DewarpException("Unexpected model output shape ${shape.toList()}")
                    gh = shape[1].toInt(); gw = shape[2].toInt()
                    grid = FloatArray(gh * gw * 2)
                    tensor.floatBuffer.get(grid)
                }
            }
        } catch (e: DewarpException) {
            throw e
        } catch (e: Throwable) {
            throw DewarpException("Document correction failed: ${e.message}", e)
        }

        val scale = minOf(1f, maxOutEdge.toFloat() / max(src.width, src.height))
        val ow = (src.width * scale).roundToInt().coerceAtLeast(2)
        val oh = (src.height * scale).roundToInt().coerceAtLeast(2)
        val srcPixels = IntArray(src.width * src.height)
        src.getPixels(srcPixels, 0, src.width, 0, 0, src.width, src.height)
        val warped = GridWarp.warp(srcPixels, src.width, src.height, grid, gw, gh, ow, oh)
        return Bitmap.createBitmap(warped, ow, oh, Bitmap.Config.ARGB_8888)
    }

    @Synchronized
    override fun close() {
        session?.close(); session = null
        env = null
    }

    companion object {
        const val INPUT_NAME = "image"
        const val MODEL_LONG_EDGE = 712

        /** Keeps the photo's aspect, long edge 712 (what UVDoc was trained around), sides multiple of 8. */
        fun modelInputSize(w: Int, h: Int): Pair<Int, Int> {
            val scale = MODEL_LONG_EDGE.toFloat() / max(w, h)
            fun snap(v: Float) = ((v / 8f).roundToInt() * 8).coerceAtLeast(64)
            return snap(w * scale) to snap(h * scale)
        }
    }
}
