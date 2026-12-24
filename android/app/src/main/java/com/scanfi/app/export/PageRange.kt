package com.scanfi.app.export

/**
 * Which pages of a project an export covers, as 1-based page numbers in the order they are listed.
 *
 * He scans a sixty-page chapter and wants to send pages twelve to twenty to someone; the numbers he sees are
 * the page numbers in the project, so the export has to take the same numbers and survive a project that
 * changed size since the screen was opened.
 */
data class PageRange(val from: Int, val to: Int) {

    /** The 0-based slice this range means for a project of [count] pages. Never empty when [count] > 0. */
    fun slice(count: Int): IntRange {
        if (count <= 0) return IntRange.EMPTY
        val clamped = clamp(from, to, count)
        return (clamped.from - 1)..(clamped.to - 1)
    }

    fun count(count: Int): Int = if (count <= 0) 0 else clamp(from, to, count).let { it.to - it.from + 1 }

    companion object {
        fun all(count: Int): PageRange = PageRange(1, count.coerceAtLeast(1))

        /**
         * What the screen should show: the range he picked, or the whole project when he has not picked one.
         * A range kept from before the project was loaded is clamped, never left at a single page.
         */
        fun resolve(picked: PageRange?, count: Int): PageRange =
            if (picked == null) all(count) else clamp(picked.from, picked.to, count)

        /** Keeps both ends inside the project and keeps them the right way round. */
        fun clamp(from: Int, to: Int, count: Int): PageRange {
            if (count <= 0) return PageRange(1, 1)
            val low = from.coerceIn(1, count)
            val high = to.coerceIn(1, count)
            return if (low <= high) PageRange(low, high) else PageRange(high, low)
        }
    }
}
