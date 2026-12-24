package com.scanfi.app.core.diagnostics

/**
 * The last few numbers the scan loop logs, kept in memory so a report can carry them.
 *
 * logcat is unreadable for the person holding the phone, so the numbers that explain a slow or broken scan have
 * to be reachable from inside the app. Bounded on purpose: this is a handful of lines, not a log file.
 */
object TimingRing {
    private const val CAPACITY = 8
    private val entries = ArrayDeque<String>()

    @Synchronized
    fun record(label: String, ms: Long) {
        entries.addLast("$label ${ms}ms")
        while (entries.size > CAPACITY) entries.removeFirst()
    }

    @Synchronized
    fun snapshot(): List<String> = entries.toList()

    @Synchronized
    fun clear() = entries.clear()
}

/** What a report carries about the phone and the app. Everything here is a version, a name or a count. */
data class DeviceFacts(
    val manufacturer: String,
    val model: String,
    val androidRelease: String,
    val sdkInt: Int,
    val appVersionName: String,
    val appVersionCode: Int,
    val locale: String,
    /** "granted" or "denied": a camera that cannot open is the first thing to rule out in a scan report. */
    val cameraPermission: String,
    /** "system" when the Android 13 photo picker exists (also as a Play backport), "fallback" for ACTION_OPEN_DOCUMENT. */
    val picker: String,
    val projectCount: Int,
    val pageCount: Int,
    val pagesNotRead: Int,
)

/**
 * The text he can paste into a chat when something goes wrong.
 *
 * Deliberately free of anything personal: no page text, no project names, no file paths, no images. The crash
 * entry is the exception and its stack, with absolute paths redacted, because a stack without its message is
 * usually useless.
 */
object DiagnosticsReport {

    fun build(
        facts: DeviceFacts,
        crash: String?,
        timings: List<String>,
        ocrLastRun: String? = null,
    ): String = buildString {
        append("BScan diagnostics\n")
        append("device: ").append(facts.manufacturer).append(' ').append(facts.model).append('\n')
        append("android: ").append(facts.androidRelease).append(" (sdk ").append(facts.sdkInt).append(")\n")
        append("app: ").append(facts.appVersionName).append(" (").append(facts.appVersionCode).append(")\n")
        append("locale: ").append(facts.locale).append('\n')
        append("camera permission: ").append(facts.cameraPermission).append('\n')
        append("photo picker: ").append(facts.picker).append('\n')
        append("library: ").append(facts.projectCount).append(" projects, ")
        append(facts.pageCount).append(" pages, ")
        append(facts.pagesNotRead).append(" not read\n")
        append("ocr last run: ").append(ocrLastRun ?: "none this run").append('\n')
        append("timings: ")
        append(if (timings.isEmpty()) "none recorded this run" else timings.joinToString("; "))
        append('\n')
        append("last crash: ")
        if (crash.isNullOrBlank()) {
            append("none\n")
        } else {
            append('\n').append(redactPaths(crash.trimEnd())).append('\n')
        }
    }

    /**
     * Absolute paths out of a crash message or stack. The app's own folder contains nothing but page photos and
     * exports, but a path is still a path, and a report he pastes into a chat should not carry one.
     */
    fun redactPaths(text: String): String =
        text.replace(Regex("(/[A-Za-z0-9._\\-]+){2,}"), "<path>")
}
