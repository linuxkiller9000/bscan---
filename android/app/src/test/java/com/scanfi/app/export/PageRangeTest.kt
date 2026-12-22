package com.scanfi.app.export

import org.junit.Assert.assertEquals
import org.junit.Test

/** Which pages an export covers: he picks page numbers in the project, the export takes the same ones. */
class PageRangeTest {

    @Test
    fun theWholeProjectIsEveryPage() {
        assertEquals(0..59, PageRange.all(60).slice(60))
        assertEquals(60, PageRange.all(60).count(60))
    }

    @Test
    fun aRangePicksExactlyThosePages() {
        assertEquals(11..19, PageRange(12, 20).slice(60))
        assertEquals(9, PageRange(12, 20).count(60))
    }

    @Test
    fun onePageIsAllowed() {
        assertEquals(6..6, PageRange(7, 7).slice(60))
        assertEquals(1, PageRange(7, 7).count(60))
    }

    @Test
    fun theEndsAreSwappedWhenTheyArriveTheWrongWayRound() {
        assertEquals(11..19, PageRange(20, 12).slice(60))
    }

    @Test
    fun aRangePastTheEndIsPulledBackIntoTheProject() {
        assertEquals(49..59, PageRange(50, 500).slice(60))
        assertEquals(0..0, PageRange(-5, 0).slice(60))
    }

    @Test
    fun aProjectThatShrankKeepsTheRangeInsideIt() {
        // The screen was opened on sixty pages; the project now has ten.
        assertEquals(4..9, PageRange(5, 20).slice(10))
    }

    @Test
    fun withNothingPickedTheWholeProjectIsExported() {
        // The screen opens with no range chosen: exporting must mean every page, not page one.
        assertEquals(0..59, PageRange.resolve(null, 60).slice(60))
        assertEquals(0..0, PageRange.resolve(null, 1).slice(1))
    }

    @Test
    fun aRangeHePickedIsKept() {
        assertEquals(11..19, PageRange.resolve(PageRange(12, 20), 60).slice(60))
        assertEquals(4..9, PageRange.resolve(PageRange(5, 20), 10).slice(10))
    }

    @Test
    fun anEmptyProjectHasNothingToExport() {
        assertEquals(IntRange.EMPTY, PageRange(1, 5).slice(0))
        assertEquals(0, PageRange(1, 5).count(0))
    }
}
