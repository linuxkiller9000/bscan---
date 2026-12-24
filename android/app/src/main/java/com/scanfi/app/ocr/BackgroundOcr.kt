package com.scanfi.app.ocr

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Reads a page in the background as soon as it has been photographed, so a student who scans a chapter does
 * not then wait for the whole chapter to be read.
 *
 * One page is read at a time here on purpose: while the camera is open the phone has to keep producing
 * preview frames and captures, so this queue must never take the machine for itself. The queue is bounded;
 * when it is full the page is not queued and is read normally from the OCR screen later, and [dropped] counts
 * those pages so the screen can say so instead of leaving him wondering why nothing was read.
 *
 * The capacity was three, which on a phone where one page takes seconds meant a chapter shot at speed lost
 * most of its pages to a full queue while nothing on screen said anything.
 * A page that fails is dropped without stopping the queue, and nothing here is tied to a screen's lifetime.
 */
class BackgroundOcr(
    private val scope: CoroutineScope,
    private val capacity: Int = 12,
    private val work: suspend (projectId: String, pageId: String) -> Unit,
) {

    private val channel = Channel<Pair<String, String>>(capacity)
    private val pending = AtomicInteger(0)
    /** Pages that arrived while the queue was full. They stay unread and the OCR screen picks them up. */
    private val droppedCount = AtomicInteger(0)
    /** Pages already waiting. A page enqueued twice (a retake, a double callback) is read once. */
    private val queued = java.util.Collections.synchronizedSet(HashSet<String>())
    private val started = AtomicBoolean(false)
    private var worker: Job? = null

    /** Queues a page, or does nothing when the queue is already full. Returns whether it was queued. */
    fun enqueue(projectId: String, pageId: String): Boolean {
        start()
        if (!queued.add(pageId)) return false
        if (channel.trySend(projectId to pageId).isFailure) {
            queued.remove(pageId)
            droppedCount.incrementAndGet()
            return false
        }
        pending.incrementAndGet()
        return true
    }

    fun pending(): Int = pending.get()

    fun dropped(): Int = droppedCount.get()

    fun cancel() {
        channel.close()
        worker?.cancel()
        pending.set(0)
    }

    private fun start() {
        if (!started.compareAndSet(false, true)) return
        worker = scope.launch {
            for ((projectId, pageId) in channel) {
                try {
                    work(projectId, pageId)
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    // One unreadable page must not stop the ones after it.
                } finally {
                    queued.remove(pageId)
                    pending.decrementAndGet()
                }
            }
        }
    }
}
