package com.scanfi.app.core.diagnostics

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticsReportTest {

    private val facts = DeviceFacts(
        manufacturer = "realme",
        model = "RMX1971",
        androidRelease = "11",
        sdkInt = 30,
        appVersionName = "0.5.37",
        appVersionCode = 50,
        locale = "ar_EG",
        cameraPermission = "granted",
        picker = "fallback",
        projectCount = 3,
        pageCount = 41,
        pagesNotRead = 7,
    )

    @Test
    fun `carries every fact he needs to report`() {
        val text = DiagnosticsReport.build(facts, crash = null, timings = emptyList())

        listOf(
            "realme RMX1971",
            "android: 11 (sdk 30)",
            "app: 0.5.37 (50)",
            "locale: ar_EG",
            "camera permission: granted",
            "photo picker: fallback",
            "library: 3 projects, 41 pages, 7 not read",
            "last crash: none",
        ).forEach { assertTrue("missing: $it\n$text", text.contains(it)) }
    }


    /**
     * The line that answers "what did the recogniser actually receive": the bitmap size, the detector's input,
     * the number of boxes, the median line height in that bitmap, what survived, and which model and dictionary
     * read them. A page that comes back as nonsense and a page handed over too small to read look identical in
     * the result pane, and this is the only thing that tells them apart.
     */
    @Test
    fun `carries what the last reading was given`() {
        val summary = "bitmap 3000x4000, det 1280, boxes 61, upright 61, median line 44 px, " +
            "lines kept 58, chars 1420, conf 89, model arabic, dict 747"
        val text = DiagnosticsReport.build(facts, crash = null, timings = emptyList(), ocrLastRun = summary)

        assertTrue(text.contains("ocr last run: $summary"))
    }

    @Test
    fun `says so when no reading has run`() {
        val text = DiagnosticsReport.build(facts, crash = null, timings = emptyList())

        assertTrue(text.contains("ocr last run: none this run"))
    }

    @Test
    fun `carries the timings in the order they happened`() {
        val text = DiagnosticsReport.build(
            facts,
            crash = null,
            timings = listOf("camera 410ms", "store 62ms", "read 1890ms"),
        )

        assertTrue(text.contains("timings: camera 410ms; store 62ms; read 1890ms"))
    }

    @Test
    fun `says so when nothing was timed yet`() {
        val text = DiagnosticsReport.build(facts, crash = null, timings = emptyList())

        assertTrue(text.contains("timings: none recorded this run"))
    }

    @Test
    fun `carries the last crash with its stack`() {
        val crash = "time: 2026-12-15T02:00:00\nthread: main\njava.lang.IllegalStateException: no page\n" +
            "\tat com.scanfi.app.feature.editor.EditorScreenKt\$x(EditorScreen.kt:88)"

        val text = DiagnosticsReport.build(facts, crash, emptyList())

        assertTrue(text.contains("java.lang.IllegalStateException: no page"))
        assertTrue(text.contains("EditorScreen.kt:88"))
    }

    @Test
    fun `no absolute path leaves the phone`() {
        val crash = "java.io.FileNotFoundException: /data/user/0/com.scanfi.app/files/pages/p-19.jpg (No such file)"

        val text = DiagnosticsReport.build(facts, crash, emptyList())

        assertFalse(text.contains("/data/user/0"))
        assertFalse(text.contains("p-19.jpg"))
        assertTrue(text.contains("java.io.FileNotFoundException:"))
    }

    @Test
    fun `keeps ordinary slashes and words around them`() {
        val redacted = DiagnosticsReport.redactPaths("w/h ratio 0.7, page 4/9, see docs/STATUS.md")

        assertTrue(redacted.contains("w/h"))
        assertTrue(redacted.contains("4/9"))
        assertTrue(redacted.contains("docs/STATUS.md"))
    }
}
