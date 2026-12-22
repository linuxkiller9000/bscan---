package com.scanfi.app.core

import com.scanfi.app.core.model.DocumentStyle
import com.scanfi.app.core.model.Paginator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PaginatorTest {
    @Test fun fitsOnOnePage() {
        assertEquals(listOf(0..2), Paginator.split(intArrayOf(20, 40, 60), 100))
    }

    @Test fun splitsWhenPageIsFull() {
        // 10 lines of 30 px on pages of 100 px: 3 lines per page
        val bottoms = IntArray(10) { (it + 1) * 30 }
        val pages = Paginator.split(bottoms, 100)
        assertEquals(listOf(0..2, 3..5, 6..8, 9..9), pages)
        assertEquals(10, pages.sumOf { it.count() })
    }

    @Test fun emptyTextStillGivesAPage() {
        assertEquals(1, Paginator.split(IntArray(0), 100).size)
    }

    @Test fun oversizedLineGetsItsOwnPage() {
        val pages = Paginator.split(intArrayOf(200, 230), 100)
        assertEquals(listOf(0..0, 1..1), pages)
    }

    @Test fun styleLimitsAreSane() {
        assertTrue(DocumentStyle.MIN_FONT < DocumentStyle().fontSize && DocumentStyle().fontSize < DocumentStyle.MAX_FONT)
    }
}
