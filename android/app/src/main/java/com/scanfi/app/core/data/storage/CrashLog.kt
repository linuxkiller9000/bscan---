package com.scanfi.app.core.data.storage

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The app can die on a phone nobody is watching, and then there is nothing to report: the window closes and
 * the reason is gone. This keeps the last crash on disk so the home screen can show it and he can copy it.
 *
 * Deliberately small and offline: one file, the time, the exception and the top of the stack, no personal
 * data beyond what the crash itself contains.
 */
object CrashLog {
    private const val FILE_NAME = "last-crash.txt"
    private const val MAX_CHARS = 4000

    private fun file(context: Context) = File(File(context.filesDir, "diagnostics"), FILE_NAME)

    /** Installs the handler. Anything the previous handler did still happens. */
    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { write(app, thread, error) }
            previous?.uncaughtException(thread, error)
        }
    }

    /** What the file will say for this throwable. Separated so it can be tested without a real crash. */
    fun describe(threadName: String, error: Throwable): String =
        buildString {
            append(SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())).append("  ").append(threadName).append('\n')
            append(error.toString()).append('\n')
            error.stackTrace.take(20).forEach { append("    at ").append(it).append('\n') }
            error.cause?.let { cause ->
                append("caused by ").append(cause).append('\n')
                cause.stackTrace.take(10).forEach { append("    at ").append(it).append('\n') }
            }
        }.take(MAX_CHARS)

    /** Writes [error] as if it had killed the app. Used by the handler and by the debug trigger. */
    fun record(context: Context, threadName: String, error: Throwable) {
        val f = file(context)
        f.parentFile?.mkdirs()
        f.writeText(describe(threadName, error))
    }

    private fun write(context: Context, thread: Thread, error: Throwable) {
        runCatching { record(context, thread.name, error) }
    }

    fun read(context: Context): String? {
        val f = file(context)
        if (!f.exists()) return null
        return runCatching { f.readText().ifBlank { null } }.getOrNull()
    }

    fun clear(context: Context) {
        runCatching { file(context).delete() }
    }
}
