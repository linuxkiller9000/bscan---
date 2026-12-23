package com.scanfi.app.feature.ocr

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.scanfi.app.core.data.storage.SampledBitmapLoader
import com.scanfi.app.core.model.ScanPage
import com.scanfi.app.core.ui.components.SampledLocalImage
import com.scanfi.app.core.ui.theme.BscanThemeTokens

/**
 * The page itself, small, next to its text. Correcting a reading without being able to see the page means
 * trusting your memory of what it said; tapping this opens the page at full size in the editor.
 */
@Composable
internal fun PageThumb(
    page: ScanPage,
    bitmapLoader: SampledBitmapLoader,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val extended = BscanThemeTokens.extendedColors
    val shape = RoundedCornerShape(6.dp)
    Surface(
        modifier = modifier.size(width = 44.dp, height = 60.dp).clip(shape),
        shape = shape,
        border = BorderStroke(1.dp, extended.borderSubtle),
        color = extended.surfaceElevated,
        onClick = onClick ?: {},
        enabled = onClick != null,
    ) {
        SampledLocalImage(
            filePath = page.thumbnailFilePath ?: page.originalFilePath,
            maxLongEdgePx = 240,
            bitmapLoader = bitmapLoader,
            contentDescription = page.displayName,
        )
    }
}
