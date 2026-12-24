package com.scanfi.app.core.data.repository

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Decides which reading of a page is allowed to be saved.
 *
 * Two readings of the same page can run at once: the background read queued when the page was shot, and a
 * re-read the user asked for after changing the crop. Whichever finishes last used to win, which meant the
 * older, worse text could land on top of the newer one. The newer reading now wins regardless of finish order.
 */
class OcrReadGuard {

    private val tokens = ConcurrentHashMap<String, Long>()
    private val counter = AtomicLong()

    /** Starts a reading of this page and returns its token. */
    fun begin(pageId: String): Long {
        val token = counter.incrementAndGet()
        tokens[pageId] = token
        return token
    }

    /** True when this reading is still the newest one for the page. A null token is an unguarded write. */
    fun accept(pageId: String, token: Long?): Boolean {
        if (token == null) return true
        val latest = tokens[pageId]
        // The entry stays: a reading that was newest once must still be refused after it has saved, otherwise
        // an older one that finishes afterwards would find nothing to compare against and be let through.
        return latest == null || latest == token
    }
}
