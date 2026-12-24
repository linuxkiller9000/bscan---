package com.scanfi.app.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.scanfi.app.R
import com.scanfi.app.core.model.ScanProject
import com.scanfi.app.core.ui.icons.BscanIcons
import com.scanfi.app.core.ui.theme.ScanFi
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The library. One thing on the screen: the scans he has, newest first, with one way to add another.
 *
 * The old home was a menu - two big buttons for scanning and importing - with a "recent projects" list bolted
 * under it. That made the app open on a choice instead of on his work. Here the work is the screen, and the one
 * action sits where a thumb already is.
 */
@Composable
fun HomeLibrary(
    projects: List<ScanProject>,
    onOpen: (String) -> Unit,
    onScan: () -> Unit,
    onImport: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
    /** Anything the screen must say above the list: a crash from last run, an import that failed. */
    banners: @Composable ColumnScope.() -> Unit = {},
    /** Shown instead of the list while an import runs. */
    importing: String? = null,
    thumbnail: @Composable (ScanProject, Modifier) -> Unit,
) {
    val colors = ScanFi.colors
    val tokens = ScanFi.tokens
    Box(modifier = modifier.fillMaxSize().background(colors.canvas)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = tokens.margin, end = tokens.margin, top = tokens.gapL, bottom = 132.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(tokens.gapS),
        ) {
            item(key = "title") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.scanfi_home_title),
                        style = MaterialTheme.typography.displaySmall,
                        color = colors.ink,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = stringResource(R.string.scanfi_settings),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.inkSoft,
                        modifier = Modifier
                            .clip(tokens.pill)
                            .clickable(onClick = onSettings)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }

            item(key = "banners") { Column { banners() } }

            if (importing != null) {
                item(key = "importing") {
                    Text(importing, style = MaterialTheme.typography.bodyMedium, color = colors.inkSoft)
                }
            }

            if (projects.isEmpty()) {
                item(key = "empty") {
                    Column(modifier = Modifier.padding(top = tokens.gapXl)) {
                        Text(
                            text = stringResource(R.string.scanfi_home_empty_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = colors.ink,
                        )
                        Spacer(Modifier.height(tokens.gapS))
                        Text(
                            text = stringResource(R.string.scanfi_home_empty_body),
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.inkSoft,
                        )
                    }
                }
            } else {
                items(projects, key = { it.id }) { project ->
                    ScanRow(project = project, onOpen = { onOpen(project.id) }, thumbnail = thumbnail)
                }
            }
        }

        // The one action: a pill at the bottom of the screen where the thumb rests, with the quiet second way in
        // beside it rather than competing with it.
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(start = tokens.margin, end = tokens.margin, bottom = tokens.gapL),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(tokens.gapS),
        ) {
            Surface(
                onClick = onScan,
                shape = tokens.pill,
                color = colors.accent,
                contentColor = colors.onAccent,
                modifier = Modifier.weight(1f).height(58.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 22.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(BscanIcons.DocumentScanner, contentDescription = null, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(tokens.gapS))
                    Text(stringResource(R.string.scanfi_home_scan), style = MaterialTheme.typography.labelLarge)
                }
            }
            Surface(
                onClick = onImport,
                shape = tokens.pill,
                color = colors.surface,
                contentColor = colors.ink,
                modifier = Modifier.height(58.dp),
            ) {
                Row(
                    modifier = Modifier.height(58.dp).padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.scanfi_home_import), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun ScanRow(
    project: ScanProject,
    onOpen: () -> Unit,
    thumbnail: @Composable (ScanProject, Modifier) -> Unit,
) {
    val colors = ScanFi.colors
    val tokens = ScanFi.tokens
    Surface(
        onClick = onOpen,
        shape = tokens.card,
        color = colors.surface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(tokens.gapM),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            thumbnail(project, Modifier.size(width = 46.dp, height = 58.dp).clip(tokens.thumb))
            Spacer(Modifier.width(tokens.gapM))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = project.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = rowMeta(project),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkSoft,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun rowMeta(project: ScanProject): String {
    val pages = pluralStringResource(R.plurals.scanfi_pages, project.pageCount, project.pageCount)
    val date = remember(project.updatedAtEpochMs) {
        SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(project.updatedAtEpochMs))
    }
    return "$pages · $date"
}

/** A thumbnail that is a quiet tone rather than a hole when a page has none. */
@Composable
fun ThumbPlaceholder(modifier: Modifier = Modifier, tone: Color = ScanFi.colors.accentWash) {
    Box(modifier.background(tone))
}
