package com.bscan.app.core.model

data class ScanProject(
    val id: String,
    val name: String,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val pageCount: Int,
    val coverThumbnailPath: String?,
    val pages: List<ScanPage> = emptyList(),
)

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
) {
    /** What the user sees and exports: their corrected text if any, else the raw OCR result. */
    val displayText: String? get() = editedText ?: ocrText
}
