package com.scanfi.app.core.diagnostics

import android.content.ClipboardManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The whole way through, with the real application: press the button, read what the clipboard holds.
 * This is the part a screenshot cannot show.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class DiagnosticsClipboardTest {

    @Test
    fun copyingDiagnosticsPutsTheReportOnTheClipboard() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        val copied = runBlocking { copyDiagnostics(context, "copied") }

        assertTrue("copy reported failure", copied)
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
        assertTrue("clipboard was empty", text.isNotEmpty())
        assertTrue(text, text.startsWith("BScan diagnostics"))
        assertTrue(text, text.contains("android: "))
        assertTrue(text, text.contains("app: "))
        assertTrue(text, text.contains("library: "))
        assertTrue(text, text.contains("last crash: "))
    }
}
