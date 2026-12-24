package com.scanfi.app.ocr.paddle

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class SessionCacheTest {

    @Test
    fun aModelIsLoadedOnceAndReused() {
        val loads = AtomicInteger(0)
        val cache = SessionCache<String> { loads.incrementAndGet(); "session for $it" }
        repeat(10) { assertEquals("session for det", cache.get("det")) }
        assertEquals("the model must be loaded once, not per page", 1, loads.get())
        assertEquals(1, cache.size())
    }

    @Test
    fun differentModelsAreKeptApart() {
        val cache = SessionCache<String> { "session for $it" }
        assertEquals("session for det", cache.get("det"))
        assertEquals("session for rec", cache.get("rec"))
        assertEquals(2, cache.size())
    }

    @Test
    fun twoPagesStartingTogetherDoNotBothLoadTheSameModel() = runBlocking(Dispatchers.Default) {
        val loads = AtomicInteger(0)
        val cache = SessionCache<String> { loads.incrementAndGet(); Thread.sleep(30); "session for $it" }
        (0 until 8).map { async(Dispatchers.Default) { cache.get("det") } }.awaitAll()
        assertEquals("eight pages at once, one load", 1, loads.get())
    }
}
