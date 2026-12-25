package com.scanfi.app.feature.ocr

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Reads a project's pages with at most [parallelism] of them in flight.
 *
 * Two pages at once measured 29 % faster than one on the harness with identical text, and the phone has
 * eight cores. The permit is what keeps memory flat: at most that many pages exist at any moment. A page
 * that fails is counted and does not disturb the pages running beside it, and cancelling the caller stops
 * new pages from starting while the ones already running are cancelled with it.
 */
class PageRun(private val parallelism: Int = 2) {

    /**
     * Runs [process] over every item and returns how many failed. [onPageStart] is called when a page takes
     * a permit, so the caller can show progress without knowing about the queue.
     */
    suspend fun run(
        items: List<Int>,
        onPageStart: (Int) -> Unit = {},
        process: suspend (Int) -> Unit,
    ): Int {
        val gate = Semaphore(parallelism.coerceAtLeast(1))
        val failed = AtomicInteger(0)
        coroutineScope {
            items.forEach { index ->
                launch {
                    gate.withPermit {
                        onPageStart(index)
                        try {
                            process(index)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (t: Throwable) {
                            failed.incrementAndGet()
                        }
                    }
                }
            }
        }
        return failed.get()
    }
}
