package com.scanfi.app

import android.content.Context
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import com.scanfi.app.core.data.db.BscanDatabase
import com.scanfi.app.core.data.preferences.PreferencesStore
import com.scanfi.app.core.data.repository.LocalProjectRepository
import com.scanfi.app.core.data.repository.ProjectRepository
import com.scanfi.app.core.data.storage.AppFileManager
import com.scanfi.app.core.data.storage.SampledBitmapLoader
import com.scanfi.app.export.PdfExporter
import com.scanfi.app.models.ModelStore
import com.scanfi.app.ocr.OcrEngine
import com.scanfi.app.ocr.TesseractOcrEngine
import com.scanfi.app.processing.PageRenderer
import com.scanfi.app.processing.UvDocCorrector

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    /** For the few lines the app writes itself, in whatever language the phone is set to. */
    val messagesContext: android.content.Context get() = appContext

    /** Outlives any screen: background OCR keeps going while the camera stays open. */
    private val appScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default,
    )

    val database: BscanDatabase by lazy { BscanDatabase.create(appContext) }
    val fileManager: AppFileManager by lazy { AppFileManager(appContext) }
    val bitmapLoader: SampledBitmapLoader by lazy { SampledBitmapLoader() }
    val preferencesStore: PreferencesStore by lazy { PreferencesStore(appContext) }

    val modelStore: ModelStore by lazy { ModelStore(appContext) }

    /**
     * Where the page is, asked in one place.
     *
     * The on-device model is the intended answer and the shipped detector is the fallback; the router decides per
     * frame and refuses to turn a weak answer into a crop. Swapping in a different model, or a hosted one if he
     * ever wants an account, is a new [com.scanfi.app.boundary.PageBoundaryProvider] and this one line.
     */
    val boundaryRouter: com.scanfi.app.boundary.BoundaryRouter by lazy {
        com.scanfi.app.boundary.BoundaryRouter(
            model = com.scanfi.app.boundary.OnDeviceBoundaryProvider(appContext),
        )
    }
    val corrector: UvDocCorrector by lazy { UvDocCorrector(modelStore) }
    // The router is passed in so a page nobody cropped is found by the same model the camera uses, and so the
    // reading can say honestly that it found nothing instead of reading the whole frame.
    val pageRenderer: PageRenderer by lazy { PageRenderer(corrector, boundaryRouter) }
    val tesseractEngine: OcrEngine by lazy { TesseractOcrEngine(appContext, modelStore) }
    val paddleEngine: OcrEngine by lazy { com.scanfi.app.ocr.paddle.PaddleOcrEngine(modelStore) }
    fun ocrEngine(choice: com.scanfi.app.ocr.OcrEngineChoice): OcrEngine =
        if (choice == com.scanfi.app.ocr.OcrEngineChoice.PADDLE) paddleEngine else tesseractEngine
    val pdfExporter: PdfExporter by lazy {
        PdfExporter(pageRenderer, { fileManager.exportsDir }) {
            runCatching { context.assets.open("fonts/NotoNaskhArabic-Regular.ttf").use { it.readBytes() } }.getOrNull()
        }
    }

    /**
     * Reads a page in the background as soon as it is captured, so a chapter does not have to be read all at
     * once at the end. One page at a time, bounded queue: see [com.scanfi.app.ocr.BackgroundOcr].
     */
    val backgroundOcr: com.scanfi.app.ocr.BackgroundOcr by lazy {
        com.scanfi.app.ocr.BackgroundOcr(appScope) { projectId, pageId -> readPageInBackground(projectId, pageId) }
    }

    private suspend fun readPageInBackground(projectId: String, pageId: String) {
        val readStarted = android.os.SystemClock.elapsedRealtime()
        try {
            readPageInBackgroundOnce(projectId, pageId)
        } finally {
            com.scanfi.app.core.diagnostics.TimingRing.record(
                "read",
                android.os.SystemClock.elapsedRealtime() - readStarted,
            )
        }
    }

    /**
     * The diagnostics text he can paste into a chat: versions, counts, the last crash and the last few timings.
     * No page text, no project names, no file paths, no images.
     */
    suspend fun diagnosticsText(): String {
        val counts = runCatching { projectRepository.libraryCounts() }.getOrDefault(Triple(0, 0, 0))
        val packageInfo = appContext.packageManager.getPackageInfo(appContext.packageName, 0)
        val facts = com.scanfi.app.core.diagnostics.DeviceFacts(
            manufacturer = android.os.Build.MANUFACTURER ?: "unknown",
            model = android.os.Build.MODEL ?: "unknown",
            androidRelease = android.os.Build.VERSION.RELEASE ?: "unknown",
            sdkInt = android.os.Build.VERSION.SDK_INT,
            appVersionName = packageInfo.versionName ?: "unknown",
            appVersionCode = if (android.os.Build.VERSION.SDK_INT >= 28) {
                packageInfo.longVersionCode.toInt()
            } else {
                @Suppress("DEPRECATION")
                packageInfo.versionCode
            },
            locale = appContext.resources.configuration.locales[0].toString(),
            cameraPermission = if (
                androidx.core.content.ContextCompat.checkSelfPermission(
                    appContext,
                    android.Manifest.permission.CAMERA,
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            ) "granted" else "denied",
            picker = runCatching {
                if (androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
                        .isPhotoPickerAvailable(appContext)
                ) "system" else "fallback"
            }.getOrDefault("unknown"),
            projectCount = counts.first,
            pageCount = counts.second,
            pagesNotRead = counts.third,
        )
        return com.scanfi.app.core.diagnostics.DiagnosticsReport.build(
            facts = facts,
            crash = com.scanfi.app.core.data.storage.CrashLog.read(appContext),
            timings = com.scanfi.app.core.diagnostics.TimingRing.snapshot(),
            ocrLastRun = (paddleEngine as? com.scanfi.app.ocr.paddle.PaddleOcrEngine)?.lastRunSummary,
        )
    }

    private suspend fun readPageInBackgroundOnce(projectId: String, pageId: String) {
        val page = projectRepository.observeProject(projectId)
            .firstOrNull()?.pages?.firstOrNull { it.id == pageId } ?: return
        // No page found and no crop set: the frame is not the page, so nothing is read. He sets the corners and
        // the reading runs then; the page keeps no text rather than text from somewhere else in the photo.
        val prepared = when (
            val input = pageRenderer.prepareReading(
                page.originalFilePath, page.edits, com.scanfi.app.processing.OcrPrepMode.AUTO_GRAY,
            )
        ) {
            is PageRenderer.OcrInput.Ready -> input
            is PageRenderer.OcrInput.NoPage -> {
                android.util.Log.i("BScanCapture", "page $pageId not read: no page found in the frame")
                return
            }
        }
        val bitmap = prepared.bitmap
        // Registered before the engine runs: a re-read started after this one wins, whatever finishes last.
        val readToken = projectRepository.beginOcrRead(pageId)
        try {
            val result = paddleEngine.recognize(
                bitmap,
                com.scanfi.app.ocr.OcrLanguageChoice.ARABIC_ENGLISH,
                com.scanfi.app.ocr.PaddleScript.AUTO,
                preferencesStore.preferences.value.ocrSpeed,
                preferencesStore.preferences.value.keepShortReadings,
            ) {}
            projectRepository.saveOcrResult(
                pageId, result.text, com.scanfi.app.ocr.OcrEngineChoice.PADDLE.tag, result.confidence, result.lines,
                readToken,
            )
        } finally {
            bitmap.recycle()
        }
    }

    /**
     * Camera shots are stored by the application, not by the camera screen: leaving the screen, or the process
     * being killed, must not cost him a page he already shot. See [com.scanfi.app.core.data.capture.CaptureSaver].
     */
    val captureSaver: com.scanfi.app.core.data.capture.CaptureSaver by lazy {
        com.scanfi.app.core.data.capture.CaptureSaver(
            repository = projectRepository,
            pageRenderer = pageRenderer,
            backgroundOcr = backgroundOcr,
            store = com.scanfi.app.core.data.capture.CaptureStore(java.io.File(appContext.filesDir, "pending-captures")),
            scope = appScope,
            log = { android.util.Log.i("BScanCapture", it) },
        )
    }

    /** Finishes whatever the last run left half-stored. Called once, from the application. */
    fun startCaptureRecovery() {
        appScope.launch { captureSaver.start() }
    }

    val projectRepository: ProjectRepository by lazy {
        LocalProjectRepository(
            projectDao = database.projectDao(),
            fileManager = fileManager,
        )
    }
}
