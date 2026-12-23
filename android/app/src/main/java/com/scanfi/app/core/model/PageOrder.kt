package com.scanfi.app.core.model

/**
 * Where a page lands when he says "put this page at position N".
 *
 * A chapter of sixty pages is not ordered with two arrow buttons: a page shot out of turn has to be able to go
 * straight to its place. The target is a 1-based position the way the screen counts pages.
 */
object PageOrder {

    /** The same ids with [pageId] moved to [targetPosition] (1-based), clamped into the list. */
    fun moveTo(ids: List<String>, pageId: String, targetPosition: Int): List<String> {
        val from = ids.indexOf(pageId)
        if (from < 0 || ids.size < 2) return ids
        val to = (targetPosition - 1).coerceIn(0, ids.lastIndex)
        if (to == from) return ids
        val out = ids.toMutableList()
        out.add(to, out.removeAt(from))
        return out
    }
}
