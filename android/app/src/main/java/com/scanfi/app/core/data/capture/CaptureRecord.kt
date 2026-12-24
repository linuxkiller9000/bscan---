package com.scanfi.app.core.data.capture

import java.io.File

/**
 * One shot waiting to be stored, written next to its photo so that closing the screen, or the process being
 * killed, does not lose a page he took.
 *
 * Plain text on purpose: it has to survive a half-finished write and be readable when something goes wrong,
 * and it must not depend on the database that the save itself writes to.
 */
data class CaptureRecord(
    val id: String,
    val photoPath: String,
    /** The project this shot belongs to, when the camera already had one. */
    val projectId: String?,
    /** The scan session: shots of one session share the project the first of them creates. */
    val sessionKey: String,
    val retakePageId: String?,
    /** The outline the user saw when the photo was taken, as eight normalized values. */
    val crop: FloatArray?,
    /** Two halves when the shot was an open book. */
    val spread: List<FloatArray>,
    val shotAt: Long,
) {
    fun toText(): String = buildString {
        append("v=1\n")
        append("id=").append(id).append('\n')
        append("photo=").append(photoPath).append('\n')
        append("project=").append(projectId ?: "-").append('\n')
        append("session=").append(sessionKey).append('\n')
        append("retake=").append(retakePageId ?: "-").append('\n')
        append("shot=").append(shotAt).append('\n')
        append("crop=").append(crop?.let(::floats) ?: "-").append('\n')
        append("spread=")
        append(if (spread.isEmpty()) "-" else spread.joinToString(";") { floats(it) })
        append('\n')
    }

    companion object {
        private fun floats(values: FloatArray) = values.joinToString(",")

        private fun parseFloats(text: String): FloatArray? {
            val parts = text.split(',').map { it.trim().toFloatOrNull() ?: return null }
            return if (parts.size == 8) parts.toFloatArray() else null
        }

        /** Null when the text is not a record we can act on; the caller then drops the file. */
        fun parse(text: String): CaptureRecord? {
            val fields = text.lineSequence()
                .mapNotNull { line ->
                    val at = line.indexOf('=')
                    if (at <= 0) null else line.substring(0, at) to line.substring(at + 1)
                }
                .toMap()
            val id = fields["id"]?.takeIf { it.isNotBlank() } ?: return null
            val photo = fields["photo"]?.takeIf { it.isNotBlank() } ?: return null
            val crop = fields["crop"]?.takeIf { it != "-" }?.let(::parseFloats)
            val spread = fields["spread"]
                ?.takeIf { it != "-" }
                ?.split(';')
                ?.mapNotNull(::parseFloats)
                .orEmpty()
            return CaptureRecord(
                id = id,
                photoPath = photo,
                projectId = fields["project"]?.takeIf { it != "-" },
                sessionKey = fields["session"] ?: id,
                retakePageId = fields["retake"]?.takeIf { it != "-" },
                crop = crop,
                spread = spread,
                shotAt = fields["shot"]?.toLongOrNull() ?: 0L,
            )
        }
    }
}

/**
 * The pending folder: one record per shot waiting to be stored, and the photos themselves.
 *
 * A record is written before the shot is queued and deleted once it is stored, so what is left in this folder
 * is exactly the work that still has to happen. On the next launch that work is picked up again, in the order
 * the photos were taken.
 */
class CaptureStore(private val dir: File) {

    private fun recordFile(id: String) = File(dir, "$id.txt")

    /** Where the camera writes a shot: the pending folder itself, which is cleared by the OS only after we are done. */
    fun newPhotoFile(): File {
        ensureDir()
        return File(dir, "shot-${java.util.UUID.randomUUID()}.jpg")
    }

    private fun ensureDir() {
        if (!dir.exists()) dir.mkdirs()
    }

    /** Writes the record, or returns false when it could not be written (no space, no permission). */
    fun save(record: CaptureRecord): Boolean {
        ensureDir()
        return runCatching {
            val target = recordFile(record.id)
            val temp = File(dir, ".${record.id}.tmp")
            temp.writeText(record.toText())
            if (!temp.renameTo(target)) {
                target.writeText(record.toText())
                temp.delete()
            }
            true
        }.getOrDefault(false)
    }

    fun delete(id: String) {
        recordFile(id).delete()
    }

    /** Every record still waiting, oldest shot first. Files that cannot be read are removed, not kept. */
    fun load(): List<CaptureRecord> {
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".txt") } ?: return emptyList()
        return files
            .mapNotNull { file ->
                val record = runCatching { CaptureRecord.parse(file.readText()) }.getOrNull()
                if (record == null) {
                    file.delete()
                    null
                } else {
                    record
                }
            }
            .sortedBy { it.shotAt }
    }

    /**
     * Photos with no record: the process died between the camera writing the file and the record being written,
     * so nothing knows what to do with them. They are removed once they are clearly stale, and the count is
     * returned so the fact is logged rather than swallowed.
     */
    fun sweepOrphans(now: Long = System.currentTimeMillis(), maxAgeMs: Long = 60L * 60L * 1000L): Int {
        val referenced = load().map { File(it.photoPath).absolutePath }.toSet()
        var removed = 0
        dir.listFiles { f -> f.isFile && (f.name.endsWith(".jpg") || f.name.endsWith(".tmp")) }?.forEach { file ->
            if (file.absolutePath in referenced) return@forEach
            if (now - file.lastModified() < maxAgeMs) return@forEach
            if (file.delete()) removed++
        }
        return removed
    }

    /**
     * The session's project is known now: write it into the records that are still waiting, so a kill after
     * this point does not send the next shot of the same session into a second project.
     */
    fun attachProject(sessionKey: String, projectId: String): Int {
        val pending = load().filter { it.sessionKey == sessionKey && it.projectId == null }
        pending.forEach { save(it.copy(projectId = projectId)) }
        return pending.size
    }
}
