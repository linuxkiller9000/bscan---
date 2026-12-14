package com.bscan.app

import android.content.Context
import com.bscan.app.core.data.db.BscanDatabase
import com.bscan.app.core.data.preferences.PreferencesStore
import com.bscan.app.core.data.repository.LocalProjectRepository
import com.bscan.app.core.data.repository.ProjectRepository
import com.bscan.app.core.data.storage.AppFileManager
import com.bscan.app.core.data.storage.SampledBitmapLoader
import com.bscan.app.export.PdfExporter
import com.bscan.app.models.ModelStore
import com.bscan.app.ocr.OcrEngine
import com.bscan.app.ocr.TesseractOcrEngine
import com.bscan.app.processing.PageRenderer
import com.bscan.app.processing.UvDocCorrector

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: BscanDatabase by lazy { BscanDatabase.create(appContext) }
    val fileManager: AppFileManager by lazy { AppFileManager(appContext) }
    val bitmapLoader: SampledBitmapLoader by lazy { SampledBitmapLoader() }
    val preferencesStore: PreferencesStore by lazy { PreferencesStore(appContext) }

    val modelStore: ModelStore by lazy { ModelStore(appContext) }
    val corrector: UvDocCorrector by lazy { UvDocCorrector(modelStore) }
    val pageRenderer: PageRenderer by lazy { PageRenderer(corrector) }
    val tesseractEngine: OcrEngine by lazy { TesseractOcrEngine(appContext, modelStore) }
    val paddleEngine: OcrEngine by lazy { com.bscan.app.ocr.paddle.PaddleOcrEngine(modelStore) }
    fun ocrEngine(choice: com.bscan.app.ocr.OcrEngineChoice): OcrEngine =
        if (choice == com.bscan.app.ocr.OcrEngineChoice.PADDLE) paddleEngine else tesseractEngine
    val pdfExporter: PdfExporter by lazy {
        PdfExporter(pageRenderer, { fileManager.exportsDir }) {
            runCatching { context.assets.open("fonts/NotoNaskhArabic-Regular.ttf").use { it.readBytes() } }.getOrNull()
        }
    }

    val projectRepository: ProjectRepository by lazy {
        LocalProjectRepository(
            projectDao = database.projectDao(),
            fileManager = fileManager,
        )
    }
}
