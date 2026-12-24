package com.scanfi.app.core.data.capture

import android.graphics.Bitmap
import com.scanfi.app.core.data.repository.AddedPage
import com.scanfi.app.core.data.repository.ProjectRepository
import com.scanfi.app.core.model.PageEdits
import com.scanfi.app.ocr.BackgroundOcr
import com.scanfi.app.processing.PageRenderer
import com.scanfi.app.processing.Quad
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Stores camera shots. It belongs to the application, not to the camera screen: a shot he took is stored even
 * if he leaves the screen straight away, and if the process dies the shot is picked up again on the next
 * launch, because every queued shot has a record on disk until it is stored.
 *
 * One worker, one page at a time, in the order the photos were taken, so page order matches the shots and only
 * one full-size bitmap is ever in memory.
 */
class CaptureSaver(
    private val repository: ProjectRepository,
    private val pageRenderer: PageRenderer,
    private val backgroundOcr: BackgroundOcr,
    private val store: CaptureStore,
    private val scope: CoroutineScope,
    private val log: (String) -> Unit = {},
) {
    private val channel = Channel<CaptureRecord>(Channel.UNLIMITED)

    private val _pending = MutableStateFlow(0)

    /** Shots queued or being stored right now. */
    val pending: StateFlow<Int> = _pending.asStateFlow()

    private val _failures = MutableStateFlow(0)

    /** Shots that could not be stored and are still on disk, waiting for the next attempt. */
    val failures: StateFlow<Int> = _failures.asStateFlow()

    /** Sessions whose project has been created, so later shots of one session join it. */
    private val sessionProjects = HashMap<String, String>()

    private var started = false

    /** Picks up whatever a previous run left behind and starts the worker. Safe to call more than once. */
    @Synchronized
    fun start() {
        if (started) return
        started = true
        val swept = store.sweepOrphans()
        if (swept > 0) log("capture: removed $swept photo(s) that no record claimed")
        val recovered = store.load()
        if (recovered.isNotEmpty()) {
            log("capture: ${recovered.size} shot(s) left from the last run, storing them now")
            recovered.forEach { record ->
                record.projectId?.let { sessionProjects[record.sessionKey] = it }
                _pending.update { it + 1 }
                channel.trySend(record)
            }
        }
        scope.launch {
            for (record in channel) {
                try {
                    storeRecord(record)
                } catch (t: Throwable) {
                    log("capture: ${record.id} failed: ${t.message}")
                } finally {
                    _pending.update { (it - 1).coerceAtLeast(0) }
                }
            }
        }
    }

    /**
     * Queues one shot. The record is written before the queue is touched: if anything stops here, the photo is
     * still on disk with its record and the next launch finishes the job.
     */
    fun submit(record: CaptureRecord) {
        start()
        if (!store.save(record)) {
            // No record, so no promise to the user that this page will be stored: keep the photo, count it.
            _failures.update { it + 1 }
            log("capture: could not write the record for ${record.id}; photo kept at ${record.photoPath}")
        }
        // Queued either way: without a record the shot is stored only if this run survives, which is still
        // better than dropping a page he took.
        _pending.update { it + 1 }
        if (channel.trySend(record).isFailure) {
            _pending.update { (it - 1).coerceAtLeast(0) }
            store.delete(record.id)
            _failures.update { it + 1 }
            log("capture: queue refused ${record.id}")
        }
    }

    /** Where the camera writes a shot: next to its record, in the folder that is finished on the next launch. */
    fun newPhotoFile(): File = store.newPhotoFile()

    /** Pages still waiting to be read in the background, so the camera can say it is working. */
    fun pendingReads(): Int = backgroundOcr.pending()

    /** Pages that could not even be queued for reading while he was shooting; the OCR screen reads them. */
    fun droppedReads(): Int = backgroundOcr.dropped()

    /** The project a scan session ended up in, once the first shot of it has been stored. */
    fun projectFor(sessionKey: String): String? = sessionProjects[sessionKey]

    private suspend fun storeRecord(record: CaptureRecord) {
        val photo = File(record.photoPath)
        if (!photo.exists() || photo.length() == 0L) {
            // Nothing left to store: the file went away before we got to it. Drop the record and say so.
            store.delete(record.id)
            log("capture: ${record.id} has no photo left at ${record.photoPath}")
            return
        }
        val storeStarted = android.os.SystemClock.elapsedRealtime()
        var last: Throwable? = null
        for (attempt in 1..3) {
            val result = runCatching { storeOnce(record, photo) }
            if (result.isSuccess) {
                store.delete(record.id)
                com.scanfi.app.core.diagnostics.TimingRing.record(
                    "store",
                    android.os.SystemClock.elapsedRealtime() - storeStarted,
                )
                return
            }
            last = result.exceptionOrNull()
            if (attempt < 3) delay(250L * attempt)
        }
        // Nothing is lost: the photo and its record stay put and the next launch tries again.
        _failures.update { it + 1 }
        log("capture: ${record.id} could not be stored: ${last?.message}")
    }

    private suspend fun storeOnce(record: CaptureRecord, photo: File) {
        val retake = record.retakePageId
        if (retake != null) {
            repository.retakePage(retake, photo).getOrThrow()
            record.crop?.let { repository.updateEdits(retake, PageEdits(crop = Quad(it))) }
            return
        }
        if (record.spread.size == 2) {
            // One open book becomes two pages: cut both halves from the same photo, then store each.
            // After every half the record is rewritten without it, so a failure on the second half, or a kill
            // between them, cannot store the first half a second time when the record is picked up again.
            val bitmap = pageRenderer.decodeOriented(photo.absolutePath, 3200)
            try {
                for ((index, corners) in record.spread.withIndex()) {
                    val cut = pageRenderer.perspectiveCrop(bitmap, Quad(corners))
                    val half = File(photo.parentFile ?: photo.absoluteFile.parentFile, "capture-${UUID.randomUUID()}.jpg")
                    FileOutputStream(half).use { cut.compress(Bitmap.CompressFormat.JPEG, 95, it) }
                    cut.recycle()
                    storePage(record, half)
                    val left = record.spread.drop(index + 1)
                    if (left.isNotEmpty()) store.save(record.copy(spread = left))
                }
            } finally {
                bitmap.recycle()
            }
            photo.delete()
            return
        }
        storePage(record, photo)
    }

    private suspend fun storePage(record: CaptureRecord, file: File): AddedPage {
        val project = record.projectId ?: sessionProjects[record.sessionKey]
        val added = repository.addCapturedPageWithId(project, file).getOrThrow()
        if (project == null) {
            // This shot created the project; the shots still queued for the same session must join it.
            sessionProjects[record.sessionKey] = added.projectId
            store.attachProject(record.sessionKey, added.projectId)
        }
        record.crop?.let { repository.updateEdits(added.pageId, PageEdits(crop = Quad(it))) }
        backgroundOcr.enqueue(added.projectId, added.pageId)
        return added
    }
}
