package com.scanfi.app.models

import android.content.Context
import java.io.File

/** Installs the models bundled in the APK into app-private storage. Fully offline. */
class ModelStore(private val context: Context) {

    private val root: File get() = File(context.filesDir, "models")

    /** Directory whose "tessdata" child holds the traineddata files, as Tesseract expects. */
    val tessRoot: File get() = File(root, "tess")

    fun ensure(model: BundledModel): File {
        val dest = when (model) {
            BundledModel.TESS_ENG, BundledModel.TESS_ARA -> File(File(tessRoot, "tessdata"), model.fileName)
            BundledModel.UVDOC_GRID, BundledModel.PPOCR_DET, BundledModel.PPOCR_REC_AR, BundledModel.PPOCR_DICT,
            BundledModel.PPOCR_REC_LATIN, BundledModel.PPOCR_DICT_LATIN -> File(root, model.fileName)
        }
        return ModelFiles.ensureInstalled(dest, model.sha256) { context.assets.open(model.assetPath) }
    }
}
