package com.scanfi.app.ocr

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

class BackgroundOcrTest {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val done = Collections.synchronizedList(mutableListOf<String>())

    @After
    fun tearDown() {
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
    }

    @Test
    fun aQueuedPageIsReadInTheBackground() = runBlocking {
        val queue = BackgroundOcr(scope) { _, pageId -> done += pageId }
        queue.enqueue("p", "page-1")
        withTimeout(5_000) { while (done.isEmpty()) delay(5) }
        assertEquals(listOf("page-1"), done)
    }

    @Test
    fun onePageAtATimeSoTheCameraKeepsItsCpu() = runBlocking {
        val inFlight = AtomicInteger(0)
        val peak = AtomicInteger(0)
        val queue = BackgroundOcr(scope, capacity = 8) { _, _ ->
            val now = inFlight.incrementAndGet()
            peak.updateAndGet { maxOf(it, now) }
            Thread.sleep(30)
            inFlight.decrementAndGet()
        }
        repeat(6) { queue.enqueue("p", "page-$it") }
        withTimeout(10_000) { while (queue.pending() > 0) delay(10) }
        assertEquals("background OCR must not take the machine while the camera is open", 1, peak.get())
    }

    @Test
    fun aFullQueueRefusesNewPagesInsteadOfGrowing() {
        val gate = CompletableDeferred<Unit>()
        val queue = BackgroundOcr(scope, capacity = 2) { _, _ -> gate.await() }
        assertTrue(queue.enqueue("p", "a"))
        assertTrue(queue.enqueue("p", "b"))
        // One is being worked on and two are waiting at most; further pages are refused, not buffered.
        assertFalse("a full queue must refuse rather than grow", queue.enqueue("p", "c") && queue.enqueue("p", "d") && queue.enqueue("p", "e"))
        gate.complete(Unit)
    }

    @Test
    fun aPageThatFailsDoesNotStopTheQueue() = runBlocking {
        val queue = BackgroundOcr(scope) { _, pageId ->
            if (pageId == "bad") throw IllegalStateException("corrupt page")
            done += pageId
        }
        queue.enqueue("p", "bad")
        queue.enqueue("p", "good")
        withTimeout(5_000) { while (done.isEmpty()) delay(5) }
        assertEquals(listOf("good"), done)
    }

    @Test
    fun theSamePageQueuedTwiceIsReadOnce() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val reads = AtomicInteger(0)
        val queue = BackgroundOcr(scope, capacity = 4) { _, _ -> reads.incrementAndGet(); gate.await() }
        assertTrue(queue.enqueue("p", "page-1"))
        assertFalse("a page already waiting is not queued again", queue.enqueue("p", "page-1"))
        gate.complete(Unit)
        withTimeout(5_000) { while (queue.pending() > 0) delay(10) }
        assertEquals(1, reads.get())
    }

    @Test
    fun cancellingStopsTheWork() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val queue = BackgroundOcr(scope) { _, _ -> started.complete(Unit); Thread.sleep(200) }
        queue.enqueue("p", "a")
        withTimeout(5_000) { started.await() }
        queue.cancel()
        assertEquals("nothing is left pending after a cancel", 0, queue.pending())
    }
}


class BackgroundOcrQueueTest {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After
    fun tearDown() {
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
    }

    @Test
    fun `the default queue holds a chapter, not three pages`() {
        // Three was the old capacity: shooting a chapter quickly filled it and the rest were dropped in silence,
        // which is exactly what he reported as "nothing getting read while I was taking photos".
        val gate = CompletableDeferred<Unit>()
        val queue = BackgroundOcr(scope) { _, _ -> gate.await() }
        repeat(12) { queue.enqueue("p", "page-$it") }

        assertEquals(12, queue.pending())
        assertEquals(0, queue.dropped())
        gate.complete(Unit)
    }

    @Test
    fun `pages that do not fit are counted, not forgotten`() {
        // The worker takes one page off the channel before it blocks, so the exact number that fits depends on
        // timing; what must hold is that every refusal is counted and none is silently lost.
        val gate = CompletableDeferred<Unit>()
        val queue = BackgroundOcr(scope, capacity = 2) { _, _ -> gate.await() }
        var refused = 0
        repeat(20) { if (!queue.enqueue("p", "page-$it")) refused++ }

        assertTrue("the queue never filled up", refused > 0)
        assertEquals(refused, queue.dropped())
        gate.complete(Unit)
    }
}
