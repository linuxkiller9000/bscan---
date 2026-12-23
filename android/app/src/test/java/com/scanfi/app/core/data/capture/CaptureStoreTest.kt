package com.scanfi.app.core.data.capture

import java.io.File
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The pending folder is the promise that a shot he took is stored even if the app dies. These tests cover the
 * record itself: what is written, what comes back, and what happens to a record that cannot be read.
 */
class CaptureStoreTest {

    private fun tempDir(): File =
        File(System.getProperty("java.io.tmpdir"), "capture-store-${UUID.randomUUID()}").apply { mkdirs() }

    private fun record(
        id: String = UUID.randomUUID().toString(),
        shotAt: Long = 1_000L,
        projectId: String? = null,
        sessionKey: String = "session-a",
        crop: FloatArray? = floatArrayOf(0.1f, 0.2f, 0.9f, 0.2f, 0.9f, 0.8f, 0.1f, 0.8f),
        spread: List<FloatArray> = emptyList(),
    ) = CaptureRecord(
        id = id,
        photoPath = "/tmp/shot-$id.jpg",
        projectId = projectId,
        sessionKey = sessionKey,
        retakePageId = null,
        crop = crop,
        spread = spread,
        shotAt = shotAt,
    )

    @Test
    fun aRecordSurvivesTheRoundTrip() {
        val dir = tempDir()
        val store = CaptureStore(dir)
        val original = record(
            spread = listOf(
                floatArrayOf(0.0f, 0.0f, 0.5f, 0.0f, 0.5f, 1.0f, 0.0f, 1.0f),
                floatArrayOf(0.5f, 0.0f, 1.0f, 0.0f, 1.0f, 1.0f, 0.5f, 1.0f),
            ),
        )
        assertTrue("the record is written", store.save(original))

        val loaded = store.load().single()
        assertEquals(original.id, loaded.id)
        assertEquals(original.photoPath, loaded.photoPath)
        assertEquals(original.sessionKey, loaded.sessionKey)
        assertEquals(original.shotAt, loaded.shotAt)
        assertEquals(2, loaded.spread.size)
        assertEquals("the second half keeps its own corners", 0.5f, loaded.spread[1][0], 1e-6f)
        assertEquals(1.0f, loaded.spread[1][2], 1e-6f)
        assertEquals(0.9f, loaded.crop!![2], 1e-6f)
        assertNull(loaded.projectId)
    }

    @Test
    fun waitingShotsComeBackOldestFirst() {
        val dir = tempDir()
        val store = CaptureStore(dir)
        store.save(record(id = "second", shotAt = 2_000L))
        store.save(record(id = "first", shotAt = 1_000L))
        store.save(record(id = "third", shotAt = 3_000L))
        assertEquals(listOf("first", "second", "third"), store.load().map { it.id })
    }

    @Test
    fun aBrokenRecordIsDroppedInsteadOfBlockingTheQueue() {
        val dir = tempDir()
        val store = CaptureStore(dir)
        store.save(record(id = "good"))
        File(dir, "broken.txt").writeText("this is not a record")

        assertEquals(listOf("good"), store.load().map { it.id })
        assertTrue("the unreadable record is removed", !File(dir, "broken.txt").exists())
    }

    @Test
    fun aSessionJoinsTheProjectItsFirstShotCreated() {
        val dir = tempDir()
        val store = CaptureStore(dir)
        store.save(record(id = "one", shotAt = 1_000L, sessionKey = "s"))
        store.save(record(id = "two", shotAt = 2_000L, sessionKey = "s"))
        store.save(record(id = "other", shotAt = 3_000L, sessionKey = "t"))

        assertEquals(2, store.attachProject("s", "project-1"))
        val byId = store.load().associateBy { it.id }
        assertEquals("project-1", byId.getValue("one").projectId)
        assertEquals("project-1", byId.getValue("two").projectId)
        assertNull("another session is untouched", byId.getValue("other").projectId)
        // The photo path and the crop survive the rewrite.
        assertEquals("/tmp/shot-one.jpg", byId.getValue("one").photoPath)
        assertNotNull(byId.getValue("one").crop)
    }

    @Test
    fun deletingARecordLeavesNothingBehind() {
        val dir = tempDir()
        val store = CaptureStore(dir)
        store.save(record(id = "gone"))
        store.delete("gone")
        assertTrue(store.load().isEmpty())
    }

    @Test
    fun aPhotoNoRecordClaimsIsSweptOnceItIsStale() {
        val dir = tempDir()
        val store = CaptureStore(dir)
        val waiting = record(id = "kept")
        store.save(waiting)
        val claimed = File(waiting.photoPath)
        val orphan = File(dir, "shot-orphan.jpg")

        val old = System.currentTimeMillis() - 2L * 60L * 60L * 1000L
        listOf(claimed, orphan).forEach { it.writeText("jpeg bytes"); it.setLastModified(old) }

        assertEquals("only the unclaimed photo is removed", 1, store.sweepOrphans())
        assertTrue("the record's photo stays", claimed.exists())
        assertTrue(orphan.exists() == false)
    }

    @Test
    fun theCameraWritesItsShotsIntoThePendingFolder() {
        val dir = tempDir()
        val store = CaptureStore(dir)
        val photo = store.newPhotoFile()
        assertEquals(dir.absolutePath, photo.parentFile!!.absolutePath)
        assertTrue(photo.name.endsWith(".jpg"))
        // A photo on its own is not a queue entry: only records count as work to do.
        photo.writeText("jpeg bytes")
        assertTrue(store.load().isEmpty())
    }
}
