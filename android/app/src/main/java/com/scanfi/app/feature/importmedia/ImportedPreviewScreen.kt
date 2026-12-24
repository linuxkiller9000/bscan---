package com.scanfi.app.feature.importmedia

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.foundation.Image
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap
import android.graphics.Bitmap
import com.scanfi.app.processing.PageRenderer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scanfi.app.R
import com.scanfi.app.core.data.storage.SampledBitmapLoader
import com.scanfi.app.core.model.ScanPage
import com.scanfi.app.core.ui.components.BscanCard
import com.scanfi.app.core.ui.components.BscanEmptyState
import com.scanfi.app.core.ui.components.BscanErrorBanner
import com.scanfi.app.core.ui.components.BscanFormatters
import com.scanfi.app.core.ui.components.BscanLoadingRow
import com.scanfi.app.core.ui.components.SampledLocalImage
import com.scanfi.app.core.ui.components.StatusTag
import com.scanfi.app.core.ui.icons.BscanIcons
import com.scanfi.app.core.ui.theme.BscanThemeTokens

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ImportedPreviewScreen(
    viewModel: ImportedPreviewViewModel,
    bitmapLoader: SampledBitmapLoader,
    renderer: PageRenderer,
    onBack: () -> Unit,
    onScanMore: () -> Unit,
    onRetake: (pageId: String) -> Unit,
    onEditPage: (pageId: String) -> Unit,
    onOcr: (pageId: String?) -> Unit,
    onExport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var pendingDelete by remember { mutableStateOf<ScanPage?>(null) }
    var moveTarget by remember { mutableStateOf<ScanPage?>(null) }
    val context = LocalContext.current
    val extended = BscanThemeTokens.extendedColors
    val importFallbackError = stringResource(R.string.preview_import_error)

    val launchAddPagesPicker = rememberGalleryImagePicker(
        onImagesPicked = { uris ->
            viewModel.addPages(uris = uris, fallbackErrorMessage = importFallbackError)
        },
    )

    val project = uiState.project
    // Re-checked whenever the set of pages changes, including on a fresh launch after the app was closed.
    androidx.compose.runtime.LaunchedEffect(project?.pages?.map { it.id }) { viewModel.refreshSplitRecovery() }
    val currentPage: ScanPage? = project?.pages?.getOrNull(uiState.selectedPageIndex)

    moveTarget?.let { page ->
        MovePageDialog(
            page = page,
            pageCount = project?.pages?.size ?: 0,
            currentPosition = (project?.pages?.indexOfFirst { it.id == page.id } ?: 0) + 1,
            onMove = { position -> viewModel.movePageTo(page.id, position); moveTarget = null },
            onDismiss = { moveTarget = null },
        )
    }

    pendingDelete?.let { page ->
        DeletePageDialog(
            page = page,
            onConfirm = { viewModel.deletePage(page.id); pendingDelete = null },
            onDismiss = { pendingDelete = null },
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = project?.name ?: stringResource(R.string.preview_title),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleLarge,
                        )
                        if (project != null && project.pages.isNotEmpty()) {
                            Text(
                                text = stringResource(
                                    R.string.preview_page_indicator,
                                    uiState.selectedPageIndex + 1,
                                    project.pages.size,
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.nav_back),
                        )
                    }
                },
                actions = {
                    if (project != null) {
                        TextButton(
                            enabled = !uiState.isAddingPages,
                            onClick = { launchAddPagesPicker() },
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Add,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = stringResource(R.string.preview_add_pages))
                        }
                        TextButton(enabled = !uiState.isAddingPages, onClick = onScanMore) {
                            Icon(
                                imageVector = BscanIcons.Camera,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = stringResource(R.string.page_scan_more))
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
        when {
            uiState.isLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }
            project == null || currentPage == null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BscanEmptyState(
                        title = stringResource(R.string.preview_load_error),
                        body = stringResource(R.string.projects_empty_body),
                    )
                }
            }
            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    if (uiState.errorMessage != null) {
                        BscanErrorBanner(
                            message = uiState.errorMessage!!,
                            onDismiss = viewModel::dismissError,
                        )
                    }

                    if (uiState.skippedImages > 0) {
                        Text(
                            text = stringResource(R.string.import_skipped_images, uiState.skippedImages),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }

                    if (uiState.isAddingPages) {
                        BscanLoadingRow(
                            label = if (uiState.importTotal > 0) {
                                stringResource(R.string.import_progress, uiState.importDone, uiState.importTotal)
                            } else {
                                stringResource(R.string.preview_importing)
                            },
                        )
                    }

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(380.dp),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, extended.borderSubtle),
                    ) {
                        RenderedPageImage(
                            page = currentPage,
                            renderer = renderer,
                            bitmapLoader = bitmapLoader,
                            maxEdgePx = uiState.previewMaxEdgePx,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(8.dp),
                        )
                    }

                    if (project.pages.isNotEmpty()) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(vertical = 2.dp),
                        ) {
                            itemsIndexed(
                                items = project.pages,
                                key = { _, page -> page.id },
                            ) { index, page ->
                                val isSelected = index == uiState.selectedPageIndex
                                Surface(
                                    onClick = { viewModel.selectPage(index) },
                                    shape = RoundedCornerShape(8.dp),
                                    color = extended.surfaceElevated,
                                    border = BorderStroke(
                                        width = if (isSelected) 2.dp else 1.dp,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            extended.borderSubtle
                                        },
                                    ),
                                    modifier = Modifier.size(width = 58.dp, height = 74.dp),
                                ) {
                                    SampledLocalImage(
                                        filePath = page.thumbnailFilePath ?: page.originalFilePath,
                                        maxLongEdgePx = 220,
                                        bitmapLoader = bitmapLoader,
                                        contentDescription = page.displayName,
                                    )
                                }
                            }
                        }
                    }

                    // A page that was cut in two can be put back from here, long after the editor was closed.
                    uiState.splitRecovery?.let { recovery ->
                        SplitRecoveryCard(
                            recovery = recovery,
                            onUndo = { viewModel.undoSplit() },
                            onCopyText = {
                                val text = viewModel.preCutText()
                                if (!text.isNullOrBlank()) {
                                    val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
                                    clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("BScan", text))
                                }
                            },
                        )
                    }

                    BscanCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Lock,
                                    contentDescription = null,
                                    tint = extended.success,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = stringResource(R.string.preview_original_preserved),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = extended.success,
                                )
                            }
                            Text(
                                text = currentPage.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                MetadataPair(
                                    label = stringResource(R.string.preview_dimensions_label),
                                    value = "${currentPage.widthPx} × ${currentPage.heightPx} px",
                                )
                                MetadataPair(
                                    label = stringResource(R.string.preview_size_label),
                                    value = BscanFormatters.formatByteCount(
                                        context,
                                        currentPage.fileSizeBytes,
                                    ),
                                )
                            }
                        }
                    }

                    BscanCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.preview_tools_section),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (currentPage.ocrText != null) {
                                Text(
                                    text = stringResource(R.string.page_has_text_badge),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = extended.success,
                                )
                            }
                            androidx.compose.foundation.layout.FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                maxItemsInEachRow = 3,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                ToolTile(stringResource(R.string.page_edit), Icons.Outlined.Edit, modifier = Modifier.weight(1f)) { onEditPage(currentPage.id) }
                                ToolTile(stringResource(R.string.page_ocr), Icons.Outlined.Search, modifier = Modifier.weight(1f)) { onOcr(currentPage.id) }
                                ToolTile(stringResource(R.string.page_retake), BscanIcons.Camera, modifier = Modifier.weight(1f)) { onRetake(currentPage.id) }
                                ToolTile(
                                    stringResource(R.string.page_move_earlier), Icons.AutoMirrored.Outlined.ArrowBack,
                                    enabled = uiState.selectedPageIndex > 0, modifier = Modifier.weight(1f),
                                ) { viewModel.movePage(currentPage.id, -1) }
                                ToolTile(
                                    stringResource(R.string.page_move_later), Icons.AutoMirrored.Outlined.ArrowForward,
                                    enabled = uiState.selectedPageIndex < project.pages.lastIndex, modifier = Modifier.weight(1f),
                                ) { viewModel.movePage(currentPage.id, 1) }
                                ToolTile(
                                    stringResource(R.string.page_move_to), BscanIcons.MoveTo,
                                    modifier = Modifier.weight(1f),
                                ) { moveTarget = currentPage }
                                ToolTile(stringResource(R.string.page_delete), Icons.Outlined.Delete, modifier = Modifier.weight(1f)) { pendingDelete = currentPage }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = { onOcr(null) },
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.weight(1f),
                                ) { Text(stringResource(R.string.ocr_run_all), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                Button(
                                    onClick = onExport,
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.page_export_pdf), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }
    }
}

/**
 * Puts one page at a chosen position. Two arrows cannot fix a sixty-page chapter where a page was shot out of
 * turn; this is one dialog and one number.
 */
@Composable
internal fun MovePageDialog(
    page: ScanPage,
    pageCount: Int,
    currentPosition: Int,
    onMove: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val safeCount = pageCount.coerceAtLeast(1)
    var position by remember(page.id, currentPosition) {
        mutableIntStateOf(currentPosition.coerceIn(1, safeCount))
    }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.page_move_to_title, page.displayName)) },
        text = {
            Row(
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = { position = (position - 1).coerceAtLeast(1) },
                    enabled = position > 1,
                    shape = MaterialTheme.shapes.small,
                ) { Text("\u2212") }
                Text(
                    stringResource(R.string.page_move_to_position, position, pageCount),
                    style = MaterialTheme.typography.titleMedium,
                )
                OutlinedButton(
                    onClick = { position = (position + 1).coerceAtMost(safeCount) },
                    enabled = position < pageCount,
                    shape = MaterialTheme.shapes.small,
                ) { Text("+") }
            }
        },
        confirmButton = {
            TextButton(onClick = { onMove(position) }) { Text(stringResource(R.string.page_move_to_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

@Composable
private fun DeletePageDialog(page: ScanPage, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.page_delete_title)) },
        text = { Text(stringResource(R.string.page_delete_body)) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.action_delete)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun MetadataPair(
    label: String,
    value: String,
) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = BscanThemeTokens.extendedColors.textMuted,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun ToolTile(
    label: String,
    icon: ImageVector,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val extended = BscanThemeTokens.extendedColors
    Surface(
        modifier = modifier,
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(8.dp),
        color = extended.surfaceElevated,
        border = BorderStroke(1.dp, extended.borderSubtle),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (enabled) MaterialTheme.colorScheme.primary else extended.disabled,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else extended.disabled,
                maxLines = 2,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private object RenderCache {
    private val cache = object : android.util.LruCache<String, Bitmap>(24 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = (value.allocationByteCount / 1024).coerceAtLeast(1)
    }
    fun get(key: String): Bitmap? = cache.get(key)?.takeUnless { it.isRecycled }
    fun put(key: String, bmp: Bitmap) { cache.put(key, bmp) }
}

/** Shows the page with its saved edits applied. Falls back to the untouched original if rendering fails. */
@Composable
private fun RenderedPageImage(
    page: ScanPage,
    renderer: PageRenderer,
    bitmapLoader: SampledBitmapLoader,
    maxEdgePx: Int,
    modifier: Modifier = Modifier,
) {
    if (page.edits.isIdentity) {
        SampledLocalImage(
            filePath = page.originalFilePath,
            maxLongEdgePx = maxEdgePx,
            bitmapLoader = bitmapLoader,
            contentDescription = page.displayName,
            contentScale = ContentScale.Fit,
            preferLowMemoryConfig = false,
            modifier = modifier,
        )
        return
    }
    val key = "${page.id}|${page.originalFilePath}|${page.edits.hashCode()}|${page.edits.crop?.serialize()}|$maxEdgePx"
    var bmp by remember(key) { mutableStateOf(RenderCache.get(key)) }
    var failed by remember(key) { mutableStateOf(false) }
    LaunchedEffect(key) {
        if (bmp == null) {
            val r = runCatching { renderer.render(page.originalFilePath, page.edits, maxEdgePx) }
            r.getOrNull()?.let { RenderCache.put(key, it); bmp = it } ?: run { failed = true }
        }
    }
    val shown = bmp
    when {
        shown != null -> Image(
            bitmap = shown.asImageBitmap(),
            contentDescription = page.displayName,
            contentScale = ContentScale.Fit,
            modifier = modifier,
        )
        failed -> SampledLocalImage(
            filePath = page.originalFilePath,
            maxLongEdgePx = maxEdgePx,
            bitmapLoader = bitmapLoader,
            contentDescription = page.displayName,
            contentScale = ContentScale.Fit,
            preferLowMemoryConfig = false,
            modifier = modifier,
        )
        else -> Box(modifier, contentAlignment = Alignment.Center) { CircularProgressIndicator(color = MaterialTheme.colorScheme.primary) }
    }
}

/**
 * The way back from a cut once the editor is gone.
 *
 * When nothing has changed since the cut, it offers the full undo. When something has, it says what changed and
 * offers only the text - the two halves are left exactly as they are.
 */
@Composable
internal fun SplitRecoveryCard(
    recovery: com.scanfi.app.core.data.repository.SplitRecovery,
    onUndo: () -> Unit,
    onCopyText: () -> Unit,
) {
    BscanCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.split_recovery_title),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = if (recovery.canUndo) {
                    stringResource(R.string.split_recovery_undo_note)
                } else {
                    stringResource(R.string.split_recovery_blocked, recovery.blockedReason.orEmpty())
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // Stacked, not side by side: at 360dp the two long labels side by side squeezed the second one into
            // a column one word wide.
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (recovery.canUndo) {
                    OutlinedButton(onClick = onUndo, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.split_recovery_undo))
                    }
                }
                if (!recovery.preCutText.isNullOrBlank()) {
                    OutlinedButton(onClick = onCopyText, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.split_recovery_copy))
                    }
                }
            }
        }
    }
}
