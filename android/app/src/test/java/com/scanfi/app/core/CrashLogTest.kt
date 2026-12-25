package com.scanfi.app.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.scanfi.app.core.data.storage.CrashLog
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The crash reason has to survive the process dying, which is why it goes to a file. This proves the file
 * is written, can be read back and can be cleared, without needing a real crash.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class CrashLogTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun aCrashIsWrittenAndReadBack() {
        CrashLog.clear(context)
        CrashLog.record(context, "main", IllegalStateException("out of memory while reading a page"))
        val text = CrashLog.read(context)
        assertNotNull(text)
        assertTrue(text!!.contains("IllegalStateException"))
        assertTrue(text.contains("out of memory while reading a page"))
        assertTrue("must name where it happened", text.contains("at "))
    }

    @Test
    fun clearingItMeansTheRowGoesAway() {
        CrashLog.record(context, "main", RuntimeException("boom"))
        assertNotNull(CrashLog.read(context))
        CrashLog.clear(context)
        assertNull(CrashLog.read(context))
    }

    @Test
    fun aHugeCrashIsCutDownToSomethingCopyable() {
        val deep = RuntimeException("deep", RuntimeException("cause", null))
        val text = CrashLog.describe("main", deep)
        assertTrue(text.length <= 4000)
        assertTrue("the cause must be kept", text.contains("caused by"))
    }
}
