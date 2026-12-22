package com.scanfi.app.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

/** Putting a page that was shot out of turn into its place, without walking it there one arrow at a time. */
class PageOrderTest {

    private val ids = listOf("a", "b", "c", "d", "e")

    @Test
    fun aPageMovesForward() {
        assertEquals(listOf("b", "c", "d", "a", "e"), PageOrder.moveTo(ids, "a", 4))
    }

    @Test
    fun aPageMovesBack() {
        assertEquals(listOf("a", "d", "b", "c", "e"), PageOrder.moveTo(ids, "d", 2))
    }

    @Test
    fun theFirstAndLastPositionsWork() {
        assertEquals(listOf("e", "a", "b", "c", "d"), PageOrder.moveTo(ids, "e", 1))
        assertEquals("last position means the end, so the page moves to the back", listOf("b", "c", "d", "e", "a"), PageOrder.moveTo(ids, "a", 5))
    }

    @Test
    fun aPositionPastTheEndIsPulledBackInside() {
        assertEquals(listOf("b", "c", "d", "e", "a"), PageOrder.moveTo(ids, "a", 99))
        assertEquals("a position below the first clamps to the front", listOf("c", "a", "b", "d", "e"), PageOrder.moveTo(ids, "c", 0))
    }

    @Test
    fun stayingWhereItIsChangesNothing() {
        assertEquals(ids, PageOrder.moveTo(ids, "c", 3))
    }

    @Test
    fun anUnknownPageLeavesTheOrderAlone() {
        assertEquals(ids, PageOrder.moveTo(ids, "zz", 2))
        assertEquals(listOf("only"), PageOrder.moveTo(listOf("only"), "only", 1))
    }
}
