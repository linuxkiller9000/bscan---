package com.scanfi.app.feature.export

import android.content.Intent
import android.net.Uri
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.Switch
import com.scanfi.app.R
import com.scanfi.app.export.PdfQuality

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportScreen(viewModel: ExportViewModel, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val ui by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val savedMsg = stringResource(R.string.export_saved)

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri: Uri? ->
        val file = ui.file
        if (uri != null && file != null) {
            try {
                val out = context.contentResolver.openOutputStream(uri)
                    ?: throw java.io.IOException("The chosen folder did not accept the file")
                out.use { o -> file.inputStream().use { it.copyTo(o) } }
                Toast.makeText(context, savedMsg, Toast.LENGTH_SHORT).show()
            } catch (t: Throwable) {
                viewModel.reportError(t.localizedMessage ?: t.toString())
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.export_title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.nav_back)) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background, titleContentColor = MaterialTheme.colorScheme.onBackground),
            )
        },
    ) { inner ->
        Column(Modifier.fillMaxSize().padding(inner).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val pageCount = ui.project?.pages?.size ?: 0
            if (pageCount == 0) Text(stringResource(R.string.export_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.export_quality), style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PdfQuality.entries.forEach { q ->
                    FilterChip(
                        selected = ui.quality == q,
                        enabled = !ui.working,
                        onClick = { viewModel.setQuality(q) },
                        label = {
                            Text(
                                when (q) {
                                    PdfQuality.SMALL -> stringResource(R.string.export_q_small)
                                    PdfQuality.BALANCED -> stringResource(R.string.export_q_balanced)
                                    PdfQuality.HIGH -> stringResource(R.string.export_q_high)
                                },
                            )
                        },
                    )
                }
            }
            if (pageCount > 1) {
                PageRangeRow(
                    range = ui.range,
                    pageCount = pageCount,
                    enabled = !ui.working,
                    onChange = viewModel::setRange,
                )
            }
            val searchable by viewModel.searchable.collectAsStateWithLifecycle()
            SearchablePdfRow(checked = searchable, enabled = !ui.working, onChange = viewModel::setSearchable)
            if (ui.working) {
                Text(stringResource(R.string.export_progress, (ui.done + 1).coerceAtMost(ui.total), ui.total))
                LinearProgressIndicator(progress = { if (ui.total == 0) 0f else ui.done / ui.total.toFloat() }, modifier = Modifier.fillMaxWidth())
            } else {
                Button(onClick = viewModel::createPdf, enabled = pageCount > 0, shape = MaterialTheme.shapes.small) {
                    val picked = ui.range.count(pageCount)
                    Text(
                        if (picked in 1 until pageCount) {
                            stringResource(R.string.export_create_range, picked)
                        } else {
                            stringResource(R.string.export_create)
                        },
                    )
                }
            }
            // A failure with a known reason is said in the person's own language; anything else keeps the
            // detail the system gave us inside a localised frame.
            val reasonText = when (ui.errorReason) {
                com.scanfi.app.export.ExportException.Reason.NO_PAGES -> stringResource(R.string.export_error_no_pages)
                com.scanfi.app.export.ExportException.Reason.NONE_READABLE -> stringResource(R.string.export_error_none_readable)
                com.scanfi.app.export.ExportException.Reason.WRITE_FAILED -> stringResource(R.string.export_error_write_failed)
                else -> null
            }
            (reasonText ?: ui.error?.let { stringResource(R.string.export_error, it) })?.let {
                Text(it, color = MaterialTheme.colorScheme.error)
            }
            ui.file?.let { file ->
                Text(stringResource(R.string.export_ready, file.name), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.export_pages_size, ui.exportedPages, Formatter.formatShortFileSize(context, file.length())),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (ui.skippedPages > 0) {
                    Text(
                        stringResource(R.string.export_skipped_pages, ui.skippedPages),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(shape = MaterialTheme.shapes.small, onClick = {
                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "application/pdf"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            clipData = android.content.ClipData.newRawUri(null, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(send, null))
                    }) { Text(stringResource(R.string.export_share)) }
                    OutlinedButton(shape = MaterialTheme.shapes.small, onClick = { saveLauncher.launch(file.name) }) {
                        Text(stringResource(R.string.export_save))
                    }
                    // He should be able to check the result before sending it to anyone.
                    OutlinedButton(
                        shape = MaterialTheme.shapes.small,
                        onClick = {
                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                            val view = Intent(Intent.ACTION_VIEW).apply {
                                setDataAndType(uri, "application/pdf")
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            runCatching { context.startActivity(view) }
                                .onFailure { viewModel.reportError(context.getString(R.string.export_no_viewer)) }
                        },
                    ) { Text(stringResource(R.string.export_open)) }
                }
            }
        }
    }
}

/**
 * Which pages to write. Two ends, each moved a page at a time, because a chapter is sixty pages and a slider
 * cannot land on page twelve. Both ends stay inside the project and the right way round.
 */
@Composable
internal fun PageRangeRow(
    range: com.scanfi.app.export.PageRange,
    pageCount: Int,
    enabled: Boolean,
    onChange: (Int, Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.export_range), style = MaterialTheme.typography.labelMedium)
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StepControl(
                label = stringResource(R.string.export_range_from, range.from),
                enabled = enabled && range.from > 1,
                onStep = { onChange(range.from - 1, range.to) },
            )
            StepControl(
                label = stringResource(R.string.export_range_to, range.to),
                enabled = enabled && range.to < pageCount,
                onStep = { onChange(range.from, range.to + 1) },
            )
            Text(
                stringResource(R.string.export_range_count, range.count(pageCount), pageCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (range.from != 1 || range.to != pageCount) {
                TextButton(onClick = { onChange(1, pageCount) }, enabled = enabled) {
                    Text(stringResource(R.string.export_range_all))
                }
            }
        }
    }
}

@Composable
private fun StepControl(label: String, enabled: Boolean, onStep: () -> Unit) {
    OutlinedButton(onClick = onStep, enabled = enabled, shape = MaterialTheme.shapes.small) {
        Text(label)
    }
}

/** The searchable-PDF switch, kept separate so a screenshot test can render it without a ViewModel. */
@Composable
internal fun SearchablePdfRow(checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        // Room between the words and the switch: without it the last word on a line touches it.
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(stringResource(R.string.export_searchable), style = MaterialTheme.typography.labelMedium)
            Text(
                stringResource(R.string.export_searchable_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, enabled = enabled, onCheckedChange = onChange)
    }
}
