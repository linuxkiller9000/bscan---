package com.scanfi.app.feature.flow

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.scanfi.app.R
import com.scanfi.app.core.ui.theme.ScanFi
import com.scanfi.app.processing.Quad
import kotlin.math.hypot

/**
 * The three steps of scanning, one decision each.
 *
 * Step one is the shot: frame the page, and if the shot is wrong say why in one line. Step two is the corners:
 * the page, four handles, and nothing else - no filters, no rotate, no flatten, no template. Step three is the
 * page: what it says and what to do with it. Nothing from a later step appears in an earlier one.
 */

// ---------------------------------------------------------------- step one: the shot

@Composable
fun CameraStep(
    /** One line, only when the shot is wrong: "Move closer", "Hold the page flat". */
    reason: String?,
    onShutter: () -> Unit,
    onClose: () -> Unit,
    onLibrary: () -> Unit,
    modifier: Modifier = Modifier,
    /** A second, quieter line: pages saving or being read in the background. */
    status: String? = null,
    /** True while a shot is being taken: the shutter shows it and cannot be pressed again. */
    busy: Boolean = false,
    /** When set, the reason line is the thing that fixes it: tapping it runs this. Used for the dark-room
     *  case, where the line says the room is too dark and tapping it turns the light on. No permanent control. */
    onReasonTap: (() -> Unit)? = null,
    /** Corners in screen fractions. Ignored when [outline] is given, which the camera needs because its preview
     *  is letterboxed and the outline has to follow the preview, not the screen. */
    corners: Quad? = null,
    outline: (@Composable BoxScope.() -> Unit)? = null,
    preview: @Composable BoxScope.() -> Unit,
) {
    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        preview()

        // The page outline: a thin line with a dot at each corner, and everything outside it dimmed, so the page
        // is the bright thing on screen.
        if (outline != null) {
            outline()
        } else corners?.let { q ->
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                val pts = (0 until 4).map {
                    Offset(q.pts[it * 2] * size.width, q.pts[it * 2 + 1] * size.height)
                }
                val path = Path().apply {
                    moveTo(pts[0].x, pts[0].y)
                    for (k in 1 until 4) lineTo(pts[k].x, pts[k].y)
                    close()
                }
                val outside = Path().apply {
                    fillType = PathFillType.EvenOdd
                    addRect(Rect(Offset.Zero, size))
                    addPath(path)
                }
                drawPath(outside, Color.Black.copy(alpha = 0.45f))
                drawPath(path, Color.White.copy(alpha = 0.9f), style = Stroke(width = 2.dp.toPx()))
                for (p in pts) drawCircle(Color.White, radius = 4.dp.toPx(), center = p)
            }
        }

        // The chrome gets its own bands at the top and the bottom, so it never lands on the page: a scrim for
        // the top bar and its hint, and a scrim under the shutter row.
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent),
                    ),
                )
                .padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 28.dp),
        ) {
            Text(
                text = stringResource(R.string.scanfi_close),
                style = MaterialTheme.typography.labelMedium,
                color = Color.White,
                modifier = Modifier.padding(vertical = 4.dp).pointerInput(Unit) { detectTapGestures { onClose() } },
            )
            if (status != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = status,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.8f),
                )
            }
            if (reason != null) {
                Spacer(Modifier.height(12.dp))
                if (onReasonTap != null) {
                    // The line is the control: it appears exactly when the shot is wrong, says what is wrong and
                    // what tapping does, and is gone when the shot is right.
                    Surface(
                        onClick = onReasonTap,
                        color = ScanFi.colors.accent,
                        contentColor = ScanFi.colors.onAccent,
                        shape = ScanFi.tokens.pill,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    ) {
                        Text(
                            text = reason,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                        )
                    }
                } else {
                    Surface(
                        color = Color.Black.copy(alpha = 0.55f),
                        shape = ScanFi.tokens.pill,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    ) {
                        Text(
                            text = reason,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }

        // The bottom band: the shutter in the middle, Library to its side, nothing under either of them.
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f)),
                    ),
                )
                .padding(start = 28.dp, end = 28.dp, top = 40.dp, bottom = 28.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.scanfi_library),
                style = MaterialTheme.typography.labelMedium,
                color = Color.White,
                modifier = Modifier.weight(1f).pointerInput(Unit) { detectTapGestures { onLibrary() } },
            )
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .background(Color.White.copy(alpha = 0.22f), CircleShape)
                    .padding(8.dp)
                    .background(if (busy) Color(0xFFBDB6AC) else Color.White, CircleShape)
                    .pointerInput(busy) { if (!busy) detectTapGestures { onShutter() } },
            )
            Spacer(Modifier.weight(1f))
        }
    }
}

// ---------------------------------------------------------------- step two: the corners

@Composable
fun CornersStep(
    image: ImageBitmap?,
    corners: Quad,
    onCornersChange: (Quad) -> Unit,
    onNext: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ScanFi.colors
    val tokens = ScanFi.tokens
    Box(modifier = modifier.fillMaxSize().background(Color(0xFF17140F))) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val boxW = constraints.maxWidth.toFloat()
            val boxH = constraints.maxHeight.toFloat()
            // Where the page is actually drawn inside the box, so a handle sits under the finger and not beside it.
            val drawn = remember(image, boxW, boxH) {
                if (image == null) null else fitRect(image.width.toFloat(), image.height.toFloat(), boxW, boxH)
            }
            if (image != null) {
                Image(
                    bitmap = image,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            var dragging by remember { mutableStateOf(-1) }
            androidx.compose.foundation.Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(drawn, corners) {
                        detectDragGestures(
                            onDragStart = { start ->
                                val rect = drawn
                                if (rect == null) {
                                    dragging = -1
                                } else {
                                    var best = -1; var bestD = Float.MAX_VALUE
                                    for (i in 0 until 4) {
                                        val p = Offset(
                                            rect.left + corners.pts[i * 2] * rect.width,
                                            rect.top + corners.pts[i * 2 + 1] * rect.height,
                                        )
                                        val d = hypot(p.x - start.x, p.y - start.y)
                                        if (d < bestD) { bestD = d; best = i }
                                    }
                                    // Only a handle near the finger takes the drag; a stray touch does nothing.
                                    dragging = if (bestD < 96.dp.toPx()) best else -1
                                }
                            },
                            onDragEnd = { dragging = -1 },
                            onDragCancel = { dragging = -1 },
                            onDrag = { change, amount ->
                                val i = dragging
                                val rect = drawn
                                if (i >= 0 && rect != null) {
                                    change.consume()
                                    val nx = (corners.pts[i * 2] + amount.x / rect.width).coerceIn(0f, 1f)
                                    val ny = (corners.pts[i * 2 + 1] + amount.y / rect.height).coerceIn(0f, 1f)
                                    val pts = corners.pts.copyOf()
                                    pts[i * 2] = nx; pts[i * 2 + 1] = ny
                                    onCornersChange(Quad(pts))
                                }
                            },
                        )
                    },
            ) {
                val rect = drawn ?: return@Canvas
                val pts = (0 until 4).map {
                    Offset(
                        rect.left + corners.pts[it * 2] * rect.width,
                        rect.top + corners.pts[it * 2 + 1] * rect.height,
                    )
                }
                val path = Path().apply {
                    moveTo(pts[0].x, pts[0].y)
                    for (k in 1 until 4) lineTo(pts[k].x, pts[k].y)
                    close()
                }
                // Outside the corners is dimmed: what will be kept is the bright part.
                val outside = Path().apply {
                    fillType = PathFillType.EvenOdd
                    addRect(Rect(Offset.Zero, size))
                    addPath(path)
                }
                drawPath(outside, Color.Black.copy(alpha = 0.55f))
                drawPath(path, colors.accent, style = Stroke(width = 2.dp.toPx()))
                for (p in pts) {
                    drawCircle(Color.White, radius = 13.dp.toPx(), center = p)
                    drawCircle(colors.accent, radius = 9.dp.toPx(), center = p)
                }
            }
        }

        Text(
            text = stringResource(R.string.scanfi_back),
            style = MaterialTheme.typography.labelMedium,
            color = Color.White.copy(alpha = 0.85f),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = tokens.margin, top = tokens.gapL)
                .pointerInput(Unit) { detectTapGestures { onBack() } },
        )

        Surface(
            onClick = onNext,
            shape = tokens.pill,
            color = colors.accent,
            contentColor = colors.onAccent,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = tokens.margin, vertical = tokens.gapL)
                .height(58.dp),
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.scanfi_next), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

// ---------------------------------------------------------------- step three: the page

@Composable
fun PageStep(
    pageNumber: Int,
    pageCount: Int,
    text: String,
    confidence: Int?,
    onCopy: () -> Unit,
    onAgain: () -> Unit,
    onDone: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ScanFi.colors
    val tokens = ScanFi.tokens
    Column(modifier = modifier.fillMaxSize().background(colors.canvas)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = tokens.margin, end = tokens.margin, top = tokens.gapM),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.scanfi_back),
                style = MaterialTheme.typography.labelMedium,
                color = colors.inkSoft,
                modifier = Modifier
                    .padding(vertical = 8.dp, horizontal = 4.dp)
                    .pointerInput(Unit) { detectTapGestures { onBack() } },
            )
            Spacer(Modifier.width(tokens.gapM))
            Text(
                text = stringResource(R.string.scanfi_page_of, pageNumber, pageCount),
                style = MaterialTheme.typography.labelMedium,
                color = colors.inkSoft,
                modifier = Modifier.weight(1f),
            )
            if (confidence != null) {
                Text(
                    text = stringResource(R.string.scanfi_confidence, confidence),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.inkSoft,
                )
            }
        }

        Surface(
            shape = tokens.card,
            color = colors.surface,
            // Hugs the text: a short page leaves a short card, and the space below belongs to the screen
            // rather than to an empty white box. fill = false keeps the buttons where they are.
            modifier = Modifier
                .weight(1f, fill = false)
                .fillMaxWidth()
                .padding(horizontal = tokens.margin, vertical = tokens.gapM),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(tokens.gapL),
            ) {
                Text(
                    text = text.ifBlank { stringResource(R.string.scanfi_no_text) },
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.ink,
                )
            }
        }

        // The actions stay at the bottom of the screen, where the thumb is, and the card floats above them: a
        // short page leaves paper between the two rather than a card stretched to fill the phone.
        Spacer(Modifier.weight(1f))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = tokens.margin, end = tokens.margin, bottom = tokens.gapL),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(tokens.gapS),
        ) {
            Surface(
                onClick = onDone,
                shape = tokens.pill,
                color = colors.accent,
                contentColor = colors.onAccent,
                modifier = Modifier.weight(1f).height(58.dp),
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.scanfi_keep), style = MaterialTheme.typography.labelLarge)
                }
            }
            Surface(
                onClick = onCopy,
                shape = tokens.pill,
                color = colors.surface,
                contentColor = colors.ink,
                modifier = Modifier.height(58.dp),
            ) {
                Box(Modifier.padding(horizontal = 18.dp).height(58.dp), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.scanfi_copy), style = MaterialTheme.typography.labelMedium)
                }
            }
            Surface(
                onClick = onAgain,
                shape = tokens.pill,
                color = colors.surface,
                contentColor = colors.inkSoft,
                modifier = Modifier.height(58.dp),
            ) {
                Box(Modifier.padding(horizontal = 18.dp).height(58.dp), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.scanfi_read_again), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

/** Where a picture of [w]x[h] lands inside a box when it is fitted rather than filled. */
private fun fitRect(w: Float, h: Float, boxW: Float, boxH: Float): Rect {
    val scale = minOf(boxW / w, boxH / h)
    val dw = w * scale; val dh = h * scale
    val left = (boxW - dw) / 2f; val top = (boxH - dh) / 2f
    return Rect(left, top, left + dw, top + dh)
}

private val Rect.width get() = right - left
private val Rect.height get() = bottom - top
