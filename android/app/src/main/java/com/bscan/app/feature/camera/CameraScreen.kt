package com.bscan.app.feature.camera

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import android.view.OrientationEventListener
import android.view.Surface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableLongStateOf
import kotlinx.coroutines.flow.first
import com.bscan.app.core.model.PageEdits
import com.bscan.app.processing.FrameLuma
import com.bscan.app.processing.Quad
import com.bscan.app.processing.QuadDetector
import com.bscan.app.processing.StabilityTracker
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.bscan.app.R
import com.bscan.app.core.data.repository.ProjectRepository
import com.bscan.app.core.ui.components.BscanCard
import com.bscan.app.core.ui.icons.BscanIcons
import com.bscan.app.core.ui.theme.BscanThemeTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * CameraX scanner. Every capture is written straight into a project (new one on the first shot,
 * or [projectId] when adding pages). With [retakePageId] it replaces that page's original and returns.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CameraScreen(
    repository: ProjectRepository,
    pageRenderer: com.bscan.app.processing.PageRenderer,
    preferencesStore: com.bscan.app.core.data.preferences.PreferencesStore,
    projectId: String?,
    retakePageId: String?,
    onBack: () -> Unit,
    onFinished: (projectId: String) -> Unit,
    onImportFromGallery: () -> Unit,
    /** Called with (projectId, pageId) when a page has been captured, so it can be read in the background. */
    onPageReady: (String, String) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val scope = rememberCoroutineScope()
    val extended = BscanThemeTokens.extendedColors

    val hasCameraHardware = remember {
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
    }
    var hasCameraPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var hasRequestedPermission by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasRequestedPermission = true
        hasCameraPermission = granted
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        hasCameraPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    }
    val permanentlyDenied = !hasCameraPermission && hasRequestedPermission && activity != null &&
        !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.CAMERA)

    var currentProjectId by remember { mutableStateOf(projectId) }
    var capturedCount by remember { mutableIntStateOf(0) }
    // Two different waits, kept apart: the camera writing the photo to disk, and the work that follows it.
    // Only the first one is allowed to hold the shutter; the rest runs on a queue so the next page can be
    // shot while the last one is still being saved.
    var isCapturing by remember { mutableStateOf(false) }
    var pendingSaves by remember { mutableIntStateOf(0) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var hintText by remember { mutableStateOf<String?>(null) }
    // What the last analysed frame found: two pages for an open book, one for a page, a guess when unsure.
    var livePages by remember { mutableStateOf<List<Quad>>(emptyList()) }
    var liveProposal by remember { mutableStateOf<Quad?>(null) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var flashMode by remember { mutableIntStateOf(ImageCapture.FLASH_MODE_OFF) }
    var hasFlash by remember { mutableStateOf(false) }

    val prefs by preferencesStore.preferences.collectAsState()
    val autoCapture = prefs.autoCapture
    val tracker = remember { StabilityTracker() }
    var live by remember { mutableStateOf(StabilityTracker.State(null, 0f, false)) }
    var frameAspect by remember { mutableStateOf(3f / 4f) }
    var lastFrameMs by remember { mutableLongStateOf(0L) }
    val ratio43 = remember {
        ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY).build()
    }
    val imageCapture = remember {
        ImageCapture.Builder()
            .setResolutionSelector(ratio43)
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .build()
    }
    val analysisExecutor = remember { java.util.concurrent.Executors.newSingleThreadExecutor() }
    DisposableEffect(Unit) { onDispose { analysisExecutor.shutdown() } }
    val imageAnalysis = remember {
        ImageAnalysis.Builder()
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                    .setResolutionStrategy(ResolutionStrategy(android.util.Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
                    .build(),
            )
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
    }
    LaunchedEffect(imageAnalysis) {
        imageAnalysis.setAnalyzer(analysisExecutor) { proxy ->
            try {
                val now = android.os.SystemClock.elapsedRealtime()
                if (now - lastFrameMs >= 140L) {
                    lastFrameMs = now
                    val plane = proxy.planes[0]
                    val buf = plane.buffer
                    val bytes = ByteArray(buf.remaining()).also { buf.get(it) }
                    val gray = FrameLuma.downscaleUpright(bytes, plane.rowStride, proxy.width, proxy.height, proxy.imageInfo.rotationDegrees)
                    val det = QuadDetector.detectAll(gray.data, gray.width, gray.height)
                    livePages = if (det.isProposal) emptyList() else det.pages
                    liveProposal = if (det.isProposal) det.pages.firstOrNull() else null
                    val st = tracker.update(unionOf(livePages), now)
                    frameAspect = gray.width.toFloat() / gray.height
                    live = st
                }
            } catch (_: Throwable) {
                // A bad frame must never crash the camera; the next frame will try again.
            } finally {
                proxy.close()
            }
        }
    }
    var camera by remember { mutableStateOf<Camera?>(null) }

    // Keep captures upright regardless of how the phone is held.
    DisposableEffect(context) {
        val listener = object : OrientationEventListener(context) {
            override fun onOrientationChanged(orientation: Int) {
                if (orientation == ORIENTATION_UNKNOWN) return
                val rot = when (orientation) {
                    in 45..134 -> Surface.ROTATION_270
                    in 135..224 -> Surface.ROTATION_180
                    in 225..314 -> Surface.ROTATION_90
                    else -> Surface.ROTATION_0
                }
                imageCapture.targetRotation = rot
                imageAnalysis.targetRotation = rot
            }
        }
        if (listener.canDetectOrientation()) listener.enable()
        onDispose { listener.disable() }
    }

    /**
     * One photo of an open book becomes two pages: each half is cropped out of the same capture and stored
     * as its own page, so neither page shares a file with the other.
     */
    suspend fun addSpreadPages(file: File, quads: List<Quad>) {
        try {
            val bmp = pageRenderer.decodeOriented(file.absolutePath, 3200)
            val crops = quads.take(2).map { q ->
                val cut = pageRenderer.perspectiveCrop(bmp, q)
                val out = File(context.cacheDir, "capture-${UUID.randomUUID()}.jpg")
                java.io.FileOutputStream(out).use { cut.compress(Bitmap.CompressFormat.JPEG, 95, it) }
                cut.recycle()
                out
            }
            bmp.recycle()
            crops.forEach { f ->
                repository.addCapturedPageWithId(currentProjectId, f).fold(
                    onSuccess = { added ->
                        currentProjectId = added.projectId
                        capturedCount++
                        onPageReady(added.projectId, added.pageId)
                    },
                    onFailure = { errorText = it.localizedMessage ?: it.toString() },
                )
            }
        } catch (t: Throwable) {
            errorText = t.localizedMessage ?: t.toString()
        } finally {
            file.delete()
        }
    }

    /** One photo waiting to be stored: the file the camera wrote, and what was on screen when it was shot. */
    data class CaptureJob(
        val file: File,
        val pages: List<Quad>,
        val guess: Quad?,
        val retakePageId: String?,
        val shotAt: Long,
    )

    /**
     * Stage timings of the scan loop under one tag: what the camera took to write the photo, what storing
     * the page cost, and how long the shutter was held. Read them off the phone instead of guessing.
     */
    fun logTiming(stage: String, ms: Long) {
        android.util.Log.i("BScanCapture", "$stage ${ms}ms")
    }

    /**
     * Stores one capture. Runs on the save queue, one at a time and in the order the photos were taken, so
     * page order matches the order he shot them and only one full-size bitmap is ever in memory.
     */
    suspend fun saveCapture(job: CaptureJob) {
        val startedAt = android.os.SystemClock.elapsedRealtime()
        val pageQuad = job.pages.firstOrNull()?.takeIf { it.isValid() } ?: job.guess
        val retake = job.retakePageId
        if (retake != null) {
            repository.retakePage(retake, job.file).fold(
                onSuccess = {
                    if (pageQuad != null) repository.updateEdits(retake, PageEdits(crop = pageQuad))
                    onFinished(projectId.orEmpty())
                    onPageReady(projectId.orEmpty(), retake)
                },
                onFailure = { errorText = it.localizedMessage ?: it.toString() },
            )
            return
        }
        if (job.pages.size == 2) {
            addSpreadPages(job.file, job.pages)
            return
        }
        repository.addCapturedPageWithId(currentProjectId, job.file).fold(
            onSuccess = { added ->
                currentProjectId = added.projectId
                capturedCount++
                if (pageQuad != null) {
                    // Save the outline the user saw as this page's crop; the editor can still adjust it.
                    runCatching { repository.updateEdits(added.pageId, PageEdits(crop = pageQuad)) }
                }
                onPageReady(added.projectId, added.pageId)
                if (job.guess != null) hintText = context.getString(R.string.cam_crop_guess)
            },
            onFailure = { errorText = it.localizedMessage ?: it.toString() },
        )
        logTiming("store", android.os.SystemClock.elapsedRealtime() - startedAt)
    }

    val saveQueue = remember { Channel<CaptureJob>(Channel.UNLIMITED) }
    LaunchedEffect(Unit) {
        for (job in saveQueue) {
            try {
                withContext(Dispatchers.Default) { saveCapture(job) }
            } catch (t: Throwable) {
                errorText = t.localizedMessage ?: t.toString()
            } finally {
                pendingSaves = (pendingSaves - 1).coerceAtLeast(0)
            }
        }
    }

    fun capture() {
        if (isCapturing) return
        val pages = livePages.take(2)
        val guess = liveProposal?.takeIf { it.isValid() }
        tracker.markCaptured()
        isCapturing = true
        val shotAt = android.os.SystemClock.elapsedRealtime()
        errorText = null
        hintText = null
        val temp = File(context.cacheDir, "capture-${UUID.randomUUID()}.jpg")
        imageCapture.takePicture(
            ImageCapture.OutputFileOptions.Builder(temp).build(),
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    // The photo is on disk, so the next page can be shot now. Everything after this point
                    // (copy, thumbnail, database, OCR handoff) happens on the queue, behind the viewfinder.
                    isCapturing = false
                    logTiming("camera", android.os.SystemClock.elapsedRealtime() - shotAt)
                    pendingSaves++
                    if (saveQueue.trySend(CaptureJob(temp, pages, guess, retakePageId, shotAt)).isFailure) {
                        temp.delete()
                        pendingSaves = (pendingSaves - 1).coerceAtLeast(0)
                        errorText = context.getString(R.string.cam_error_generic, "save queue closed")
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    temp.delete()
                    isCapturing = false
                    errorText = exception.localizedMessage ?: exception.toString()
                }
            },
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = Color.Black,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.camera_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.nav_back))
                    }
                },
                actions = {
                    if (hasCameraPermission) {
                        TextButton(onClick = { preferencesStore.setAutoCapture(!autoCapture) }) {
                            Text(stringResource(if (autoCapture) R.string.cam_auto_on else R.string.cam_auto_off))
                        }
                    }
                    if (hasFlash && hasCameraPermission) {
                        TextButton(onClick = {
                            flashMode = when (flashMode) {
                                ImageCapture.FLASH_MODE_OFF -> ImageCapture.FLASH_MODE_AUTO
                                ImageCapture.FLASH_MODE_AUTO -> ImageCapture.FLASH_MODE_ON
                                else -> ImageCapture.FLASH_MODE_OFF
                            }
                            imageCapture.flashMode = flashMode
                        }) {
                            Text(
                                when (flashMode) {
                                    ImageCapture.FLASH_MODE_ON -> stringResource(R.string.cam_flash_on)
                                    ImageCapture.FLASH_MODE_AUTO -> stringResource(R.string.cam_flash_auto)
                                    else -> stringResource(R.string.cam_flash_off)
                                },
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                ),
            )
        },
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding)) {
            val cameraUsable = hasCameraHardware && hasCameraPermission && cameraError == null
            if (cameraUsable) {
                val lifecycleOwner = LocalLifecycleOwner.current
                val previewView = remember {
                    PreviewView(context).apply {
                        scaleType = PreviewView.ScaleType.FIT_CENTER
                        // COMPATIBLE draws the preview as a TextureView inside the view hierarchy. With the
                        // default PERFORMANCE mode the preview is a SurfaceView that punches a hole through
                        // the window, so the Compose overlay (page outline, hints) is never visible on top of it.
                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    }
                }
                LaunchedEffect(lifecycleOwner) {
                    val providerFuture = ProcessCameraProvider.getInstance(context)
                    providerFuture.addListener({
                        try {
                            val provider = providerFuture.get()
                            val preview = Preview.Builder().setResolutionSelector(ratio43).build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                            provider.unbindAll()
                            val bound = provider.bindToLifecycle(
                                lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageCapture, imageAnalysis,
                            )
                            camera = bound
                            hasFlash = bound.cameraInfo.hasFlashUnit()
                        } catch (t: Throwable) {
                            cameraError = t.localizedMessage ?: t.javaClass.simpleName
                        }
                    }, ContextCompat.getMainExecutor(context))
                }
                AndroidView(
                    factory = { previewView },
                    modifier = Modifier.fillMaxSize().clickable(
                        indication = null,
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    ) { },
                )
                DocumentOutline(live, frameAspect, autoCapture)
                // Auto capture: page held still long enough, setting on, nothing saving, not a gallery/permission state.
                LaunchedEffect(live.isStable, autoCapture, isCapturing, pendingSaves) {
                    if (autoCapture && live.isStable && !isCapturing && pendingSaves < 2 && camera != null) capture()
                }
                // Tap to focus, handled on the view so coordinates are in preview space.
                DisposableEffect(previewView, camera) {
                    previewView.setOnTouchListener { v, event ->
                        if (event.action == android.view.MotionEvent.ACTION_UP) {
                            camera?.let { cam ->
                                val point = previewView.meteringPointFactory.createPoint(event.x, event.y)
                                cam.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(point).build())
                            }
                            v.performClick()
                        }
                        true
                    }
                    onDispose { previewView.setOnTouchListener(null) }
                }
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding()
                        .background(Color(0x99000000)).padding(vertical = 14.dp, horizontal = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (retakePageId != null) {
                        Text(stringResource(R.string.cam_retake_banner), color = Color.White, style = MaterialTheme.typography.labelMedium)
                    } else {
                        Text(stringResource(R.string.cam_tap_focus), color = Color(0xFFCBD5E1), style = MaterialTheme.typography.labelSmall)
                    }
                    errorText?.let {
                        Text(stringResource(R.string.cam_error_generic, it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
                    }
                    hintText?.let {
                        Text(it, color = Color(0xFFCBD5E1), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
                    }
                    if (pendingSaves > 0) {
                        Text(
                            stringResource(R.string.cam_saving_pages, pendingSaves),
                            color = Color(0xFFCBD5E1),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Box(Modifier.width(96.dp)) {
                            OutlinedButton(onClick = onImportFromGallery, enabled = !isCapturing && pendingSaves == 0, shape = MaterialTheme.shapes.small) {
                                Icon(BscanIcons.PhotoLibrary, contentDescription = stringResource(R.string.action_import_photos), modifier = Modifier.size(20.dp))
                            }
                        }
                        Box(
                            Modifier.size(72.dp).clip(CircleShape).border(4.dp, Color.White, CircleShape).padding(6.dp)
                                .clip(CircleShape).background(if (isCapturing) Color.Gray else Color.White)
                                .clickable(enabled = !isCapturing, onClickLabel = stringResource(R.string.cam_capture)) { capture() },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isCapturing) CircularProgressIndicator(Modifier.size(28.dp), color = Color.Black, strokeWidth = 3.dp)
                        }
                        Box(Modifier.width(96.dp), contentAlignment = Alignment.CenterEnd) {
                            if (retakePageId == null && capturedCount > 0) {
                                Button(onClick = { currentProjectId?.let(onFinished) }, enabled = !isCapturing && pendingSaves == 0, shape = MaterialTheme.shapes.small) {
                                    Text("${stringResource(R.string.cam_done)} ($capturedCount)")
                                }
                            }
                        }
                    }
                }
            } else {
                Column(
                    Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    BscanCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            Modifier.fillMaxWidth().padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(BscanIcons.Camera, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
                            val title = when {
                                !hasCameraHardware -> stringResource(R.string.cam_unavailable_title)
                                cameraError != null -> stringResource(R.string.cam_unavailable_title)
                                else -> stringResource(R.string.camera_permission_title)
                            }
                            val body = when {
                                !hasCameraHardware -> stringResource(R.string.cam_unavailable_body)
                                cameraError != null -> stringResource(R.string.cam_error_generic, cameraError.orEmpty())
                                permanentlyDenied -> stringResource(R.string.camera_permission_denied_permanently)
                                else -> stringResource(R.string.camera_permission_rationale)
                            }
                            Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
                            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                            if (hasCameraHardware && !hasCameraPermission) {
                                Button(
                                    onClick = {
                                        if (permanentlyDenied) {
                                            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
                                        } else permissionLauncher.launch(Manifest.permission.CAMERA)
                                    },
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(if (permanentlyDenied) stringResource(R.string.camera_permission_settings) else stringResource(R.string.camera_permission_grant))
                                }
                            }
                            if (cameraError != null) {
                                OutlinedButton(onClick = { cameraError = null }, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) {
                                    Text(stringResource(R.string.action_retry))
                                }
                            }
                            OutlinedButton(
                                onClick = onImportFromGallery,
                                shape = MaterialTheme.shapes.small,
                                border = BorderStroke(1.dp, extended.borderStrong),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(BscanIcons.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.camera_use_import_instead))
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}


/** Draws the detected page outline over the (letterboxed) preview, and a hint while it settles. */
@Composable
private fun DocumentOutline(live: StabilityTracker.State, frameAspect: Float, autoCapture: Boolean) {
    val quad = live.quad
    val color = if (live.isStable) Color(0xFF34D399) else Color(0xFF38BDF8)
    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
        if (quad == null) return@Canvas
        // The preview is FIT_CENTER: the frame fills the view on its limiting side and is centred.
        val vw = size.width; val vh = size.height
        val scale = minOf(vw / frameAspect, vh) // frame height in px when width = height * aspect
        val fh = scale; val fw = scale * frameAspect
        val ox = (vw - fw) / 2f; val oy = (vh - fh) / 2f
        fun pt(i: Int) = androidx.compose.ui.geometry.Offset(ox + quad.x(i) * fw, oy + quad.y(i) * fh)
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(pt(0).x, pt(0).y); lineTo(pt(1).x, pt(1).y); lineTo(pt(2).x, pt(2).y); lineTo(pt(3).x, pt(3).y); close()
        }
        drawPath(path, color.copy(alpha = 0.18f))
        drawPath(path, color, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 4.dp.toPx()))
        for (i in 0 until 4) drawCircle(color, radius = 7.dp.toPx(), center = pt(i))
    }
    if (quad != null) {
        Box(Modifier.fillMaxSize().padding(top = 8.dp), contentAlignment = Alignment.TopCenter) {
            Text(
                text = stringResource(
                    if (live.isStable) R.string.cam_page_found
                    else if (autoCapture) R.string.cam_hold_still else R.string.cam_page_found,
                ),
                color = Color.White,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.background(Color(0x99000000), MaterialTheme.shapes.small).padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    } else {
        Box(Modifier.fillMaxSize().padding(top = 8.dp), contentAlignment = Alignment.TopCenter) {
            Text(
                text = stringResource(R.string.cam_no_page),
                color = Color(0xFFCBD5E1),
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.background(Color(0x66000000), MaterialTheme.shapes.small).padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

/** Bounding outline of what was found, so the overlay and the hold-still logic see the whole book. */
private fun unionOf(pages: List<Quad>): Quad? {
    if (pages.isEmpty()) return null
    if (pages.size == 1) return pages[0]
    var minX = 1f; var minY = 1f; var maxX = 0f; var maxY = 0f
    for (q in pages) for (i in 0 until 4) {
        minX = minOf(minX, q.x(i)); maxX = maxOf(maxX, q.x(i))
        minY = minOf(minY, q.y(i)); maxY = maxOf(maxY, q.y(i))
    }
    return Quad(floatArrayOf(minX, minY, maxX, minY, maxX, maxY, minX, maxY))
}
