package com.scanfi.app.core.model

import com.scanfi.app.ocr.OcrLine

data class ScanProject(
    val id: String,
    val name: String,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val pageCount: Int,
    val coverThumbnailPath: String?,
    val pages: List<ScanPage> = emptyList(),
) {
    /**
     * Pages with no reading and no correction: not searchable, not exportable as text. A long chapter can leave
     * some of these behind when the background queue is full, and nothing used to say so.
     */
    val pagesNotRead: Int
        get() = pages.count { it.ocrText.isNullOrBlank() && it.editedText.isNullOrBlank() }
}

data class ScanPage(
    val id: String,
    val projectId: String,
    val pageOrder: Int,
    val displayName: String,
    val originalFilePath: String,
    val thumbnailFilePath: String?,
    val widthPx: Int,
    val heightPx: Int,
    val fileSizeBytes: Long,
    val mimeType: String,
    val createdAtEpochMs: Long,
    val edits: PageEdits = PageEdits.NONE,
    val ocrText: String? = null,
    val ocrLanguage: String? = null,
    val editedText: String? = null,
    val ocrConfidence: Int? = null,
    val previousOcrText: String? = null,
    /** Where each recognised line sat on the scan, normalised. Empty for pages read before v5. */
    val ocrLines: List<OcrLine> = emptyList(),
    /** His own per-line text, when he corrected the page in same layout. Empty otherwise. */
    val editedLines: List<OcrLine> = emptyList(),
) {
    /** What the user sees and exports: their corrected text if any, else the raw OCR result. */
    val displayText: String? get() = editedText ?: ocrText
}
