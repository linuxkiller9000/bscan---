package com.scanfi.app.feature.update

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scanfi.app.BuildConfig
import com.scanfi.app.core.update.DeltaPatch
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
    "https://raw.githubusercontent.com/linuxkiller9000/bscan---/scanfi/docs/scanfi/update.json"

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
    /** Size of the delta this phone can use, or 0 when the whole APK has to be downloaded. */
    val patchBytes: Long = 0,
    /** True when the installed APK was not the one the patch was built from, so the whole APK is the only way. */
    val patchRejected: Boolean = false,
)

/**
 * The manual update check. Nothing here runs unless the person presses the button, and nothing is downloaded
 * until the size has been shown and they press again.
 */
/**
 * The APK file Android installed for this app: the base a delta patch is applied to.
 *
 * The view model takes this as a supplier, and that supplier defaulted to null while nothing passed one, so every
 * update took the whole-APK path and every published patch went unused. It has to be a real file, and it has to be
 * wired at the construction site - this function is the one expression that supplies it.
 */
fun installedApkFile(context: Context): File = File(context.applicationInfo.sourceDir)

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
    /** The APK file of the app that is installed right now; the base a patch is applied to. */
    private val installedApk: () -> File? = { null },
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
                    manifest.isNewerThan(installedVersionCode) -> it.copy(
                        checking = false,
                        available = manifest,
                        patchBytes = manifest.patchFor(installedVersionCode)?.bytes ?: 0L,
                    )
                    else -> it.copy(checking = false, upToDate = true)
                }
            }
        }
    }

    /** Starts the download the person just agreed to, having seen the size. */
    fun download() {
        val manifest = _state.value.available ?: return
        if (_state.value.downloading) return
        val patch = manifest.patchFor(installedVersionCode)
        val expectedBytes = patch?.bytes ?: manifest.apkBytes
        _state.update {
            it.copy(downloading = true, downloadedBytes = 0, totalBytes = expectedBytes, error = null)
        }
        viewModelScope.launch {
            val dir = File(cacheDir, "updates").apply { mkdirs() }
            val file = withContext(Dispatchers.IO) {
                if (patch != null) {
                    // Delta: download the patch, apply it to the installed APK, and keep the result only if it is
                    // exactly the published file.
                    val patchFile = File(dir, "BScan-${manifest.versionName}.patch")
                    if (patchFile.exists()) patchFile.delete()
                    val downloaded = client.download(
                        UpdateManifest(
                            versionCode = manifest.versionCode,
                            versionName = manifest.versionName,
                            apkUrl = patch.url,
                            apkBytes = patch.bytes,
                            sha256 = patch.sha256,
                        ),
                        patchFile,
                    ) { done, total -> _state.update { s -> s.copy(downloadedBytes = done, totalBytes = if (total > 0) total else s.totalBytes) } }
                    if (downloaded == null) return@withContext null
                    val base = installedApk()
                    if (base == null || !base.isFile) {
                        patchFile.delete()
                        // No installed APK means no base to patch against. Say so and drop the delta from the
                        // offer, so the next press downloads the whole app instead of failing the same way again.
                        _state.update { it.copy(patchRejected = true, patchBytes = 0) }
                        return@withContext null
                    }
                    // The patch was built against one exact file. A matching versionCode is not enough: if the
                    // installed APK's bytes are not the ones the patch expects, the rebuild cannot be trusted.
                    if (sha256Of(base) != patch.fromSha256) {
                        patchFile.delete()
                        // The delta cannot be used on this build. Drop it from the offer so the next press
                        // downloads the whole APK, at the full size now shown, rather than failing the same way.
                        _state.update { it.copy(patchRejected = true, patchBytes = 0) }
                        return@withContext null
                    }
                    val rebuilt = File(dir, "BScan-${manifest.versionName}.apk")
                    if (rebuilt.exists()) rebuilt.delete()
                    val applied = runCatching { DeltaPatch.apply(base, patchFile, rebuilt) }.isSuccess
                    patchFile.delete()
                    if (!applied) return@withContext null
                    // The reconstruction must be the published file, byte for byte.
                    if (sha256Of(rebuilt) != manifest.sha256) {
                        rebuilt.delete()
                        return@withContext null
                    }
                    rebuilt
                } else {
                    val target = File(dir, "BScan-${manifest.versionName}.apk")
                    if (target.exists()) target.delete()
                    client.download(manifest, target) { done, total ->
                        _state.update { s -> s.copy(downloadedBytes = done, totalBytes = if (total > 0) total else s.totalBytes) }
                    }
                }
            }
            val signed = file != null && withContext(Dispatchers.IO) { signerMatches(file) }
            _state.update {
                when {
                    file == null -> it.copy(
                        downloading = false,
                        error = when {
                            it.patchRejected -> "BASE_MISMATCH"
                            patch != null -> "PATCH_FAILED"
                            else -> "DOWNLOAD_FAILED"
                        },
                    )
                    !signed -> it.copy(downloading = false, error = "SIGNER_MISMATCH")
                    else -> it.copy(downloading = false, readyToInstall = file)
                }
            }
        }
    }

    private fun sha256Of(file: File): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun dismissError() = _state.update { it.copy(error = null) }
}
