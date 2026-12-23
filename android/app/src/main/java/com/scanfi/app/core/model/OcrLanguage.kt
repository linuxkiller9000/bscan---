package com.scanfi.app.core.model

data class OcrLanguage(
    val tesseractCode: String,
    val englishName: String,
    val nativeName: String,
    val isRtl: Boolean,
    val isInstalled: Boolean,
)

object SupportedOcrLanguages {
    val initialCatalog: List<OcrLanguage> = listOf(
        OcrLanguage("eng", "English", "English", isRtl = false, isInstalled = true),
        OcrLanguage("ara", "Arabic", "العربية", isRtl = true, isInstalled = true),
    )
}
