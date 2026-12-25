package com.scanfi.app.boundary

import android.content.Context
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import com.scanfi.app.processing.CropReason
import com.scanfi.app.processing.Quad
import java.io.File
import java.nio.FloatBuffer

/**
 * The on-device page-boundary model. No account, no network, nothing leaves the phone.
 *
 * The model is DocAligner lcnet100 (`lcnet100_h_e_bifpn_256_fp32.onnx`, Apache-2.0, 4,767,987 bytes,
 * sha256 f4117b786e3a18470f3865c93f3c2bd69d9b998edd60f385574a5c665e79594e), so the corner problem is solved by an
 * existing model and there is nothing to train here. What this class does is decode it the way the vendor's own
 * reference runner does, and refuse the frames where the answer would be a guess.
 *
 * Shapes, read from the session rather than assumed:
 *   input   float32[1, 3, 256, 256]  BGR, divided by 255, no mean/std normalisation
 *   output  float32[1, 4, 128, 128]  one heatmap per corner, in TL, TR, BR, BL order
 *
 * The vendor thresholds each heatmap at 0.3 and needs all four. Measured on his ten photos, 0.3 loses two good
 * pages (one landscape/skewed photo and one ordinary page), so the threshold here is 0.1 and the real gate is
 * geometric: a quad is only used when its four corners are distinct, the shortest side is at least a tenth of the
 * longest, and the area is between 2% and 98% of the frame. Two corners collapsing onto each other is exactly how
 * the model fails on a page it cannot fully see, and that must become "fit one page", not a crop.
 */
class OnDeviceBoundaryProvider(
    private val context: Context,
    private val assetPath: String = ASSET_PATH,
    private val threshold: Float = HeatmapDecoder.THRESHOLD,
) : PageBoundaryProvider {

    override val source = BoundarySource.MODEL

    private val modelFile: File by lazy { File(File(context.filesDir, "boundary"), "scanfi-boundary.onnx") }

    private var env: OrtEnvironment? = null
    private var session: OrtSession? = null
    private var input: InputSpec? = null

    private data class InputSpec(val name: String, val channels: Int, val width: Int, val height: Int)

    override val isAvailable: Boolean
        get() = runCatching { ensureSession() != null }.getOrDefault(false)

    private fun ensureSession(): OrtSession? {
        session?.let { return it }
        val file = installedModel() ?: return null
        val e = env ?: OrtEnvironment.getEnvironment().also { env = it }
        val s = e.createSession(file.absolutePath, OrtSession.SessionOptions())
        input = readInputSpec(s)
        if (input == null) return null
        session = s
        return s
    }

    private fun readInputSpec(s: OrtSession): InputSpec? {
        val name = s.inputNames.firstOrNull() ?: return null
        val info = (s.inputInfo[name]?.info as? TensorInfo) ?: return null
        val shape = info.shape ?: return null
        if (shape.size != 4) return null
        val c = shape[1].toInt()
        val h = shape[2].toInt()
        val w = shape[3].toInt()
        if (c !in 1..4 || h <= 0 || w <= 0) return null
        return InputSpec(name, c, w, h)
    }

    /** Copies the bundled model out of the APK on first use; null when this build has no model bundled. */
    private fun installedModel(): File? {
        if (modelFile.exists() && modelFile.length() > 0) return modelFile
        val bytes = runCatching { context.assets.open(assetPath).use { it.readBytes() } }.getOrNull() ?: return null
        modelFile.parentFile?.mkdirs()
        modelFile.writeBytes(bytes)
        return modelFile
    }

    override fun detect(gray: ByteArray, width: Int, height: Int): BoundaryResult {
        val s = runCatching { ensureSession() }.getOrNull() ?: return BoundaryResult.Unavailable
        val e = env ?: return BoundaryResult.Unavailable
        val spec = input ?: return BoundaryResult.Unavailable

        // A shadow across the page puts two of the four corner heatmaps below any threshold the decoder can use,
        // and the app then refuses a page it could have found. Measured by the readability harness on a 12-shot
        // sweep (2 pages, tilt 0-10 degrees, a shadow and perspective jitter): raw model found 0 of 12, with the
        // illumination flattened on this frame it found 12 of 12, mean corner error 28 px on a 3000x4000 frame.
        // The peaks on one shot went from 0.18/0.45/0.15/0.36 to 0.92 on all four. It is the app's own flatten,
        // the same one the page preparation already uses, applied to the frame the model sees.
        val lit = com.scanfi.app.processing.OcrPrep.flattenIllumination(gray, width, height)

        val plane = spec.width * spec.height
        val data = FloatArray(plane * spec.channels)
        for (y in 0 until spec.height) {
            val sy = (y.toLong() * height / spec.height).toInt().coerceIn(0, height - 1)
            for (x in 0 until spec.width) {
                val sx = (x.toLong() * width / spec.width).toInt().coerceIn(0, width - 1)
                val v = (lit[sy * width + sx].toInt() and 0xFF) / 255f
                val p = y * spec.width + x
                // The model wants BGR; the analysis frame is a single luminance plane, so all three match.
                for (c in 0 until spec.channels) data[c * plane + p] = v
            }
        }

        val shape = longArrayOf(1, spec.channels.toLong(), spec.height.toLong(), spec.width.toLong())
        return runCatching {
            OnnxTensor.createTensor(e, FloatBuffer.wrap(data), shape).use { tensor ->
                s.run(mapOf(spec.name to tensor)).use { out ->
                    val heatmaps = (out.get(0) as? OnnxTensor)?.floatBuffer?.let { buf ->
                        FloatArray(buf.remaining()).also { buf.get(it) }
                    } ?: return BoundaryResult.Unavailable
                    decode(heatmaps)
                }
            }
        }.getOrElse { BoundaryResult.Unavailable }
    }

    private fun decode(heatmaps: FloatArray): BoundaryResult =
        HeatmapDecoder.decode(heatmaps, threshold)

    companion object {
        const val ASSET_PATH = "boundary/scanfi-boundary.onnx"
    }
}
