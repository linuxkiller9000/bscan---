package com.bscan.app.processing

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import com.bscan.app.core.model.PageEdits
import com.bscan.app.core.model.ScanFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Turns an untouched original plus a [PageEdits] recipe into a bitmap: crop or flatten, rotate,
 * filter, brightness and contrast. Everything decodes sampled (never above [maxEdge]).
 */
class PageRenderer(private val corrector: UvDocCorrector) {

    /** Decode with EXIF orientation applied, long edge at most [maxEdge]. Not cached: the caller owns it. */
    suspend fun decodeOriented(path: String, maxEdge: Int): Bitmap = withContext(Dispatchers.IO) {
        val file = File(path)
        val info = ImageInspector.inspect(file)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Cannot decode image" }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = ImageInspector.calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxEdge)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeFile(path, opts) ?: error("Cannot decode image")
        val matrix = ImageInspector.exifTransformMatrix(info.exifOrientation)
        val oriented = if (matrix.isIdentity) decoded else {
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true).also {
                if (it !== decoded) decoded.recycle()
            }
        }
        scaleDownTo(oriented, maxEdge)
    }

    suspend fun render(originalPath: String, edits: PageEdits, maxEdge: Int): Bitmap = withContext(Dispatchers.Default) {
        val decoded = decodeOriented(originalPath, maxEdge)
        val shaped = try {
            geometry(decoded, edits, maxEdge)
        } catch (t: Throwable) {
            decoded.recycle(); throw t
        }
        if (shaped !== decoded) decoded.recycle()
        applyColor(shaped, edits)
    }

    /** Geometry only (crop/flatten + rotation). Used by the editor preview and OCR. */
    fun geometry(source: Bitmap, edits: PageEdits, maxEdge: Int): Bitmap {
        var bmp = source
        val crop = edits.crop
        bmp = when {
            edits.aiDewarp -> corrector.dewarp(bmp, maxEdge).also { if (bmp !== source) bmp.recycle() }
            crop != null && !crop.isFullFrame -> perspectiveCrop(bmp, crop).also { if (bmp !== source) bmp.recycle() }
            else -> bmp
        }
        val rot = ((edits.rotationDegrees % 360) + 360) % 360
        if (rot != 0) {
            val m = Matrix().apply { postRotate(rot.toFloat()) }
            val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            if (bmp !== source) bmp.recycle()
            bmp = rotated
        }
        return bmp
    }

    /** Applies filter, brightness and contrast to [bmp] and returns a bitmap (may be the same instance if unchanged). */
    fun applyColor(bmp: Bitmap, edits: PageEdits): Bitmap {
        if (edits.filter == ScanFilter.ORIGINAL && edits.brightness == 0f && edits.contrast == 1f) return bmp
        val w = bmp.width; val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        PageColor.apply(px, w, h, edits)
        val out = if (bmp.isMutable) bmp else Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(px, 0, w, 0, 0, w, h)
        if (out !== bmp) bmp.recycle()
        return out
    }

    fun detectQuad(bitmap: Bitmap): Quad? {
        val scale = 256f / maxOf(bitmap.width, bitmap.height)
        val w = (bitmap.width * scale).toInt().coerceAtLeast(16)
        val h = (bitmap.height * scale).toInt().coerceAtLeast(16)
        val small = Bitmap.createScaledBitmap(bitmap, w, h, true)
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        if (small !== bitmap) small.recycle()
        return QuadDetector.detect(PixelOps.toGray(px), w, h)
    }

    private fun perspectiveCrop(src: Bitmap, quad: Quad): Bitmap {
        val (ow, oh) = quad.outputSize(src.width, src.height)
        val srcPts = FloatArray(8) { i -> if (i % 2 == 0) quad.pts[i] * src.width else quad.pts[i] * src.height }
        val dstPts = floatArrayOf(0f, 0f, ow.toFloat(), 0f, ow.toFloat(), oh.toFloat(), 0f, oh.toFloat())
        val m = Matrix()
        require(m.setPolyToPoly(srcPts, 0, dstPts, 0, 4)) { "Degenerate crop" }
        val out = Bitmap.createBitmap(ow, oh, Bitmap.Config.ARGB_8888)
        Canvas(out).apply {
            drawColor(0xFFFFFFFF.toInt())
            drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG))
        }
        return out
    }

    private fun scaleDownTo(bmp: Bitmap, maxEdge: Int): Bitmap {
        val longEdge = maxOf(bmp.width, bmp.height)
        if (longEdge <= maxEdge) return bmp
        val s = maxEdge.toFloat() / longEdge
        val scaled = Bitmap.createScaledBitmap(bmp, (bmp.width * s).toInt().coerceAtLeast(1), (bmp.height * s).toInt().coerceAtLeast(1), true)
        if (scaled !== bmp) bmp.recycle()
        return scaled
    }
}

/** Colour pipeline on raw pixels, kept separate from Bitmap so it is unit tested on the JVM. */
object PageColor {
    fun apply(px: IntArray, w: Int, h: Int, edits: PageEdits) {
        val lut = PixelOps.brightnessContrastLut(edits.brightness, edits.contrast)
        when (edits.filter) {
            ScanFilter.ORIGINAL -> if (edits.brightness != 0f || edits.contrast != 1f) PixelOps.applyLut(px, lut)
            ScanFilter.GRAYSCALE -> { PixelOps.toGrayscaleInPlace(px); PixelOps.applyLut(px, lut) }
            ScanFilter.BLACK_WHITE -> {
                PixelOps.applyLut(px, lut)
                PixelOps.adaptiveBlackWhite(px, w, h)
            }
        }
    }
}
