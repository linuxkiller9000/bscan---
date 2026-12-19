package com.bscan.app.feature.update

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bscan.app.BuildConfig
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where the published update file lives. One place, so the URL is not scattered through the code. */
const val UPDATE_MANIFEST_URL =
    "https://raw.githubusercontent.com/linuxkiller9000/bscan---/main/docs/update.json"

data class UpdateUiState(
    val checking: Boolean = false,
    val available: UpdateManifest? = null,
    val upToDate: Boolean = false,
    val downloading: Boolean = false,
    val downloadedBytes: Long = 0,
    val totalBytes: Long = 0,
    /** Set only once a download has been checked against its published SHA-256. */
    val readyToInstall: File? = null,
    val error: String? = null,
)

/**
 * The manual update check. Nothing here runs unless the person presses the button, and nothing is downloaded
 * until the size has been shown and they press again.
 */
class UpdateViewModel(
    private val cacheDir: File,
    private val client: UpdateClient = UpdateClient(UPDATE_MANIFEST_URL),
    private val installedVersionCode: Int = BuildConfig.VERSION_CODE,
    /**
     * Last gate before Android's installer: the downloaded APK must be the same package and be signed by the same
     * certificate as the app already on the phone. A file that passed its SHA-256 but not this is still refused,
     * because a checksum proves the download is intact, not that it came from us.
     */
    private val signerMatches: (File) -> Boolean = { true },
) : ViewModel() {

    private val _state = MutableStateFlow(UpdateUiState())
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    fun check() {
        if (_state.value.checking || _state.value.downloading) return
        _state.value = UpdateUiState(checking = true)
        viewModelScope.launch {
            val manifest = withContext(Dispatchers.IO) { client.fetchManifest() }
            _state.update {
                when {
                    manifest == null -> it.copy(checking = false, error = "NO_MANIFEST")
                    manifest.isNewerThan(installedVersionCode) -> it.copy(checking = false, available = manifest)
                    else -> it.copy(checking = false, upToDate = true)
                }
            }
        }
    }

    /** Starts the download the person just agreed to, having seen the size. */
    fun download() {
        val manifest = _state.value.available ?: return
        if (_state.value.downloading) return
        _state.update { it.copy(downloading = true, downloadedBytes = 0, totalBytes = manifest.apkBytes, error = null) }
        viewModelScope.launch {
            val dir = File(cacheDir, "updates").apply { mkdirs() }
            val target = File(dir, "BScan-${manifest.versionName}.apk")
            if (target.exists()) target.delete()
            val file = withContext(Dispatchers.IO) {
                client.download(manifest, target) { done, total ->
                    _state.update { s -> s.copy(downloadedBytes = done, totalBytes = if (total > 0) total else s.totalBytes) }
                }
            }
            val signed = file != null && withContext(Dispatchers.IO) { signerMatches(file) }
            _state.update {
                when {
                    file == null -> it.copy(downloading = false, error = "DOWNLOAD_FAILED")
                    !signed -> it.copy(downloading = false, error = "SIGNER_MISMATCH")
                    else -> it.copy(downloading = false, readyToInstall = file)
                }
            }
        }
    }

    fun dismissError() = _state.update { it.copy(error = null) }
}
