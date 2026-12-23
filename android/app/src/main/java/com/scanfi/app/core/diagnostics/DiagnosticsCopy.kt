package com.scanfi.app.core.diagnostics

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import com.scanfi.app.BscanApplication

/**
 * Puts the diagnostics text on the clipboard so he can paste it into a chat.
 *
 * Returns false when the text could not be built or copied, so a caller can stay quiet instead of claiming it
 * worked.
 */
suspend fun copyDiagnostics(context: Context, doneMessage: String): Boolean {
    val app = context.applicationContext as? BscanApplication ?: return false
    val text = runCatching { app.container.diagnosticsText() }.getOrNull() ?: return false
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
    clipboard.setPrimaryClip(ClipData.newPlainText("BScan diagnostics", text))
    // Android 13 and up shows its own copy confirmation; older versions get a toast of ours.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(context, doneMessage, Toast.LENGTH_SHORT).show()
    }
    return true
}
