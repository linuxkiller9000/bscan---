package com.scanfi.app.feature.camera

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
import com.scanfi.app.core.model.PageEdits
import com.scanfi.app.processing.FrameLuma
import com.scanfi.app.processing.Quad
import com.scanfi.app.processing.QuadDetector
import com.scanfi.app.processing.StabilityTracker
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.scanfi.app.R
import com.scanfi.app.core.data.repository.ProjectRepository
import com.scanfi.app.core.ui.components.BscanCard
import com.scanfi.app.core.ui.icons.BscanIcons
import com.scanfi.app.core.ui.theme.BscanThemeTokens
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
    captureSaver: com.scanfi.app.core.data.capture.CaptureSaver,
    preferencesStore: com.scanfi.app.core.data.preferences.PreferencesStore,
    /** The one place the camera asks where the page is. Model when installed, shipped detector otherwise. */
    boundary: com.scanfi.app.boundary.BoundaryRouter,
    projectId: String?,
    retakePageId: String?,
    onBack: () -> Unit,
    onFinished: (projectId: String) -> Unit,
    onImportFromGallery: () -> Unit,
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
    // The read queue lives in the application, so the camera asks it rather than keeping its own count.
    var pendingReads by remember { mutableIntStateOf(0) }
    var droppedReads by remember { mutableIntStateOf(0) }
    LaunchedEffect(captureSaver) {
        while (true) {
            pendingReads = captureSaver.pendingReads()
            droppedReads = captureSaver.droppedReads()
            kotlinx.coroutines.delay(500)
        }
    }
    // Two different waits, kept apart: the camera writing the photo to disk, and the work that follows it.
    // Only the first one is allowed to hold the shutter; the rest runs on a queue so the next page can be
    // shot while the last one is still being saved.
    var isCapturing by remember { mutableStateOf(false) }
    // Queued and in-flight shots live in the application, so they survive this screen and a killed process.
    val pendingSaves by captureSaver.pending.collectAsState()
    val saveFailures by captureSaver.failures.collectAsState()
    val sessionKey = remember { UUID.randomUUID().toString() }
    var errorText by remember { mutableStateOf<String?>(null) }
    var hintText by remember { mutableStateOf<String?>(null) }
    var liveGuidance by remember { mutableStateOf<com.scanfi.app.processing.CropReason?>(null) }
    // What the last analysed frame found: two pages for an open book, one for a page, a guess when unsure.
    var livePages by remember { mutableStateOf<List<Quad>>(emptyList()) }
    var liveProposal by remember { mutableStateOf<Quad?>(null) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var flashMode by remember { mutableIntStateOf(ImageCapture.FLASH_MODE_OFF) }
    var hasFlash by remember { mutableStateOf(false) }

    val prefs by preferencesStore.preferences.collectAsState()
    val autoCapture = prefs.autoCapture
    // Read inside the analyser, which outlives recompositions: without this it would keep the value captured when
    // the camera opened, and turning auto-capture off would not stop it.
    val autoCaptureNow = androidx.compose.runtime.rememberUpdatedState(autoCapture)
    val tracker = remember { StabilityTracker() }
    var live by remember { mutableStateOf(StabilityTracker.State(null, 0f, false)) }
    var frameAspect by remember { mutableStateOf(3f / 4f) }
    var lastFrameMs by remember { mutableLongStateOf(0L) }
    // One page at a time: a 64x64 difference decides when the page has stopped moving, with no model involved.
    val turnGate = remember { com.scanfi.app.processing.PageTurnGate() }
    // The model is single-flight. A frame that arrives while it is busy is dropped, not queued, so the outline
    // trails the page by about a fifth of a second instead of falling further and further behind it.
    val detecting = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    val mainHandler = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    // capture() is declared below the analyser, so the analyser reaches it through this holder rather than a
    // forward reference that Kotlin will not compile.
    val captureRef = remember { java.util.concurrent.atomic.AtomicReference<() -> Unit>({}) }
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
                    frameAspect = gray.width.toFloat() / gray.height
                    val turn = turnGate.sample(gray.data, gray.width, gray.height, now)
                    if (!detecting.getAndSet(true)) {
                        try {
                            // Always the newest frame: the one in hand right now, never one queued before it.
                            val answer = boundary.detect(gray.data, gray.width, gray.height)
                            val found = (answer as? com.scanfi.app.boundary.BoundaryResult.Found)?.pages.orEmpty()
                            livePages = found.map { it.quad }
                            // Nothing is drawn as a proposal any more: a provider either stands behind its corners
                            // or it says it cannot see the page. A guess on screen teaches distrust of the outline.
                            liveProposal = null
                            // Why this shot may not come out right, in one line he can act on. Null when it is fine.
                            liveGuidance = (answer as? com.scanfi.app.boundary.BoundaryResult.Unsure)?.reason
                            live = tracker.update(unionOf(livePages), now)
                            // The gate opened on this very frame and the model has just run on it, so the captured
                            // quad is at most one frame old instead of a second old.
                            if (turn.captureNow && autoCaptureNow.value && livePages.isNotEmpty() && !isCapturing) {
                                mainHandler.post { if (!isCapturing) captureRef.get()() }
                            }
                        } finally {
                            detecting.set(false)
                        }
                    }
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

    fun capture() {
        if (isCapturing) return
        val pages = livePages.take(2)
        val guess = liveProposal?.takeIf { it.isValid() }
        val pageQuad = pages.firstOrNull()?.takeIf { it.isValid() } ?: guess
        tracker.markCaptured()
        turnGate.markCaptured()
        isCapturing = true
        val shotAt = android.os.SystemClock.elapsedRealtime()
        errorText = null
        hintText = if (pages.size == 1 && guess != null) context.getString(R.string.cam_crop_guess) else null
        val photo = captureSaver.newPhotoFile()
        imageCapture.takePicture(
            ImageCapture.OutputFileOptions.Builder(photo).build(),
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    // The photo is on disk, so the next page can be shot now. Storing it is the application's
                    // job from here: it survives this screen, and a killed process finishes it on next launch.
                    isCapturing = false
                    val shotMs = android.os.SystemClock.elapsedRealtime() - shotAt
                    android.util.Log.i("BScanCapture", "camera ${shotMs}ms")
                    com.scanfi.app.core.diagnostics.TimingRing.record("camera", shotMs)
                    capturedCount++
                    captureSaver.submit(
                        com.scanfi.app.core.data.capture.CaptureRecord(
                            id = UUID.randomUUID().toString(),
                            photoPath = photo.absolutePath,
                            projectId = projectId,
                            sessionKey = sessionKey,
                            retakePageId = retakePageId,
                            crop = pageQuad?.pts?.copyOf(),
                            spread = if (pages.size == 2) pages.map { it.pts.copyOf() } else emptyList(),
                            shotAt = System.currentTimeMillis(),
                        ),
                    )
                    if (retakePageId != null) onFinished(projectId.orEmpty())
                }

                override fun onError(exception: ImageCaptureException) {
                    photo.delete()
                    isCapturing = false
                    errorText = exception.localizedMessage ?: exception.toString()
                }
            },
        )
    }

    // Declared after the function it points at; the analyser above reaches it through the holder.
    captureRef.set { capture() }

    // The session's project exists once the first shot is stored; the Done button needs its id to open it.
    LaunchedEffect(pendingSaves, currentProjectId) {
        if (currentProjectId == null && pendingSaves == 0) currentProjectId = captureSaver.projectFor(sessionKey)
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
                // Auto capture lives in the analyser now, on PageTurnGate: one mechanism, so the setting and the
                // gate cannot disagree about when a page is ready.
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
                    // One short line, and only when the app is not sure. It stays on screen while he frames the shot,
                    // so a retake is just moving the phone rather than hunting through a menu.
                    (liveGuidance?.let { stringResource(guidanceText(it)) } ?: hintText)?.let {
                        Text(it, color = Color(0xFFCBD5E1), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
                    }
                    if (saveFailures > 0) {
                        Text(
                            stringResource(R.string.cam_save_failed, saveFailures),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.labelSmall,
                            textAlign = TextAlign.Center,
                        )
                    }
                    if (pendingSaves > 0) {
                        Text(
                            stringResource(R.string.cam_saving_pages, pendingSaves),
                            color = Color(0xFFCBD5E1),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    // Reading happens in the background while he keeps shooting. Without this line the work was
                    // invisible, and "nothing got read while I was taking photos" was the honest impression.
                    if (pendingReads > 0) {
                        Text(
                            pluralStringResource(R.plurals.cam_reading_pages, pendingReads, pendingReads),
                            color = Color(0xFFCBD5E1),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    if (droppedReads > 0) {
                        Text(
                            pluralStringResource(R.plurals.cam_read_later_pages, droppedReads, droppedReads),
                            color = Color(0xFFCBD5E1),
                            style = MaterialTheme.typography.labelSmall,
                            textAlign = TextAlign.Center,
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
                        Box(Modifier.width(96.dp))
                    }
                    // The next step, full width and impossible to miss. Before this the only way on was a small
                    // button in the corner that appeared after the save finished, which read as the app stopping
                    // dead the moment it had found the page.
                    if (retakePageId == null && capturedCount > 0) {
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = { currentProjectId?.let(onFinished) },
                            enabled = !isCapturing && pendingSaves == 0 && currentProjectId != null,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.cam_review_pages, capturedCount))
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

/** The one line the camera shows for a reason it is not sure about. */
private fun guidanceText(reason: com.scanfi.app.processing.CropReason): Int = when (reason) {
    com.scanfi.app.processing.CropReason.TOO_DARK -> com.scanfi.app.R.string.cam_guide_dark
    com.scanfi.app.processing.CropReason.PAGE_OUT_OF_FRAME -> com.scanfi.app.R.string.cam_guide_out_of_frame
    com.scanfi.app.processing.CropReason.FACING_PAGE -> com.scanfi.app.R.string.cam_guide_facing_page
    com.scanfi.app.processing.CropReason.FIT_THE_PAGE -> com.scanfi.app.R.string.cam_guide_fit_page
    com.scanfi.app.processing.CropReason.MOVE_CLOSER -> com.scanfi.app.R.string.cam_guide_closer
    com.scanfi.app.processing.CropReason.HOLD_FLATTER -> com.scanfi.app.R.string.cam_guide_flatter
}
