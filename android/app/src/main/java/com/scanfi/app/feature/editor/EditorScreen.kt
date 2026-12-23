package com.scanfi.app.feature.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scanfi.app.R
import com.scanfi.app.core.model.ScanFilter
import com.scanfi.app.core.ui.icons.BscanIcons
import com.scanfi.app.processing.Quad
import kotlin.math.hypot

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun EditorScreen(
    viewModel: EditorViewModel,
    onBack: () -> Unit,
    /** Opens another page of the same project, after saving this one. */
    onOpenPage: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val ui by viewModel.state.collectAsStateWithLifecycle()
    val noEdges = stringResource(R.string.edit_detect_none)
    val cropGuess = stringResource(R.string.edit_crop_guess)
    var showOriginal by remember { mutableStateOf(false) }
    var confirmSplit by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            EditorTopBar(
                canUndo = ui.canUndo && !ui.busy,
                canAct = !ui.busy && ui.page != null && ui.mode == EditorMode.PREVIEW,
                onBack = onBack,
                onUndo = { viewModel.undo() },
                canUndoSplit = ui.splitUndoAvailable && !ui.busy,
                onUndoSplit = { viewModel.undoSplit() },
                onSplit = { confirmSplit = true },
                onApply = { viewModel.save(onBack) },
            )
        },
    ) { inner ->
        if (ui.loading) {
            Box(Modifier.fillMaxSize().padding(inner), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        if (confirmSplit) {
            var cutAt by remember { mutableFloatStateOf(0.5f) }
            SplitDialog(
                cutAt = cutAt,
                // The preview he is looking at, rotation and all, so the line is on the page as he sees it.
                preview = ui.preview ?: ui.base,
                crop = ui.cropDraft,
                rotationDegrees = ui.edits.rotationDegrees,
                onCutChange = { cutAt = it },
                onConfirm = {
                    confirmSplit = false
                    viewModel.splitInTwo(onBack, cutAt)
                },
                onDismiss = { confirmSplit = false },
            )
        }
        val base = ui.base
        if (base == null) {
            Box(Modifier.fillMaxSize().padding(inner).padding(24.dp), contentAlignment = Alignment.Center) {
                Text(ui.messageRes?.let { stringResource(it) } ?: ui.message ?: stringResource(R.string.preview_load_error), color = MaterialTheme.colorScheme.error)
            }
            return@Scaffold
        }
        Column(Modifier.fillMaxSize().padding(inner)) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                if (ui.mode == EditorMode.CROP) {
                    CropOverlay(
                        bitmap = base,
                        quad = ui.cropDraft,
                        onQuadChange = viewModel::setCropDraft,
                        modifier = Modifier.fillMaxSize().padding(12.dp),
                    )
                } else {
                    val shown = if (showOriginal) base else (ui.preview ?: base)
                    Image(
                        bitmap = shown.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().padding(12.dp),
                    )
                }
                if (ui.busy) CircularProgressIndicator(Modifier.align(Alignment.TopEnd).padding(16.dp).size(28.dp), strokeWidth = 3.dp)
                // Walking the chapter: on the image, at the edges, where a page turn belongs. In the top bar
                // these two arrows were what squeezed the title off the screen.
                if (onOpenPage != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth().align(Alignment.Center),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        PageArrow(
                            enabled = ui.previousPageId != null && !ui.busy,
                            forward = false,
                            contentDescription = stringResource(R.string.edit_previous_page),
                            onClick = { ui.previousPageId?.let { viewModel.saveThenOpen(it, onOpenPage) } },
                        )
                        PageArrow(
                            enabled = ui.nextPageId != null && !ui.busy,
                            forward = true,
                            contentDescription = stringResource(R.string.edit_next_page),
                            onClick = { ui.nextPageId?.let { viewModel.saveThenOpen(it, onOpenPage) } },
                        )
                    }
                }
            }
            Column(
                // In crop mode the controls are few, and every dp they take is a dp the page does not get: on a
                // 360dp phone the page was shrinking into a small box, which is what makes a corner hard to drag.
                Modifier.fillMaxWidth()
                    .heightIn(max = if (ui.mode == EditorMode.CROP) 210.dp else 300.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                (ui.messageRes?.let { stringResource(it) } ?: ui.message)?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = viewModel::clearMessage) { Text(stringResource(R.string.action_dismiss)) }
                }
                if (ui.mode == EditorMode.CROP) {
                    Text(stringResource(R.string.edit_crop_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(enabled = !ui.busy, onClick = { viewModel.autoDetect(noEdges, cropGuess) }) { Text(stringResource(R.string.edit_auto_detect)) }
                        OutlinedButton(onClick = viewModel::resetCrop) { Text(stringResource(R.string.edit_crop_reset)) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(enabled = ui.cropDraft.isValid(), onClick = viewModel::applyCrop) { Text(stringResource(R.string.action_save)) }
                        OutlinedButton(onClick = { viewModel.setMode(EditorMode.PREVIEW) }) { Text(stringResource(R.string.action_cancel)) }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = { viewModel.setMode(EditorMode.CROP) }) {
                            Icon(BscanIcons.Crop, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text(stringResource(R.string.edit_mode_crop))
                        }
                        // After fixing a crop this is the one thing he wants: the text of this page again,
                        // without waiting for the whole project.
                        OutlinedButton(enabled = !ui.busy, onClick = viewModel::readText) {
                            Text(stringResource(R.string.editor_read_again))
                        }
                        OutlinedButton(onClick = { viewModel.edit { it.rotatedLeft() } }) { Text("⟲") }
                        OutlinedButton(onClick = { viewModel.edit { it.rotatedRight() } }) { Text("⟳") }
                        Box(
                            Modifier.pointerInput(Unit) {
                                detectTapGestures(onPress = { showOriginal = true; tryAwaitRelease(); showOriginal = false })
                            },
                        ) { OutlinedButton(onClick = {}) { Text(stringResource(R.string.edit_compare_hold)) } }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.edit_dewarp), style = MaterialTheme.typography.titleSmall)
                            Text(stringResource(R.string.edit_dewarp_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = ui.edits.aiDewarp, enabled = !ui.busy, onCheckedChange = viewModel::setDewarp)
                    }
                    // Four chips no longer fit one row on a 360dp phone; they wrap instead of running off the edge.
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChipFor(ScanFilter.ORIGINAL, R.string.edit_filter_original, ui.edits.filter) { f -> viewModel.edit { it.copy(filter = f) } }
                        FilterChipFor(ScanFilter.GRAYSCALE, R.string.edit_filter_gray, ui.edits.filter) { f -> viewModel.edit { it.copy(filter = f) } }
                        FilterChipFor(ScanFilter.BLACK_WHITE, R.string.edit_filter_bw, ui.edits.filter) { f -> viewModel.edit { it.copy(filter = f) } }
                        FilterChipFor(ScanFilter.CLEAN_PAPER, R.string.edit_filter_clean, ui.edits.filter) { f -> viewModel.edit { it.copy(filter = f) } }
                    }
                    Text(stringResource(R.string.edit_brightness), style = MaterialTheme.typography.labelMedium)
                    Slider(value = ui.edits.brightness, onValueChange = { v -> viewModel.edit { it.copy(brightness = v) } }, valueRange = -0.4f..0.4f)
                    Text(stringResource(R.string.edit_contrast), style = MaterialTheme.typography.labelMedium)
                    Slider(value = ui.edits.contrast, onValueChange = { v -> viewModel.edit { it.copy(contrast = v) } }, valueRange = 0.6f..2f)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.edit_original_safe), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick = viewModel::resetAll) { Text(stringResource(R.string.edit_reset_all)) }
                    }
                }
            }
        }
    }
}

/**
 * A page turn, drawn over the image. Round and half transparent so the page stays visible underneath, and
 * large enough to hit without aiming.
 */
@Composable
private fun PageArrow(
    enabled: Boolean,
    forward: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val background = if (enabled) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    }
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .padding(horizontal = 8.dp)
            .size(44.dp)
            .clip(CircleShape)
            .background(background),
    ) {
        Icon(
            imageVector = if (forward) Icons.AutoMirrored.Outlined.ArrowForward else Icons.AutoMirrored.Outlined.ArrowBack,
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.onPrimary,
        )
    }
}

@Composable
private fun FilterChipFor(value: ScanFilter, label: Int, current: ScanFilter, onPick: (ScanFilter) -> Unit) {
    FilterChip(selected = current == value, onClick = { onPick(value) }, label = { Text(stringResource(label)) })
}


/** Image with four draggable corner handles. The quad is in normalized image coordinates. */
@Composable
internal fun CropOverlay(
    bitmap: android.graphics.Bitmap,
    quad: Quad,
    onQuadChange: (Quad) -> Unit,
    modifier: Modifier = Modifier,
) {
    var dragIndex by remember { mutableStateOf(-1) }
    var boxSize by remember { mutableStateOf(Size.Zero) }
    val density = LocalContext.current.resources.displayMetrics.density
    val handleColor = MaterialTheme.colorScheme.primary
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(
            Modifier.fillMaxSize().pointerInput(quad.pts.toList(), bitmap) {
                val w = size.width.toFloat(); val h = size.height.toFloat()
                val rect = fitRect(bitmap.width, bitmap.height, w, h, inset = 20f * density)
                var current = quad
                detectDragGestures(
                    onDragStart = { pos ->
                        current = quad
                        // A finger is not a cursor: 56dp was tight enough that a thumb landing beside the dot did
                        // nothing at all, which reads as "dragging is broken". 120dp means a touch anywhere in
                        // the corner's quadrant grabs the nearest corner; the nearest one wins, so overlapping
                        // reach between two corners is harmless.
                        var best = -1; var bestD = 120f * density
                        for (i in 0 until 4) {
                            val px = rect.left + current.x(i) * rect.width; val py = rect.top + current.y(i) * rect.height
                            val d = hypot(pos.x - px, pos.y - py)
                            if (d < bestD) { bestD = d; best = i }
                        }
                        dragIndex = best
                    },
                    onDragEnd = { dragIndex = -1 },
                    onDragCancel = { dragIndex = -1 },
                ) { change, drag ->
                    if (dragIndex >= 0) {
                        change.consume()
                        val pts = current.pts.copyOf()
                        pts[dragIndex * 2] = (pts[dragIndex * 2] + drag.x / rect.width).coerceIn(0f, 1f)
                        pts[dragIndex * 2 + 1] = (pts[dragIndex * 2 + 1] + drag.y / rect.height).coerceIn(0f, 1f)
                        val moved = Quad(pts)
                        if (moved.isValid()) { current = moved; onQuadChange(moved) }
                    }
                }
            },
        ) {
            boxSize = size
            val rect = fitRect(bitmap.width, bitmap.height, size.width, size.height, inset = 20f * density)
            drawImage(bitmap.asImageBitmap(), dstOffset = androidx.compose.ui.unit.IntOffset(rect.left.toInt(), rect.top.toInt()), dstSize = androidx.compose.ui.unit.IntSize(rect.width.toInt(), rect.height.toInt()))
            val pts = (0 until 4).map { Offset(rect.left + quad.x(it) * rect.width, rect.top + quad.y(it) * rect.height) }
            val path = Path().apply { moveTo(pts[0].x, pts[0].y); for (i in 1..3) lineTo(pts[i].x, pts[i].y); close() }
            drawPath(path, handleColor.copy(alpha = 0.18f))
            drawPath(path, handleColor, style = Stroke(width = 3f * density))
            // Big enough to see under a thumb: the old 10dp dot was hard to find on a phone screen, and the
            // grab area around it is 120dp, so the dot is the only thing telling him where to put his finger.
            pts.forEachIndexed { i, p ->
                drawCircle(Color.White, radius = 19f * density, center = p)
                drawCircle(handleColor, radius = 16f * density, center = p)
            }
        }
    }
}

private data class FitRect(val left: Float, val top: Float, val width: Float, val height: Float)

private fun fitRect(iw: Int, ih: Int, bw: Float, bh: Float, inset: Float = 0f): FitRect {
    // The handles are drawn centred on the corners, so without an inset half of each one falls outside the canvas
    // and is clipped by the screen edge - which is exactly what his screenshot showed. The inset is the handle's
    // radius, so the whole circle stays inside while the page keeps every pixel it can.
    val usableW = (bw - inset * 2f).coerceAtLeast(1f)
    val usableH = (bh - inset * 2f).coerceAtLeast(1f)
    val scale = minOf(usableW / iw, usableH / ih)
    val w = iw * scale; val h = ih * scale
    return FitRect((bw - w) / 2f, (bh - h) / 2f, w, h)
}

/**
 * The editor's toolbar: back, the title, and the three actions that finish the page. The page arrows used to sit
 * here too, and on a 360dp phone that squeezed the title to a sliver - it wrapped into "Edi / t / od" down the
 * side of the screen. The arrows now sit over the image, where a page turn belongs.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EditorTopBar(
    canUndo: Boolean,
    canUndoSplit: Boolean,
    canAct: Boolean,
    onBack: () -> Unit,
    onUndo: () -> Unit,
    onUndoSplit: () -> Unit,
    onSplit: () -> Unit,
    onApply: () -> Unit,
) {
    TopAppBar(
        title = {
            Text(
                text = stringResource(R.string.edit_title),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.nav_back))
            }
        },
        actions = {
            EditorTopBarActions(canUndo = canUndo, canUndoSplit = canUndoSplit, canAct = canAct, onUndo = onUndo, onUndoSplit = onUndoSplit, onSplit = onSplit, onApply = onApply)
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
            titleContentColor = MaterialTheme.colorScheme.onBackground,
        ),
    )
}

/**
 * The editor's three actions, kept separate so a screenshot test can render them without a ViewModel.
 * Undo appears only when there is something to undo.
 */
@Composable
internal fun EditorTopBarActions(
    canUndo: Boolean,
    canUndoSplit: Boolean,
    canAct: Boolean,
    onUndo: () -> Unit,
    onUndoSplit: () -> Unit,
    onSplit: () -> Unit,
    onApply: () -> Unit,
) {
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        if (canUndo) {
            TextButton(onClick = onUndo) { Text(stringResource(R.string.edit_undo)) }
        }
        // Right after a cut: one press puts the page back together, without hunting through the menu.
        if (canUndoSplit) {
            TextButton(onClick = onUndoSplit) { Text(stringResource(R.string.edit_undo_cut)) }
        }
        // Short labels on purpose: on a 360dp phone the three actions plus the back arrow left the title two
        // letters wide. The long wording lives in the dialog, where there is room for it.
        TextButton(enabled = canAct, onClick = onSplit) { Text(stringResource(R.string.edit_action_cut)) }
        TextButton(enabled = canAct, onClick = onApply) { Text(stringResource(R.string.edit_action_save)) }
    }
}

/** What the cut dialog says. Rendered on its own in a screenshot test (the real dialog cannot be captured). */
@Composable
internal fun SplitConfirmText() {
    Text(stringResource(R.string.edit_split_confirm))
}

/**
 * The cut, and where it goes. The gutter of a real book is rarely in the middle - on the owner's own photos it
 * sits at about 78% of the page - so the position is his to set, with the middle as the starting point.
 */
/**
 * Where the cut segment is drawn, in the coordinates of the preview box: the two points the split will actually
 * cut between.
 *
 * A vertical line at a percentage is not the cut. The split takes the point a fraction along the top edge and the
 * point the same fraction along the bottom edge, and on a page photographed at an angle those two points are not
 * above one another - the cut is a slanted segment, and the crop is rectified afterwards. So the line is drawn
 * between the same two points the split uses, mapped through the same letterboxing as the image.
 */
internal fun cutSegment(
    boxWidth: Float,
    boxHeight: Float,
    imageWidth: Int,
    imageHeight: Int,
    crop: Quad?,
    cutAt: Float,
    rotationDegrees: Int = 0,
): FloatArray {
    val f = cutAt.coerceIn(0f, 1f)
    val base = crop ?: Quad.FULL
    // A page he has turned a quarter turn is cut across its crop, so the cut looks left/right on screen.
    val quarterTurn = ((rotationDegrees % 360) + 360) % 360 % 180 != 0
    val (firstHalf, _) = if (quarterTurn) base.splitHorizontally(f) else base.splitVertically(f)
    val ax = if (quarterTurn) firstHalf.x(3) else firstHalf.x(1)
    val ay = if (quarterTurn) firstHalf.y(3) else firstHalf.y(1)
    val bx = if (quarterTurn) firstHalf.x(2) else firstHalf.x(2)
    val by = if (quarterTurn) firstHalf.y(2) else firstHalf.y(2)
    // Crop coordinates are before the rotation; the preview shows the page after it, so the two points turn too.
    val rot = ((rotationDegrees % 360) + 360) % 360
    fun turn(x: Float, y: Float): Pair<Float, Float> = when (rot) {
        90 -> (1f - y) to x
        180 -> (1f - x) to (1f - y)
        270 -> y to (1f - x)
        else -> x to y
    }
    val (topX, topY) = turn(ax, ay)
    val (bottomX, bottomY) = turn(bx, by)
    if (imageWidth <= 0 || imageHeight <= 0) {
        return floatArrayOf(boxWidth * topX, boxHeight * topY, boxWidth * bottomX, boxHeight * bottomY)
    }
    val scale = minOf(boxWidth / imageWidth, boxHeight / imageHeight)
    val drawnW = imageWidth * scale
    val drawnH = imageHeight * scale
    val left = (boxWidth - drawnW) / 2f
    val top = (boxHeight - drawnH) / 2f
    return floatArrayOf(
        left + topX * drawnW, top + topY * drawnH,
        left + bottomX * drawnW, top + bottomY * drawnH,
    )
}

@Composable
internal fun SplitDialog(
    cutAt: Float,
    preview: android.graphics.Bitmap? = null,
    crop: Quad? = null,
    rotationDegrees: Int = 0,
    onCutChange: (Float) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.edit_split_two)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SplitConfirmText()
                if (preview != null) {
                    // The line is drawn on the page itself, so he can see where the cut lands instead of
                    // guessing from a percentage.
                    Box(modifier = Modifier.fillMaxWidth().height(180.dp)) {
                        androidx.compose.foundation.Image(
                            bitmap = preview.asImageBitmap(),
                            contentDescription = null,
                            contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                        androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
                            val seg = cutSegment(
                                size.width, size.height, preview.width, preview.height, crop, cutAt, rotationDegrees,
                            )
                            drawLine(
                                color = androidx.compose.ui.graphics.Color(0xFFFF5252),
                                start = androidx.compose.ui.geometry.Offset(seg[0], seg[1]),
                                end = androidx.compose.ui.geometry.Offset(seg[2], seg[3]),
                                strokeWidth = 3.dp.toPx(),
                            )
                        }
                    }
                }
                Text(
                    text = stringResource(R.string.edit_split_where, (cutAt * 100).roundToInt()),
                    style = MaterialTheme.typography.labelMedium,
                )
                // Left to right even in Arabic: the slider moves a line across a photograph, and a photograph does
                // not turn around when the language does. Mirrored by the right-to-left layout, the handle and the
                // cut line ran opposite ways - the handle at the far left for a cut near the right edge.
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr,
                ) {
                    Slider(value = cutAt, onValueChange = onCutChange, valueRange = 0.15f..0.85f, steps = 13)
                }
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.edit_split_two)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
