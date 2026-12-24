package com.scanfi.app.feature.home

import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scanfi.app.R
import com.scanfi.app.core.data.storage.SampledBitmapLoader
import com.scanfi.app.core.ui.components.BscanErrorBanner
import com.scanfi.app.core.ui.components.SampledLocalImage
import com.scanfi.app.core.ui.theme.ScanFi
import com.scanfi.app.feature.importmedia.rememberGalleryImagePicker
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    bitmapLoader: SampledBitmapLoader,
    onScanDocumentClick: () -> Unit,
    onOpenProject: (String) -> Unit,
    onViewAllProjects: () -> Unit,
    /** Opens the reading screen for a project whose pages were not all read. */
    onReadProject: (String) -> Unit = {},
    onSettingsClick: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // A crash from the last run, shown once and dismissable: he can copy the reason and report it.
    var crash by remember { mutableStateOf(com.scanfi.app.core.data.storage.CrashLog.read(context)) }
    val importFallbackError = stringResource(R.string.preview_import_error)
    val copiedMessage = stringResource(R.string.settings_diagnostics_copied)
    val scope = rememberCoroutineScope()

    val launchGalleryPicker = rememberGalleryImagePicker(
        onImagesPicked = { uris: List<Uri> ->
            viewModel.importImages(
                uris = uris,
                fallbackErrorMessage = importFallbackError,
                onProjectCreated = onOpenProject,
            )
        },
        onPickerUnavailable = {
            viewModel.reportError(importFallbackError)
        },
    )

    HomeLibrary(
        projects = uiState.projects,
        onOpen = onOpenProject,
        onScan = onScanDocumentClick,
        onImport = launchGalleryPicker,
        onSettings = onSettingsClick,
        modifier = modifier,
        importing = if (uiState.isImporting) {
            if (uiState.importTotal > 0) {
                stringResource(R.string.import_progress, uiState.importDone, uiState.importTotal)
            } else {
                stringResource(R.string.preview_importing)
            }
        } else {
            null
        },
        banners = {
            if (crash != null) {
                BscanErrorBanner(
                    message = stringResource(R.string.crash_reason, crash!!.lineSequence().take(3).joinToString("\n")),
                    onCopy = {
                        scope.launch {
                            com.scanfi.app.core.diagnostics.copyDiagnostics(context, copiedMessage)
                        }
                    },
                    onDismiss = {
                        com.scanfi.app.core.data.storage.CrashLog.clear(context)
                        crash = null
                    },
                )
            }
            if (uiState.errorMessage != null) {
                BscanErrorBanner(message = uiState.errorMessage!!, onDismiss = viewModel::dismissError)
            }
            if (uiState.skippedImages > 0) {
                Text(
                    text = stringResource(R.string.import_skipped_images, uiState.skippedImages),
                    color = ScanFi.colors.inkSoft,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        thumbnail = { project, m ->
            // The page's own picture, always. A library whose books are blank is the most broken-looking thing
            // a scanner can show, so if no thumbnail has been written yet the page image is decoded instead.
            val path = project.coverThumbnailPath
                ?: project.pages.firstOrNull()?.thumbnailFilePath
                ?: project.pages.firstOrNull()?.originalFilePath
            if (path != null) {
                SampledLocalImage(
                    filePath = path,
                    maxLongEdgePx = 240,
                    bitmapLoader = bitmapLoader,
                    contentDescription = null,
                    modifier = m,
                )
            } else {
                ThumbPlaceholder(m)
            }
        },
    )
}
