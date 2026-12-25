package com.scanfi.app.processing

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import com.scanfi.app.boundary.BoundaryResult
import com.scanfi.app.boundary.BoundaryRouter
import com.scanfi.app.boundary.CornerRefine
import com.scanfi.app.core.model.PageEdits
import com.scanfi.app.core.model.ScanFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Turns an untouched original plus a [PageEdits] recipe into a bitmap: crop or flatten, rotate,
 * filter, brightness and contrast. Everything decodes sampled (never above [maxEdge]).
 */
class PageRenderer(
    private val corrector: UvDocCorrector,
    /** The same router the camera asks. Null in tests that only need the pixels. */
    private val boundary: BoundaryRouter? = null,
) {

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

    /**
     * Which shape the reading actually used.
     *
     * This used to be a Boolean meaning "I auto-cropped", and the screen printed "used the whole image (no crop
     * applied or found)" whenever it was false - including when the person's own crop had just been applied. The
     * one message meant to explain the text told him the opposite of the truth.
     */
    enum class CropSource { USER_CROP, AUTO_CROP, WHOLE_IMAGE }

    /** What [prepareForOcr] did, so the UI can tell the user the truth about what was read. */
    data class OcrPage(val bitmap: Bitmap, val source: CropSource, val reason: CropReason? = null)

    /**
     * What a reading may start from.
     *
     * [NoPage] exists because the old path read the whole photograph whenever it could not find the page and then
     * showed the result as the document's text. On his own photo that meant the header, the table and whatever
     * else was in shot came back as the page. Reading the frame is not the same thing as reading the page, so the
     * reading is refused and he is told what to do instead.
     */
    sealed interface OcrInput {
        data class Ready(val bitmap: Bitmap, val source: CropSource) : OcrInput
        data class NoPage(val reason: CropReason?) : OcrInput
    }

    /** The one gate every reading goes through: a page he cropped or the app found, or no reading at all. */
    suspend fun prepareReading(originalPath: String, edits: PageEdits, mode: OcrPrepMode): OcrInput {
        val page = prepareForOcr(originalPath, edits, mode)
        if (page.source == CropSource.WHOLE_IMAGE) {
            page.bitmap.recycle()
            return OcrInput.NoPage(page.reason)
        }
        return OcrInput.Ready(page.bitmap, page.source)
    }

    /**
     * Asks the router - the on-device model first, the shipped detector second - where the page is in [bitmap].
     * Returns null when there is no router, so a caller that only has the old detector keeps working.
     *
     * This is the captured-photo path, so it takes the second look: the page is found once on the whole photo, then
     * once more on a crop of it taken around that answer (see [CornerRefine] for what that is worth and why it is
     * one extra pass and not two). The live camera frame never comes through here - it asks the router directly -
     * so the outline on screen still costs one pass a frame.
     */
    fun locatePage(bitmap: Bitmap): BoundaryResult? {
        val router = boundary ?: return null
        val first = detectIn(bitmap, router)
        if (first !is BoundaryResult.Found) return first
        val seed = first.pages.firstOrNull()?.quad ?: return first
        val refined = CornerRefine.refine(seed) { crop ->
            val region = regionOf(bitmap, crop)
            if (region == null) BoundaryResult.Unavailable else detectIn(region, router)
        }
        // The first answer stands when the second look cannot see the page or the crop was too small to help.
        return refined ?: first
    }

    /** One pass of the router on [src], shrunk to the frame the model was built for. */
    private fun detectIn(src: Bitmap, router: BoundaryRouter): BoundaryResult {
        val scale = 256f / maxOf(src.width, src.height)
        val w = (src.width * scale).toInt().coerceAtLeast(16)
        val h = (src.height * scale).toInt().coerceAtLeast(16)
        val small = Bitmap.createScaledBitmap(src, w, h, true)
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        if (small !== src) small.recycle()
        return router.detect(PixelOps.toGray(px), w, h)
    }

    /**
     * The part of [src] a [CornerRefine.Crop] names, or null when it is too small to be worth a second look.
     *
     * Not recycled by the caller: on a normal decode this shares the parent's pixels, and recycling a shared bitmap
     * is a risk with no gain.
     */
    private fun regionOf(src: Bitmap, crop: CornerRefine.Crop): Bitmap? {
        val x = (crop.left * src.width).toInt().coerceIn(0, src.width - 1)
        val y = (crop.top * src.height).toInt().coerceIn(0, src.height - 1)
        val w = (crop.width * src.width).toInt().coerceIn(1, src.width - x)
        val h = (crop.height * src.height).toInt().coerceIn(1, src.height - y)
        if (w < MIN_REFINE_EDGE || h < MIN_REFINE_EDGE) return null
        return runCatching { Bitmap.createBitmap(src, x, y, w, h) }.getOrNull()
    }

    /**
     * The page as Tesseract should see it: cropped to the document (the user's crop if set, otherwise
     * auto-detected, otherwise the whole photo), rotated, scaled to a good text size, then cleaned
     * according to [mode]. Decodes at up to 3600 px so a cropped page keeps enough pixels.
     */
    suspend fun prepareForOcr(originalPath: String, edits: PageEdits, mode: OcrPrepMode): OcrPage =
        withContext(Dispatchers.Default) {
            val decoded = decodeOriented(originalPath, OCR_DECODE_EDGE)
            if (mode == OcrPrepMode.AS_EDITED) {
                val shaped = geometry(decoded, edits, OCR_DECODE_EDGE)
                if (shaped !== decoded) decoded.recycle()
                val source = if (edits.crop != null && !edits.crop.isFullFrame) CropSource.USER_CROP else CropSource.WHOLE_IMAGE
                return@withContext OcrPage(applyColor(shaped, edits.copy(rotationDegrees = 0)), source)
            }
            var autoCropped = false
            var reason: CropReason? = null
            val userCrop = edits.crop != null && !edits.crop.isFullFrame
            var working = decoded
            if (!userCrop && !edits.aiDewarp) {
                // The camera's router, not a second detector of its own: the model is the point of this build, and
                // a page the camera could not find must not be found here by a different, weaker rule.
                val located = locatePage(decoded)
                val quad = when (located) {
                    is BoundaryResult.Found -> located.pages.firstOrNull()?.quad
                    is BoundaryResult.Unsure -> { reason = located.reason; null }
                    else -> detectQuad(decoded)
                }
                if (quad != null) {
                    working = perspectiveCrop(decoded, quad)
                    decoded.recycle()
                    autoCropped = true
                }
            }
            val shaped = geometry(working, if (autoCropped) edits.copy(crop = null) else edits, OCR_DECODE_EDGE)
            if (shaped !== working) working.recycle()
            val sized = scaleForOcr(shaped)
            val px = IntArray(sized.width * sized.height)
            sized.getPixels(px, 0, sized.width, 0, 0, sized.width, sized.height)
            val out = OcrPrep.process(px, sized.width, sized.height, mode)
            val bmp = if (sized.isMutable) sized else Bitmap.createBitmap(sized.width, sized.height, Bitmap.Config.ARGB_8888)
            bmp.setPixels(out, 0, bmp.width, 0, 0, bmp.width, bmp.height)
            if (bmp !== sized) sized.recycle()
            OcrPage(
                bmp,
                when {
                    userCrop -> CropSource.USER_CROP
                    autoCropped -> CropSource.AUTO_CROP
                    else -> CropSource.WHOLE_IMAGE
                },
                reason,
            )
        }

    /** Long edge to about 3000 px: enough for small print, not so much that Tesseract crawls. */
    private fun scaleForOcr(bmp: Bitmap): Bitmap {
        val long = maxOf(bmp.width, bmp.height)
        val target = when {
            long > OCR_TARGET_EDGE -> OCR_TARGET_EDGE
            long < OCR_MIN_EDGE -> minOf(OCR_MIN_EDGE, long * 2)
            else -> long
        }
        if (target == long) return bmp.copy(Bitmap.Config.ARGB_8888, true).also { bmp.recycle() }
        val s = target.toFloat() / long
        val scaled = Bitmap.createScaledBitmap(bmp, (bmp.width * s).toInt().coerceAtLeast(1), (bmp.height * s).toInt().coerceAtLeast(1), true)
        bmp.recycle()
        return if (scaled.isMutable) scaled else scaled.copy(Bitmap.Config.ARGB_8888, true).also { scaled.recycle() }
    }

    private companion object {
        /** Below this the second look would be reading a smaller picture than the first one did. */
        const val MIN_REFINE_EDGE = 64
        const val OCR_DECODE_EDGE = 3600
        const val OCR_TARGET_EDGE = 3000
        const val OCR_MIN_EDGE = 2400
    }

    /**
     * What the frame holds: one page, the two halves of an open book, or a flagged best guess. The editor
     * uses this so its auto-crop offers corners to adjust instead of refusing.
     */
    fun detectPages(bitmap: Bitmap): QuadDetector.Detection {
        val scale = 256f / maxOf(bitmap.width, bitmap.height)
        val w = (bitmap.width * scale).toInt().coerceAtLeast(16)
        val h = (bitmap.height * scale).toInt().coerceAtLeast(16)
        val small = Bitmap.createScaledBitmap(bitmap, w, h, true)
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        if (small !== bitmap) small.recycle()
        return QuadDetector.detectAll(PixelOps.toGray(px), w, h)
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

    internal fun perspectiveCrop(src: Bitmap, quad: Quad): Bitmap {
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
            ScanFilter.CLEAN_PAPER -> {
                PixelOps.applyLut(px, lut)
                CleanPaper.apply(px, w, h)
            }
        }
    }
}
