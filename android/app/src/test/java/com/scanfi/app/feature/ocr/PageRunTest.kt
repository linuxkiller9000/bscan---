package com.scanfi.app.feature.ocr

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/**
 * The behaviours that matter for reading several pages at once: the cap, failure isolation, cancellation,
 * exactly one final state per page, and permits released even when a page fails.
 */
class PageRunTest {

    @Test
    fun neverMoreThanTheParallelismAreInFlight() = runBlocking(Dispatchers.Default) {
        val inFlight = AtomicInteger(0)
        val peak = AtomicInteger(0)
        val done = AtomicInteger(0)
        val failed = PageRun(2).run((0 until 12).toList()) {
            val now = inFlight.incrementAndGet()
            peak.updateAndGet { maxOf(it, now) }
            Thread.sleep(20)
            done.incrementAndGet()
            inFlight.decrementAndGet()
        }
        assertEquals("no page failed", 0, failed)
        assertEquals("every page ran once", 12, done.get())
        assertEquals("two in flight, never three", 2, peak.get())
    }

    @Test
    fun aPageThatThrowsDoesNotTakeTheOtherInFlightDown() = runBlocking(Dispatchers.Default) {
        val completed = AtomicInteger(0)
        val failed = PageRun(2).run((0 until 6).toList()) { i ->
            Thread.sleep(10)
            if (i == 1) throw IllegalStateException("page 1 is corrupt")
            completed.incrementAndGet()
        }
        assertEquals("only the bad page counts as failed", 1, failed)
        assertEquals("the other five still finished", 5, completed.get())
    }

    @Test
    fun everyPageEndsInExactlyOneFinalState() = runBlocking(Dispatchers.Default) {
        val started = IntArray(8)
        val finished = IntArray(8)
        PageRun(2).run((0 until 8).toList()) { i ->
            started[i]++
            Thread.sleep(5)
            finished[i]++
        }
        assertTrue("each page started once", started.all { it == 1 })
        assertTrue("each page finished once", finished.all { it == 1 })
    }

    @Test
    fun permitsAreReleasedEvenWhenAPageFails() = runBlocking(Dispatchers.Default) {
        val failedFirst = PageRun(2).run((0 until 4).toList()) { throw IllegalStateException("boom") }
        assertEquals(4, failedFirst)
        val peak = AtomicInteger(0)
        val inFlight = AtomicInteger(0)
        val failedSecond = PageRun(2).run((0 until 4).toList()) {
            val now = inFlight.incrementAndGet()
            peak.updateAndGet { maxOf(it, now) }
            Thread.sleep(20)
            inFlight.decrementAndGet()
        }
        assertEquals("the run after the failures still runs", 0, failedSecond)
        assertEquals("and still gets both permits", 2, peak.get())
    }

    @Test
    fun cancellingStopsNewPagesFromStarting() = runBlocking(Dispatchers.Default) {
        val started = AtomicInteger(0)
        val firstTwoIn = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val job = async {
            PageRun(2).run((0 until 20).toList()) {
                if (started.incrementAndGet() == 2) firstTwoIn.complete(Unit)
                gate.await()
            }
        }
        withTimeout(5_000) { firstTwoIn.await() }
        job.cancel()
        gate.complete(Unit)
        try {
            withTimeout(5_000) { job.await() }
        } catch (_: CancellationException) {
            // expected: the run was cancelled
        }
        assertTrue("some pages never started", started.get() < 20)
    }
}
