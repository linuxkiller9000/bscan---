package com.scanfi.app.core.data.db

/** One page whose text contains what the person searched for. */
data class PageSearchRow(
    val pageId: String,
    val projectId: String,
    val projectName: String,
    val pageName: String,
    val pageOrder: Int,
    val text: String?,
)
