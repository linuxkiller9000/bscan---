package com.scanfi.app.core.data

import com.scanfi.app.core.model.PageEdits
import com.scanfi.app.core.model.PreviewResolutionCap
import com.scanfi.app.core.model.ProcessingPreferences
import com.scanfi.app.core.model.OcrSpeed
import com.scanfi.app.core.model.ScanFilter
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The defaults a person already knows, pinned so a future change cannot quietly move them.
 *
 * The rule for this app: a new behaviour is opt-in unless it is clearly safe, and a setting that claims to turn
 * something off has to turn it off. This test covers the two places that rule touches directly - the processing
 * defaults, and the fact that a page is not filtered unless he picks a filter.
 */
class SettingsDefaultsTest {

    @Test
    fun theProcessingDefaultsAreWhatHeKnows() {
        val defaults = ProcessingPreferences()
        assertEquals("auto capture is on by default", true, defaults.autoCapture)
        assertEquals("preview quality starts at Balanced", PreviewResolutionCap.BALANCED, defaults.previewResolutionCap)
        assertEquals("OCR speed starts at Fast", OcrSpeed.FAST, defaults.ocrSpeed)
        assertEquals(
            "short readings are dropped as before until he asks for them",
            false, defaults.keepShortReadings,
        )
    }

    @Test
    fun aPageIsNotCleanedUnlessHeAsksForIt() {
        // Clean Paper is a per-page filter, not a setting: the default page is untouched.
        assertEquals(ScanFilter.ORIGINAL, PageEdits.NONE.filter)
        assertEquals(ScanFilter.ORIGINAL, PageEdits().filter)
    }
}
