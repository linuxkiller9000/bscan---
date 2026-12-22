package com.scanfi.app.feature.projects

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scanfi.app.R
import com.scanfi.app.core.data.storage.SampledBitmapLoader
import com.scanfi.app.core.model.ScanProject
import com.scanfi.app.core.ui.components.BscanEmptyState
import com.scanfi.app.core.ui.components.BscanErrorBanner
import com.scanfi.app.core.ui.components.BscanLoadingRow
import com.scanfi.app.core.ui.components.ProjectListItemCard
import com.scanfi.app.core.ui.icons.BscanIcons
import com.scanfi.app.core.ui.theme.BscanThemeTokens
import com.scanfi.app.feature.importmedia.rememberGalleryImagePicker

@Composable
fun ProjectsScreen(
    viewModel: ProjectsViewModel,
    bitmapLoader: SampledBitmapLoader,
    onOpenProject: (String) -> Unit,
    /** A search hit opens that page in the editor, wherever in the library it lives. */
    onOpenPage: (projectId: String, pageId: String) -> Unit = { _, _ -> },
    /** Opens the reading screen for a project whose pages were not all read. */
    onReadProject: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val importFallbackError = stringResource(R.string.preview_import_error)

    var projectPendingDelete by remember { mutableStateOf<ScanProject?>(null) }
    var projectPendingRename by remember { mutableStateOf<ScanProject?>(null) }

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

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "title_row") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.projects_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                FilledTonalButton(
                    onClick = { if (!uiState.isImporting) launchGalleryPicker() },
                    shape = MaterialTheme.shapes.small,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.action_import_photos))
                }
            }
        }

        item(key = "search") {
            OutlinedTextField(
                value = uiState.query,
                onValueChange = viewModel::setQuery,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.small,
                label = { Text(stringResource(R.string.search_hint)) },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                    if (uiState.query.isNotEmpty()) {
                        IconButton(onClick = { viewModel.setQuery("") }) {
                            Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.search_clear))
                        }
                    }
                },
            )
        }

        if (uiState.query.trim().length >= 2) {
            if (uiState.searchFailed && !uiState.searching) {
                item(key = "search_failed") {
                    Text(
                        text = stringResource(R.string.search_failed),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            if (uiState.hits.isEmpty() && !uiState.searching && !uiState.searchFailed) {
                item(key = "search_none") {
                    Text(
                        text = stringResource(R.string.search_no_hits),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            items(uiState.hits, key = { "hit_" + it.pageId }) { hit ->
                SearchHitRow(
                    hit = hit,
                    query = uiState.query,
                    onClick = { onOpenPage(hit.projectId, hit.pageId) },
                )
            }
            return@LazyColumn
        }

        if (uiState.errorMessage != null) {
            item(key = "error") {
                BscanErrorBanner(
                    message = uiState.errorMessage!!,
                    onDismiss = viewModel::dismissError,
                )
            }
        }

        if (uiState.skippedImages > 0) {
            item(key = "skipped_images") {
                Text(
                    text = stringResource(R.string.import_skipped_images, uiState.skippedImages),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        if (uiState.isImporting) {
            item(key = "importing") {
                BscanLoadingRow(
                    label = if (uiState.importTotal > 0) {
                        stringResource(R.string.import_progress, uiState.importDone, uiState.importTotal)
                    } else {
                        stringResource(R.string.preview_importing)
                    },
                )
            }
        }

        if (uiState.projects.isEmpty()) {
            item(key = "empty") {
                BscanEmptyState(
                    title = stringResource(R.string.projects_empty_title),
                    body = stringResource(R.string.projects_empty_body),
                    icon = BscanIcons.Folder,
                    action = {
                        Button(
                            onClick = { if (!uiState.isImporting) launchGalleryPicker() },
                            shape = MaterialTheme.shapes.small,
                        ) {
                            Text(text = stringResource(R.string.action_import_photos))
                        }
                    },
                )
            }
        } else {
            items(
                items = uiState.projects,
                key = { it.id },
            ) { project ->
                ProjectListItemCard(
                    project = project,
                    bitmapLoader = bitmapLoader,
                    onClick = { onOpenProject(project.id) },
                    onRenameClick = { projectPendingRename = project },
                    onDeleteClick = { projectPendingDelete = project },
                    onReadUnreadClick = { onReadProject(project.id) },
                )
            }
        }
    }

    projectPendingDelete?.let { project ->
        AlertDialog(
            onDismissRequest = { projectPendingDelete = null },
            containerColor = BscanThemeTokens.extendedColors.surfaceElevated,
            title = { Text(stringResource(R.string.dialog_delete_title)) },
            text = { Text(stringResource(R.string.dialog_delete_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteProject(project.id)
                        projectPendingDelete = null
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { projectPendingDelete = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    projectPendingRename?.let { project ->
        var text by remember(project.id) { mutableStateOf(project.name) }
        AlertDialog(
            onDismissRequest = { projectPendingRename = null },
            containerColor = BscanThemeTokens.extendedColors.surfaceElevated,
            title = { Text(stringResource(R.string.dialog_rename_title)) },
            text = {
                Column {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        label = { Text(stringResource(R.string.dialog_rename_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = text.isNotBlank(),
                    onClick = {
                        viewModel.renameProject(project.id, text)
                        projectPendingRename = null
                    },
                ) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { projectPendingRename = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

/** One page that contains what he typed, with enough of the sentence around it to recognise it. */
@Composable
internal fun SearchHitRow(
    hit: com.scanfi.app.core.data.db.PageSearchRow,
    /** What he typed: the snippet is shown around that, not around the page title. */
    query: String,
    onClick: () -> Unit,
) {
    val text = hit.text.orEmpty()
    val snippet = remember(text, query) { snippetAround(text, query) }
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp)) {
            // Arabic and English must read as the same heading. Measured on the two rows: the Arabic face
            // puts down 0.19 ink in its box against 0.29 for the Latin bold at the same size, so it reads
            // lighter, while its body height (33px at 14sp/3x) is already above the Latin x-height (23px) and
            // close to the cap height (30px) - the size was never the problem, the stroke weight was. Asking
            // for 900 forces synthesis on a face that has no black weight, which brings the Arabic to 0.26.
            val heading = MaterialTheme.typography.titleSmall.copy(
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                fontSize = MaterialTheme.typography.titleSmall.fontSize * 1.05f,
                fontSynthesis = androidx.compose.ui.text.font.FontSynthesis.All,
            )
            Text(
                hit.projectName,
                style = headingFor(hit.projectName, heading).copy(fontSize = heading.fontSize * 0.85f),
                color = MaterialTheme.colorScheme.primary,
            )
            Text(hit.pageName, style = headingFor(hit.pageName, heading))
            if (snippet.isNotEmpty()) {
                Text(
                    snippet,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Arabic letters, including the presentation forms a shaped word can arrive in. */
internal fun hasArabicLetters(text: String): Boolean = text.any { c ->
    val block = Character.UnicodeBlock.of(c)
    block == Character.UnicodeBlock.ARABIC ||
        block == Character.UnicodeBlock.ARABIC_PRESENTATION_FORMS_A ||
        block == Character.UnicodeBlock.ARABIC_PRESENTATION_FORMS_B
}

/**
 * The heading style for one line. Arabic gets the heaviest weight asked for, so a face without a black cut
 * is emboldened by synthesis instead of drawing thinner than the Latin next to it.
 */
internal fun headingFor(text: String, heading: androidx.compose.ui.text.TextStyle): androidx.compose.ui.text.TextStyle =
    if (hasArabicLetters(text)) heading.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Black) else heading

/** A couple of lines of context around the first occurrence, so a hit is recognisable at a glance. */
internal fun snippetAround(text: String, needle: String, radius: Int = 60): String {
    if (text.isBlank()) return ""
    val i = com.scanfi.app.core.data.search.SearchText.findLoose(text, needle)
    val start = if (i <= 0) 0 else (i - radius).coerceAtLeast(0)
    val end = if (i < 0) (radius * 2).coerceAtMost(text.length) else (i + needle.length + radius).coerceAtMost(text.length)
    return text.substring(start, end).replace('\n', ' ').trim()
}
