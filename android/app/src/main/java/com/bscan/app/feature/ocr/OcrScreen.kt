package com.bscan.app.feature.ocr

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bscan.app.R
import com.bscan.app.ocr.OcrEngineChoice
import com.bscan.app.ocr.OcrLanguageChoice
import com.bscan.app.processing.OcrPrepMode

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun OcrScreen(viewModel: OcrViewModel, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val ui by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val pages = ui.project?.pages.orEmpty().filter { viewModel.onlyPage == null || it.id == viewModel.onlyPage }
    val withText = pages.withIndex().filter { !it.value.ocrText.isNullOrBlank() }
    val joined = withText.joinToString("\n\n") { (i, p) ->
        if (pages.size > 1) "--- ${i + 1} ---\n${p.ocrText}" else p.ocrText.orEmpty()
    }
    val copiedMsg = stringResource(R.string.ocr_copied)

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
        Column(Modifier.fillMaxSize().padding(inner).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.ocr_engine), style = MaterialTheme.typography.labelMedium)
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
            }
            if (ui.engine == OcrEngineChoice.TESSERACT) Text(stringResource(R.string.ocr_language), style = MaterialTheme.typography.labelMedium)
            if (ui.engine == OcrEngineChoice.TESSERACT) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
            Text(stringResource(R.string.ocr_prep), style = MaterialTheme.typography.labelMedium)
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
            ui.usedAutoCrop?.let {
                Text(
                    stringResource(if (it) R.string.ocr_used_autocrop else R.string.ocr_used_nocrop),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(stringResource(R.string.ocr_print_note), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (ui.running) {
                Text(stringResource(R.string.ocr_running, ui.currentPageNumber, ui.totalPages, ui.percent), style = MaterialTheme.typography.bodyMedium)
                LinearProgressIndicator(progress = { ui.percent / 100f }, modifier = Modifier.fillMaxWidth())
                OutlinedButton(onClick = viewModel::cancel) { Text(stringResource(R.string.ocr_cancel)) }
            } else {
                Button(onClick = viewModel::start, enabled = pages.isNotEmpty(), shape = MaterialTheme.shapes.small) {
                    Text(if (viewModel.onlyPage != null) stringResource(R.string.ocr_run_page) else stringResource(R.string.ocr_run_all))
                }
            }
            ui.error?.let {
                Text(stringResource(R.string.ocr_error, it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = viewModel::dismissError) { Text(stringResource(R.string.action_dismiss)) }
            }
            if (joined.isNotBlank()) {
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
            }
            LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (withText.isEmpty() && !ui.running) {
                    item { Text(stringResource(R.string.ocr_no_result_yet), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                items(pages, key = { it.id }) { page ->
                    val text = page.ocrText
                    if (text != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (pages.size > 1) {
                                Text(stringResource(R.string.ocr_page_header, pages.indexOf(page) + 1), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            }
                            if (text.isBlank()) {
                                Text(stringResource(R.string.ocr_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                // TextDirection.Content picks RTL for Arabic and LTR for English per paragraph.
                                SelectionContainer {
                                    Text(text, style = TextStyle(textDirection = TextDirection.Content, color = MaterialTheme.colorScheme.onSurface, fontSize = MaterialTheme.typography.bodyLarge.fontSize, lineHeight = MaterialTheme.typography.bodyLarge.lineHeight), modifier = Modifier.fillMaxWidth())
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
