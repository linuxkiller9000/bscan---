package com.scanfi.app.core.data.repository

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which reading of a page is allowed to be saved when two of them run at once. */
class OcrReadGuardTest {

    @Test
    fun theReadingThatStartedLastWinsEvenIfItFinishesFirst() {
        val guard = OcrReadGuard()
        val older = guard.begin("page-1")
        val newer = guard.begin("page-1")

        assertTrue("the newer reading saves", guard.accept("page-1", newer))
        assertFalse("the older one, finishing later, must not overwrite it", guard.accept("page-1", older))
    }

    @Test
    fun aReadingWithNoCompetitionSaves() {
        val guard = OcrReadGuard()
        val only = guard.begin("page-2")
        assertTrue(guard.accept("page-2", only))
    }

    @Test
    fun pagesDoNotAffectEachOther() {
        val guard = OcrReadGuard()
        val first = guard.begin("page-a")
        guard.begin("page-b")
        assertTrue(guard.accept("page-a", first))
    }

    @Test
    fun anUnguardedWriteIsAlwaysAllowed() {
        val guard = OcrReadGuard()
        guard.begin("page-3")
        assertTrue("a caller with no token is not part of this race", guard.accept("page-3", null))
    }

    @Test
    fun theNewestReadingStaysTheOneThatCounts() {
        val guard = OcrReadGuard()
        val older = guard.begin("page-4")
        val newer = guard.begin("page-4")
        assertTrue(guard.accept("page-4", newer))
        assertFalse("saving the newer one does not open the door for the older one", guard.accept("page-4", older))
        assertTrue("and the newer one is still the one that counts", guard.accept("page-4", newer))
    }
}
