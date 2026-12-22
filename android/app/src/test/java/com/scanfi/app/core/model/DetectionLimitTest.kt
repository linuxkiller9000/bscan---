package com.scanfi.app.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The floor that stops a large photo from being shrunk so far that small print disappears from the
 * detector's input. Numbers come from the rendered-page measurements in docs/STATUS.md.
 */
class DetectionLimitTest {

    @Test
    fun aPageNoLargerThanTheSettingIsNotTouched() {
        assertEquals(960, detectionLimit(OcrSpeed.FAST, 960))
        assertEquals(960, detectionLimit(OcrSpeed.FAST, 800))
        assertEquals(1280, detectionLimit(OcrSpeed.BALANCED, 1280))
    }

    @Test
    fun aPhotoAtOrNearTheDetectorSizeIsNotTouched() {
        // Measured: raising the limit on his 1280 px pages made page 2's first line worse, so it stays at 960.
        assertEquals(960, detectionLimit(OcrSpeed.FAST, 1280))
        assertEquals(960, detectionLimit(OcrSpeed.FAST, 1600))
    }

    @Test
    fun aLargePhotoGetsABiggerInputButNotUnlimited() {
        assertEquals(1200, detectionLimit(OcrSpeed.FAST, 2400))
        assertEquals(1280, detectionLimit(OcrSpeed.FAST, 3200))
        assertEquals(1280, detectionLimit(OcrSpeed.FAST, 4000))
    }

    @Test
    fun theSettingStillRaisesTheLimitWhenItIsHigher() {
        assertEquals(1920, detectionLimit(OcrSpeed.SHARP, 4000))
        assertEquals(1920, detectionLimit(OcrSpeed.SHARP, 1200))
    }

    @Test
    fun aSourceBelowTheSettingKeepsTheSetting() {
        assertEquals(960, detectionLimit(OcrSpeed.FAST, 1000))
        assertEquals(960, detectionLimit(OcrSpeed.FAST, 800))
    }
}
