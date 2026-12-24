package com.scanfi.app.feature.ocr

import com.scanfi.app.core.model.ScanPage
import com.scanfi.app.core.model.ScanProject

/**
 * Which pages a reading run covers. With [unreadOnly] set it is only the pages nobody has read - no engine text
 * and no correction of his - which is the difference between filling three holes and re-reading a whole chapter.
 */
fun pagesToRead(project: ScanProject, unreadOnly: Boolean, onlyPageId: String?): List<ScanPage> {
    val withinScope = project.pages.filter { onlyPageId == null || it.id == onlyPageId }
    return if (unreadOnly) {
        withinScope.filter { it.ocrText.isNullOrBlank() && it.editedText.isNullOrBlank() }
    } else {
        withinScope
    }
}
