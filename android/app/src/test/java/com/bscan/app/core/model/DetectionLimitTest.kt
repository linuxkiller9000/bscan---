package com.bscan.app.core.model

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
    fun aLargePhotoIsNeverShrunkBelow1280() {
        assertEquals(1280, detectionLimit(OcrSpeed.FAST, 2400))
        assertEquals(1280, detectionLimit(OcrSpeed.FAST, 3200))
        assertEquals(1280, detectionLimit(OcrSpeed.FAST, 4000))
    }

    @Test
    fun theSettingStillRaisesTheLimitWhenItIsHigher() {
        assertEquals(1920, detectionLimit(OcrSpeed.SHARP, 4000))
        assertEquals(1920, detectionLimit(OcrSpeed.SHARP, 1200))
    }

    @Test
    fun aSourceBetween960And1280IsUsedAtItsOwnSize() {
        assertEquals(1000, detectionLimit(OcrSpeed.FAST, 1000))
        assertEquals(1200, detectionLimit(OcrSpeed.FAST, 1200))
    }
}
