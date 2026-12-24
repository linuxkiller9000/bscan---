package com.scanfi.app.ocr

import android.graphics.Bitmap
import android.content.Context
import com.scanfi.app.core.model.OcrSpeed
import com.scanfi.app.models.ModelStore
import com.scanfi.app.models.ModelIntegrityException
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

interface OcrEngine {
    /** Runs off the main thread. [onProgress] gets 0..100. The bitmap is not recycled. */
    suspend fun recognize(
        bitmap: Bitmap,
        language: OcrLanguageChoice,
        script: PaddleScript = PaddleScript.AUTO,
        speed: OcrSpeed = OcrSpeed.BALANCED,
        keepShortReadings: Boolean = false,
        onProgress: (Int) -> Unit,
    ): OcrResult
}

/** Offline Tesseract 5 (Tesseract4Android). A fresh native instance per call, always released. */
class TesseractOcrEngine(
    private val context: Context,
    private val store: ModelStore,
) : OcrEngine {

    override suspend fun recognize(
        bitmap: Bitmap,
        language: OcrLanguageChoice,
        script: PaddleScript,
        speed: OcrSpeed,
        // Tesseract returns its own lines without the junk filter, so short readings are kept either way here and
        // the switch changes nothing. Said plainly rather than pretending the switch reaches this engine.
        keepShortReadings: Boolean,
        onProgress: (Int) -> Unit,
    ): OcrResult =
        withContext(Dispatchers.Default) {
            try {
                language.models.forEach { store.ensure(it) }
            } catch (e: ModelIntegrityException) {
                throw OcrException(e.message ?: "OCR model is damaged", e)
            } catch (e: Exception) {
                throw OcrException("Could not prepare OCR models: ${e.message}", e)
            }
            val api = TessBaseAPI { progress -> onProgress(progress.percent.coerceIn(0, 100)) }
            try {
                if (!api.init(store.tessRoot.absolutePath, language.tessCode)) {
                    throw OcrException("Tesseract could not load language ${language.tessCode}")
                }
                api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO)
                api.setImage(bitmap)
                currentCoroutineContext().ensureActive()
                val raw = api.getUTF8Text() ?: ""
                currentCoroutineContext().ensureActive()
                onProgress(100)
                OcrResult(OcrTextCleaner.clean(raw), api.meanConfidence(), language)
            } catch (e: CancellationException) {
                throw e
            } catch (e: OcrException) {
                throw e
            } catch (e: Throwable) {
                throw OcrException("OCR failed: ${e.message}", e)
            } finally {
                api.recycle()
            }
        }
}
