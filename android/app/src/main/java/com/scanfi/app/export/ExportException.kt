package com.scanfi.app.export

import java.io.IOException

/**
 * A failed export with a reason the screen can say in the person's own language.
 *
 * The messages used to be English sentences thrown from the writer, and the screen wrapped them in a
 * localised "Export failed: %s", so an Arabic phone showed an English sentence inside an Arabic frame.
 */
class ExportException(val reason: Reason, detail: String? = null, cause: Throwable? = null) :
    IOException(detail ?: reason.name, cause) {

    enum class Reason {
        /** The project has no pages. */
        NO_PAGES,

        /** Every page was unreadable (file deleted, image corrupt). */
        NONE_READABLE,

        /** The file could not be written: storage full, permission, a directory that is not writable. */
        WRITE_FAILED,

        /** Anything else. */
        OTHER,
    }
}
