package com.scanfi.app.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scanfi.app.BuildConfig
import com.scanfi.app.R
import com.scanfi.app.core.model.OcrSpeed
import com.scanfi.app.core.model.PreviewResolutionCap
import androidx.compose.material3.TextButton
import com.scanfi.app.core.ui.components.BscanCard
import com.scanfi.app.core.ui.components.BscanFormatters
import com.scanfi.app.core.ui.components.StatusTag
import com.scanfi.app.core.ui.icons.BscanIcons
import com.scanfi.app.core.ui.theme.BscanThemeTokens

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val extended = BscanThemeTokens.extendedColors
    val cacheClearedMsg = stringResource(R.string.settings_cache_cleared)
    val copiedMessage = stringResource(R.string.settings_diagnostics_copied)
    val scope = rememberCoroutineScope()
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.refreshStorageUsage()
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item(key = "header") {
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }

        if (uiState.statusMessage != null) {
            item(key = "status") {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = extended.successContainer,
                    border = BorderStroke(1.dp, extended.success.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = extended.success,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = uiState.statusMessage!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        // Debug builds only: proves the crash handler works instead of hoping it does. Pressing this
        // throws on the main thread exactly like a real crash, so the next launch must show the reason.
        if (com.scanfi.app.BuildConfig.DEBUG) {
            item(key = "crash_test") {
                BscanCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = stringResource(R.string.settings_crash_test_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(onClick = { throw RuntimeException("BScan crash test: this is a deliberate failure") }) {
                            Text(stringResource(R.string.settings_crash_test_action))
                        }
                    }
                }
            }
        }

        item(key = "ocr_section") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeader(
                    title = stringResource(R.string.settings_section_ocr),
                    icon = BscanIcons.Translate,
                )
                BscanCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = stringResource(R.string.settings_ocr_summary),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        uiState.ocrLanguages.forEachIndexed { idx, lang ->
                            if (idx > 0) {
                                HorizontalDivider(
                                    color = extended.borderSubtle,
                                    modifier = Modifier.padding(vertical = 8.dp),
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${lang.englishName} · ${lang.nativeName}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = buildString {
                                            append("Code: ${lang.tesseractCode}")
                                            if (lang.isRtl) append(" · RTL")
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = extended.textMuted,
                                    )
                                }
                                StatusTag(
                                    label = stringResource(if (lang.isInstalled) R.string.settings_ocr_installed else R.string.settings_ocr_not_installed),
                                )
                            }
                        }
                    }
                }
            }
        }

        item(key = "processing_section") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeader(
                    title = stringResource(R.string.settings_section_processing),
                    icon = BscanIcons.Memory,
                )
                BscanCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(
                                    text = stringResource(R.string.settings_auto_capture),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = stringResource(R.string.settings_auto_capture_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = uiState.processingPreferences.autoCapture,
                                onCheckedChange = viewModel::setAutoCapture,
                            )
                        }

                        HorizontalDivider(color = extended.borderSubtle)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(
                                    text = stringResource(R.string.settings_keep_short_readings),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = stringResource(R.string.settings_keep_short_readings_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = uiState.processingPreferences.keepShortReadings,
                                onCheckedChange = viewModel::setKeepShortReadings,
                            )
                        }

                        HorizontalDivider(color = extended.borderSubtle)

                        Text(
                            text = stringResource(R.string.settings_preview_quality),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.settings_preview_quality_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            PreviewResolutionCap.entries.forEach { cap ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    RadioButton(
                                        selected = uiState.processingPreferences.previewResolutionCap == cap,
                                        onClick = { viewModel.setPreviewResolutionCap(cap) },
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(
                                            when (cap) {
                                                PreviewResolutionCap.BALANCED -> R.string.preview_cap_balanced
                                                PreviewResolutionCap.CONSERVATIVE -> R.string.preview_cap_low
                                                PreviewResolutionCap.HIGH -> R.string.preview_cap_high
                                            },
                                        ),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = extended.borderSubtle)

                        Text(
                            text = stringResource(R.string.settings_ocr_speed),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.settings_ocr_speed_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            OcrSpeed.entries.forEach { speed ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    RadioButton(
                                        selected = uiState.processingPreferences.ocrSpeed == speed,
                                        onClick = { viewModel.setOcrSpeed(speed) },
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(
                                            when (speed) {
                                                OcrSpeed.FAST -> R.string.ocr_speed_fast
                                                OcrSpeed.BALANCED -> R.string.ocr_speed_balanced
                                                OcrSpeed.SHARP -> R.string.ocr_speed_sharp
                                            },
                                        ),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "storage_section") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeader(
                    title = stringResource(R.string.settings_section_storage),
                    icon = BscanIcons.Storage,
                )
                BscanCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        StorageRow(
                            label = stringResource(R.string.settings_storage_originals),
                            value = BscanFormatters.formatByteCount(
                                context,
                                uiState.storageUsage.originalsBytes,
                            ),
                        )
                        StorageRow(
                            label = stringResource(R.string.settings_storage_thumbnails),
                            value = BscanFormatters.formatByteCount(
                                context,
                                uiState.storageUsage.thumbnailsBytes,
                            ),
                        )
                        StorageRow(
                            label = stringResource(R.string.settings_storage_cache),
                            value = BscanFormatters.formatByteCount(
                                context,
                                uiState.storageUsage.cacheBytes,
                            ),
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        OutlinedButton(
                            onClick = { viewModel.clearPreviewCache(cacheClearedMsg) },
                            shape = MaterialTheme.shapes.small,
                            border = BorderStroke(1.dp, extended.borderStrong),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(
                                imageVector = BscanIcons.CleanCache,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.settings_clear_cache))
                        }
                    }
                }
            }
        }

        item(key = "update_section") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeader(
                    title = stringResource(R.string.settings_section_updates),
                    icon = BscanIcons.Refresh,
                )
                val updateVm: com.scanfi.app.feature.update.UpdateViewModel =
                    androidx.lifecycle.viewmodel.compose.viewModel(
                        factory = object : androidx.lifecycle.ViewModelProvider.Factory {
                            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                                @Suppress("UNCHECKED_CAST")
                                return com.scanfi.app.feature.update.UpdateViewModel(
                                    cacheDir = context.cacheDir,
                                    signerMatches = { apk ->
                                        com.scanfi.app.feature.update.ApkSigner.matchesInstalled(context, apk)
                                    },
                                    // The base a delta patch is applied to. Without this the update path can
                                    // only ever download the whole APK, however good the published patch is.
                                    installedApk = { com.scanfi.app.feature.update.installedApkFile(context) },
                                ) as T
                            }
                        },
                    )
                val updateState by updateVm.state.collectAsStateWithLifecycle()
                com.scanfi.app.feature.update.UpdateSection(
                    state = updateState,
                    onCheck = updateVm::check,
                    onDownload = updateVm::download,
                    onDismiss = updateVm::dismissError,
                )
            }
        }

        // The one thing he needs when something goes wrong: a text he can paste into a chat. Versions, counts,
        // the last crash and the last timings, and nothing personal.
        item(key = "support_section") {
            DiagnosticsSection(copied = copied, copiedMessage = copiedMessage, onCopy = {
                scope.launch {
                    val ok = com.scanfi.app.core.diagnostics.copyDiagnostics(context, copiedMessage)
                    if (ok) copied = true
                }
            })
        }

        item(key = "about_section") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeader(
                    title = stringResource(R.string.settings_section_about),
                    icon = BscanIcons.Shield,
                )
                BscanCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.settings_privacy_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = stringResource(R.string.settings_privacy_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        HorizontalDivider(
                            color = extended.borderSubtle,
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                        StorageRow(
                            label = stringResource(R.string.settings_version_label),
                            value = BuildConfig.VERSION_NAME,
                        )
                        StorageRow(
                            label = stringResource(R.string.settings_app_id_label),
                            value = BuildConfig.APPLICATION_ID,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    icon: ImageVector,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
    }
}

@Composable
private fun StorageRow(
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * The support block: one button that puts the diagnostics text on the clipboard, and a line that says it worked.
 * Split out so a test can render it on its own, far from the rest of the settings list.
 */
@Composable
internal fun DiagnosticsSection(
    copied: Boolean,
    copiedMessage: String,
    onCopy: () -> Unit,
) {
    val extended = BscanThemeTokens.extendedColors
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader(
            title = stringResource(R.string.settings_section_support),
            icon = BscanIcons.Info,
        )
        BscanCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.settings_diagnostics_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = onCopy,
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, extended.borderStrong),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = BscanIcons.Copy,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.settings_diagnostics_copy))
                }
                if (copied) {
                    Text(
                        text = copiedMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}
