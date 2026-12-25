package com.scanfi.app.feature.ocr

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.rotate
import com.scanfi.app.core.model.SameLayout
import com.scanfi.app.core.model.TextLayoutMode
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.clickable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import com.scanfi.app.core.model.SameLayoutSource
import com.scanfi.app.core.model.LineDirection
import com.scanfi.app.R
import com.scanfi.app.core.model.DocumentStyle
import com.scanfi.app.core.model.PageMargin
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import com.scanfi.app.core.model.DocumentGrid
import com.scanfi.app.core.model.PageTemplate
import com.scanfi.app.core.model.ScanPage
import com.scanfi.app.ocr.OcrEngineChoice
import com.scanfi.app.ocr.OcrLanguageChoice
import com.scanfi.app.ocr.PaddleScript
import com.scanfi.app.processing.OcrPrepMode
import kotlin.math.roundToInt

/** The page look on screen matches what TextDocumentPdf writes, so the preview is the export. */
private val PagePaper = Color(0xFFFFFEF9)
private val PageInk = Color(0xFF19191E)
private val PageRule = Color(0xFFB8C7E0)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OcrScreen(
    viewModel: OcrViewModel,
    onBack: () -> Unit,
    /** Opens one page at full size in the editor; null when the screen has nowhere to navigate to. */
    onOpenPage: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier,
    bitmapLoader: com.scanfi.app.core.data.storage.SampledBitmapLoader = com.scanfi.app.core.data.storage.SampledBitmapLoader(),
) {
    val ui by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val pages = ui.project?.pages.orEmpty().filter { viewModel.onlyPage == null || it.id == viewModel.onlyPage }
    val withText = pages.withIndex().filter { !it.value.displayText.isNullOrBlank() }
    // Copy and share always use what the user sees, never a stale engine result.
    val joined = withText.joinToString("\n\n") { (i, p) ->
        if (pages.size > 1) "--- ${i + 1} ---\n${p.displayText}" else p.displayText.orEmpty()
    }
    val copiedMsg = stringResource(R.string.ocr_copied)
    var resetTicks by remember { mutableStateOf(emptyMap<String, Int>()) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.ocr_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.nav_back)) }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                ),
            )
        },
    ) { inner ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(inner).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { RunControls(ui, viewModel, pages.isNotEmpty()) }

            item { StyleControls(ui.style, viewModel::setStyle) }

            item {
                if (joined.isNotBlank()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("BScan", joined))
                                Toast.makeText(context, copiedMsg, Toast.LENGTH_SHORT).show()
                            }) { Text(stringResource(R.string.ocr_copy)) }
                            OutlinedButton(onClick = {
                                val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, joined) }
                                context.startActivity(Intent.createChooser(send, null))
                            }) { Text(stringResource(R.string.ocr_share)) }
                        }
                        Button(onClick = viewModel::exportPdf, enabled = !ui.exporting, shape = MaterialTheme.shapes.small) {
                            Text(stringResource(R.string.ocr_export_pdf))
                        }
                        if (ui.exporting) Text(stringResource(R.string.ocr_export_busy), style = MaterialTheme.typography.labelSmall)
                        ui.exportError?.let {
                            Text(stringResource(R.string.ocr_export_error, it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = viewModel::dismissExport) { Text(stringResource(R.string.action_dismiss)) }
                        }
                        ui.exportFile?.let { file ->
                            Text(stringResource(R.string.ocr_export_ready, file.name), style = MaterialTheme.typography.labelMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = {
                                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                                    val send = Intent(Intent.ACTION_SEND).apply {
                                        type = "application/pdf"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(send, null))
                                }) { Text(stringResource(R.string.ocr_export_share)) }
                                TextButton(onClick = viewModel::dismissExport) { Text(stringResource(R.string.action_dismiss)) }
                            }
                        }
                    }
                }
            }

            if (withText.isEmpty() && !ui.running) {
                item { Text(stringResource(R.string.ocr_no_result_yet), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }

            items(pages, key = { it.id }) { page ->
                val text = page.displayText
                if (text != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        ) {
                            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                PageThumb(
                                    page = page,
                                    bitmapLoader = bitmapLoader,
                                    onClick = onOpenPage?.let { open -> { open(page.id) } },
                                )
                                Text(
                                    if (pages.size > 1) stringResource(R.string.ocr_page_header, pages.indexOf(page) + 1) else "",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                if (page.editedText != null) {
                                    Text(stringResource(R.string.ocr_edited), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
                                    TextButton(onClick = {
                                        viewModel.resetPage(page.id)
                                        resetTicks = resetTicks + (page.id to (resetTicks[page.id] ?: 0) + 1)
                                    }) { Text(stringResource(R.string.ocr_reset), style = MaterialTheme.typography.labelSmall) }
                                }
                                if (page.previousOcrText != null) {
                                    TextButton(onClick = { viewModel.restorePrevious(page.id) }) {
                                        Text(stringResource(R.string.ocr_previous_result), style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                                page.ocrConfidence?.let {
                                    Text(stringResource(R.string.ocr_confidence, it), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                        if (page.editedText != null && page.previousOcrText != null) {
                            Text(
                                stringResource(R.string.ocr_new_engine_text),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (text.isBlank() && page.ocrLines.isEmpty()) {
                            Text(stringResource(R.string.ocr_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else if (
                            ui.style.layoutMode == TextLayoutMode.SAME_LAYOUT &&
                            SameLayoutSource.lines(page.ocrLines, page.editedLines, page.editedText, page.ocrText) != null
                        ) {
                            SameLayoutPage(
                                page = page,
                                style = ui.style,
                                onEditLine = { index, value -> viewModel.editLine(page.id, index, value) },
                                onAddLine = { value -> viewModel.addLine(page.id, value) },
                            )
                            Text(
                                stringResource(R.string.ocr_layout_same_edit_hint),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            EditablePageText(
                                pageId = page.id,
                                text = text,
                                resetTick = resetTicks[page.id] ?: 0,
                                style = ui.style,
                                onEdit = { viewModel.editPage(page.id, it) },
                            )
                        }
                    }
                }
            }
            item { Text(stringResource(R.string.ocr_edit_hint), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RunControls(ui: OcrUiState, viewModel: OcrViewModel, hasPages: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.ocr_engine), style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OcrEngineChoice.entries.forEach { e ->
                FilterChip(
                    selected = ui.engine == e,
                    enabled = !ui.running,
                    onClick = { viewModel.setEngine(e) },
                    label = { Text(stringResource(if (e == OcrEngineChoice.PADDLE) R.string.ocr_engine_paddle else R.string.ocr_engine_tess)) },
                )
            }
        }
        if (ui.engine == OcrEngineChoice.PADDLE) {
            Text(stringResource(R.string.ocr_engine_paddle_note), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.ocr_script), style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PaddleScript.entries.forEach { s ->
                    FilterChip(
                        selected = ui.script == s,
                        enabled = !ui.running,
                        onClick = { viewModel.setScript(s) },
                        label = {
                            Text(
                                when (s) {
                                    PaddleScript.ARABIC -> stringResource(R.string.ocr_script_arabic)
                                    PaddleScript.LATIN -> stringResource(R.string.ocr_script_latin)
                                    PaddleScript.AUTO -> stringResource(R.string.ocr_script_auto)
                                },
                            )
                        },
                    )
                }
            }
        }
        if (ui.engine == OcrEngineChoice.TESSERACT) {
            Text(stringResource(R.string.ocr_language), style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OcrLanguageChoice.entries.forEach { choice ->
                    FilterChip(
                        selected = ui.language == choice,
                        enabled = !ui.running,
                        onClick = { viewModel.setLanguage(choice) },
                        label = {
                            Text(
                                when (choice) {
                                    OcrLanguageChoice.ENGLISH -> stringResource(R.string.ocr_lang_eng)
                                    OcrLanguageChoice.ARABIC -> stringResource(R.string.ocr_lang_ara)
                                    OcrLanguageChoice.ARABIC_ENGLISH -> stringResource(R.string.ocr_lang_ara_eng)
                                },
                            )
                        },
                    )
                }
            }
        }
        Text(stringResource(R.string.ocr_prep), style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OcrPrepMode.entries.forEach { m ->
                FilterChip(
                    selected = ui.prep == m,
                    enabled = !ui.running,
                    onClick = { viewModel.setPrep(m) },
                    label = {
                        Text(
                            when (m) {
                                OcrPrepMode.AUTO_GRAY -> stringResource(R.string.ocr_prep_auto)
                                OcrPrepMode.BLACK_WHITE -> stringResource(R.string.ocr_prep_bw)
                                OcrPrepMode.AS_EDITED -> stringResource(R.string.ocr_prep_edited)
                            },
                        )
                    },
                )
            }
        }
        ui.cropSource?.let { src ->
            Text(
                stringResource(
                    when (src) {
                        com.scanfi.app.processing.PageRenderer.CropSource.USER_CROP -> R.string.ocr_used_usercrop
                        com.scanfi.app.processing.PageRenderer.CropSource.AUTO_CROP -> R.string.ocr_used_autocrop
                        com.scanfi.app.processing.PageRenderer.CropSource.WHOLE_IMAGE -> R.string.ocr_used_nocrop
                    },
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(stringResource(R.string.ocr_print_note), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (ui.running) {
            Text(stringResource(R.string.ocr_running, ui.currentPageNumber, ui.totalPages, ui.percent), style = MaterialTheme.typography.bodyMedium)
            LinearProgressIndicator(progress = { ui.percent / 100f }, modifier = Modifier.fillMaxWidth())
            OutlinedButton(onClick = viewModel::cancel) { Text(stringResource(R.string.ocr_cancel)) }
        } else if (ui.pagesInScope == 0) {
            // Nothing to read in this mode: a start button that does nothing looks broken, so say why.
            Text(
                stringResource(if (ui.unreadOnly) R.string.ocr_nothing_unread else R.string.ocr_no_pages),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Button(onClick = viewModel::start, enabled = hasPages, shape = MaterialTheme.shapes.small) {
                Text(if (viewModel.onlyPage != null) stringResource(R.string.ocr_run_page) else stringResource(R.string.ocr_run_all))
            }
            // Fill the holes, or read the whole chapter again. The line on a project card opens this screen in
            // the first mode; the choice is his and stays visible while it is not running.
            if (viewModel.onlyPage == null) {
                TextButton(onClick = { viewModel.setUnreadOnly(!ui.unreadOnly) }) {
                    Text(
                        stringResource(
                            if (ui.unreadOnly) R.string.ocr_all_pages else R.string.ocr_only_unread,
                        ),
                    )
                }
            }
        }
        ui.error?.let {
            Text(stringResource(R.string.ocr_error, it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = viewModel::dismissError) { Text(stringResource(R.string.action_dismiss)) }
        }
        if (!ui.running && ui.lastPageMs > 0) {
            Text(
                stringResource(R.string.ocr_time_last_page, ui.lastPageMs / 1000f, ui.lastPageNumber, ui.totalPages),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (ui.totalPages > 1 && ui.runTotalMs > 0) {
                Text(
                    stringResource(R.string.ocr_time_total, ui.runTotalMs / 1000f, ui.totalPages),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (ui.failedPages > 0) {
            Text(
                stringResource(R.string.ocr_partial_failure, ui.failedPages, ui.totalPages),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StyleControls(style: DocumentStyle, onChange: (DocumentStyle) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.doc_section), style = MaterialTheme.typography.labelMedium)
        Text(stringResource(R.string.ocr_layout_mode), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextLayoutMode.entries.forEach { m ->
                FilterChip(
                    selected = style.layoutMode == m,
                    onClick = { onChange(style.copy(layoutMode = m)) },
                    label = {
                        Text(
                            when (m) {
                                TextLayoutMode.SAME_LAYOUT -> stringResource(R.string.ocr_layout_same)
                                TextLayoutMode.FLOW -> stringResource(R.string.ocr_layout_flow)
                            },
                        )
                    },
                )
            }
        }
        Text(
            stringResource(
                if (style.layoutMode == TextLayoutMode.SAME_LAYOUT) R.string.ocr_layout_same_note else R.string.ocr_layout_flow_note,
            ),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(stringResource(R.string.doc_template), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PageTemplate.entries.forEach { t ->
                FilterChip(
                    selected = style.template == t,
                    onClick = { onChange(style.copy(template = t)) },
                    label = {
                        Text(
                            when (t) {
                                PageTemplate.PLAIN -> stringResource(R.string.doc_template_plain)
                                PageTemplate.RULED -> stringResource(R.string.doc_template_ruled)
                                PageTemplate.GRID -> stringResource(R.string.doc_template_grid)
                            },
                        )
                    },
                )
            }
        }
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(stringResource(R.string.doc_font_size, style.fontSize.roundToInt()), style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
            IconButton(onClick = { onChange(style.copy(fontSize = (style.fontSize - 2f).coerceAtLeast(DocumentStyle.MIN_FONT))) }) {
                Text("A-", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            }
            IconButton(onClick = { onChange(style.copy(fontSize = (style.fontSize + 2f).coerceAtMost(DocumentStyle.MAX_FONT))) }) {
                Text("A+", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            }
        }
        Text(stringResource(R.string.doc_line_spacing, style.lineSpacing), style = MaterialTheme.typography.labelSmall)
        Slider(
            value = style.lineSpacing,
            onValueChange = { onChange(style.copy(lineSpacing = ((it * 10f).roundToInt() / 10f).coerceIn(DocumentStyle.MIN_SPACING, DocumentStyle.MAX_SPACING))) },
            valueRange = DocumentStyle.MIN_SPACING..DocumentStyle.MAX_SPACING,
        )
        Text(stringResource(R.string.doc_margin), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PageMargin.entries.forEach { m ->
                FilterChip(
                    selected = style.margin == m,
                    onClick = { onChange(style.copy(margin = m)) },
                    label = {
                        Text(
                            when (m) {
                                PageMargin.SMALL -> stringResource(R.string.doc_margin_small)
                                PageMargin.MEDIUM -> stringResource(R.string.doc_margin_medium)
                                PageMargin.LARGE -> stringResource(R.string.doc_margin_large)
                            },
                        )
                    },
                )
            }
        }
    }
}

/**
 * Editing one line in same layout: its words change, its place does not. Kept separate so it can be
 * rendered on its own in a screenshot test.
 */
@Composable
internal fun EditLineDialog(text: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var draft by remember(text) { mutableStateOf(text) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ocr_edit_line_title)) },
        text = {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                singleLine = false,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(draft) }) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

/**
 * The scan's own lines, each one back where it was and at the size it was, on a clean page. The placement
 * comes from SameLayout, the same function the PDF uses, so what he sees is what he exports.
 */
@Composable
internal fun SameLayoutPage(
    page: ScanPage,
    style: DocumentStyle,
    onEditLine: (Int, String) -> Unit,
    onAddLine: (String) -> Unit,
) {
    val density = LocalDensity.current
    val aspect = if (page.heightPx > 0) page.widthPx.toFloat() / page.heightPx else 1f / 1.414f
    val lines = SameLayoutSource.lines(page.ocrLines, page.editedLines, page.editedText, page.ocrText).orEmpty()
    var editing by remember(page.id) { mutableStateOf<Int?>(null) }
    var adding by remember(page.id) { mutableStateOf(false) }
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
    Box(
        Modifier
            .fillMaxWidth()
            .background(PagePaper, RoundedCornerShape(6.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(6.dp))
            .padding(12.dp),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val inset = maxWidth * style.margin.fraction
            val areaW = with(density) { (maxWidth - inset * 2).toPx() }
            val areaH = areaW / aspect
            val placed = remember(page.id, lines, areaW, areaH, aspect) {
                SameLayout.place(lines, areaW, areaH, aspect, maxTextSize = areaH * 0.14f)
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(with(density) { areaH.toDp() }),
            ) {
                placed.forEachIndexed { index, line ->
                    // Never wider than what is left of the sheet: a long line ends in an ellipsis instead of
                    // running off the page and being cut by the screen edge with no sign that it continues.
                    val widthLimit = with(density) {
                        SameLayout.lineWidthLimit(areaW, line.x).toDp()
                    }
                    Text(
                        text = line.line.text,
                        modifier = Modifier
                            .offset(
                                x = with(density) { (inset.toPx() + line.x).toDp() },
                                y = with(density) { line.y.toDp() },
                            )
                            .widthIn(max = widthLimit)
                            .rotate(line.rotationDegrees.toFloat())
                            .clickable { editing = index },
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        fontSize = with(density) { line.textSize.toSp() },
                        lineHeight = with(density) { (line.textSize * 1.1f).toSp() },
                        color = PageInk,
                        softWrap = false,
                        maxLines = 1,
                        style = TextStyle(
                            // A numbered Arabic line starts with a digit; the script that dominates decides.
                            textDirection = when (LineDirection.of(line.line.text)) {
                                LineDirection.Direction.RTL -> TextDirection.Rtl
                                LineDirection.Direction.LTR -> TextDirection.Ltr
                                LineDirection.Direction.NEUTRAL -> TextDirection.Content
                            },
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                    )
                }
            }
        }
    }
    // One line at a time: the words change, the place does not.
    val editingIndex = editing
    if (editingIndex != null && editingIndex in lines.indices) {
        EditLineDialog(
            text = lines[editingIndex].text,
            onSave = { value ->
                onEditLine(editingIndex, value)
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
    if (adding) {
        var draft by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text(stringResource(R.string.ocr_add_line)) },
            text = { OutlinedTextField(value = draft, onValueChange = { draft = it }) },
            confirmButton = {
                TextButton(onClick = {
                    onAddLine(draft)
                    adding = false
                }) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = { TextButton(onClick = { adding = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
    TextButton(onClick = { adding = true }) {
        Text(stringResource(R.string.ocr_add_line))
    }
    }
}

/**
 * The page itself: an editable text field sitting on the chosen template. The lines drawn under the
 * text come from the real text layout, so they sit exactly on the baseline of each line.
 */
@Composable
internal fun EditablePageText(
    pageId: String,
    text: String,
    resetTick: Int,
    style: DocumentStyle,
    onEdit: (String) -> Unit,
) {
    var draft by remember(pageId, resetTick) { mutableStateOf(text) }
    var lineBottoms by remember(pageId) { mutableStateOf(IntArray(0)) }
    val lineHeight = (style.fontSize * style.lineSpacing).sp
    val density = LocalDensity.current
    // The pitch the rules are laid out on: the same line height the text is given, in px.
    val stepPx = with(density) { DocumentGrid.lineStep(style.fontSize, style.lineSpacing).sp.toPx() }

    Box(
        Modifier
            .fillMaxWidth()
            .background(PagePaper, RoundedCornerShape(6.dp))
            .padding(12.dp),
    ) {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
            val inset = maxWidth * style.margin.fraction
            BasicTextField(
                value = draft,
                onValueChange = {
                    draft = it
                    onEdit(it)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 260.dp)
                    .padding(horizontal = inset)
                    .drawBehind {
                        if (style.template == PageTemplate.PLAIN) return@drawBehind
                        val stroke = 1.dp.toPx()
                        // Same grid as the PDF: a rule under every text line, then the same pitch downward.
                        for (y in DocumentGrid.rulePositions(lineBottoms, stepPx, size.height)) {
                            if (y in 0f..size.height) drawLine(PageRule, Offset(0f, y), Offset(size.width, y), stroke)
                        }
                        if (style.template == PageTemplate.GRID) {
                            var x = stepPx
                            while (x < size.width) {
                                drawLine(PageRule.copy(alpha = 0.6f), Offset(x, 0f), Offset(x, size.height), stroke)
                                x += stepPx
                            }
                        }
                    },
                // Line boxes are exactly the line height and start at the top of the block, so line i's
                // bottom is where rule i is drawn: the text sits on the rules instead of floating between them.
                textStyle = TextStyle(
                    color = PageInk,
                    fontSize = style.fontSize.sp,
                    lineHeight = lineHeight,
                    lineHeightStyle = LineHeightStyle(
                        alignment = LineHeightStyle.Alignment.Center,
                        trim = LineHeightStyle.Trim.None,
                    ),
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                    textDirection = TextDirection.Content,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                onTextLayout = { result: TextLayoutResult ->
                    lineBottoms = IntArray(result.lineCount) { i -> result.getLineBottom(i).roundToInt() }
                },
            )
        }
    }
}
