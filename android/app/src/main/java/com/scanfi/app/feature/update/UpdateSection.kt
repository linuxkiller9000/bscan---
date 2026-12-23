package com.scanfi.app.feature.update

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.scanfi.app.BuildConfig
import com.scanfi.app.R
import com.scanfi.app.core.ui.components.BscanCard
import com.scanfi.app.core.ui.icons.BscanIcons
import com.scanfi.app.core.ui.theme.BscanThemeTokens
import java.io.File

/**
 * The manual update check, as one block in Settings.
 *
 * Three deliberate steps, each one a press: check, then download (the size is on screen before that press), then
 * install. Nothing happens on its own, and the app never asks the network for anything else.
 */
@Composable
internal fun UpdateSection(state: UpdateUiState, onCheck: () -> Unit, onDownload: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val extended = BscanThemeTokens.extendedColors
    BscanCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = stringResource(R.string.settings_update_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(R.string.settings_update_installed, BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            when {
                state.downloading -> {
                    val total = if (state.totalBytes > 0) state.totalBytes else 1
                    LinearProgressIndicator(
                        progress = { (state.downloadedBytes.toFloat() / total).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = stringResource(
                            R.string.settings_update_progress,
                            megabytes(state.downloadedBytes),
                            megabytes(state.totalBytes),
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                state.readyToInstall != null -> {
                    Text(
                        text = stringResource(R.string.settings_update_ready),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (!context.packageManager.canRequestPackageInstalls()) {
                        Text(
                            text = stringResource(R.string.settings_update_allow_install),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            val canInstall = context.packageManager.canRequestPackageInstalls()
                            context.startActivity(UpdateInstall.intent(context, state.readyToInstall, canInstall))
                        },
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, extended.borderStrong),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.settings_update_install)) }
                }

                state.available != null -> {
                    // The number on screen is what the press will download: the delta when this phone can use one,
                    // the whole APK otherwise. The full size is still shown so the trade is visible.
                    val delta = state.patchBytes
                    Text(
                        text = stringResource(
                            R.string.settings_update_available,
                            state.available.versionName,
                            megabytes(if (delta > 0) delta else state.available.apkBytes),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (delta > 0) {
                        Text(
                            text = stringResource(R.string.settings_update_patch, megabytes(state.available.apkBytes)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedButton(
                        onClick = onDownload,
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, extended.borderStrong),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.settings_update_download)) }
                }

                state.upToDate -> {
                    Text(
                        text = stringResource(R.string.settings_update_none),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            if (state.error != null) {
                Text(
                    text = stringResource(
                        if (state.error == "BASE_MISMATCH") R.string.settings_update_base_mismatch
                        else R.string.settings_update_failed,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_dismiss)) }
            }

            if (!state.checking && !state.downloading && state.readyToInstall == null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = onCheck,
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, extended.borderStrong),
                    ) {
                        Icon(BscanIcons.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.settings_update_check))
                    }
                }
            }
            if (state.checking) {
                Text(
                    text = stringResource(R.string.settings_update_checking),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun megabytes(bytes: Long): String = "%.1f MB".format(bytes / (1024.0 * 1024.0))
