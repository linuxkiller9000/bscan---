package com.scanfi.app.models

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

class ModelIntegrityException(message: String) : IOException(message)

/** A model file that ships inside the APK under assets/, with the SHA-256 it must have. */
enum class BundledModel(val assetPath: String, val fileName: String, val sha256: String, val sizeBytes: Long) {
    TESS_ENG("tessdata_fast/eng.traineddata", "eng.traineddata", "7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2", 4_113_088L),
    TESS_ARA("tessdata_fast/ara.traineddata", "ara.traineddata", "e3206d3dc87fd50c24a0fb9f01838615911d25168f4e64415244b67d2bb3e729", 1_432_056L),
    PPOCR_DET("ppocr/ppocr_det_v5_mobile.onnx", "ppocr_det_v5_mobile.onnx", "a431985659dc921974177a95adcfbb90fd9e51989a5e04d70d0b75f597b6e61d", 4_826_518L),
    PPOCR_REC_AR("ppocr/ppocr_rec_arabic_v5_mobile.onnx", "ppocr_rec_arabic_v5_mobile.onnx", "799113ebf267fbe742deb99eb36e8d42c9ddc5291ceacf92add41b4d52a59110", 7_998_947L),
    PPOCR_DICT("ppocr/ppocr_arabic_dict.txt", "ppocr_arabic_dict.txt", "8f239c13f6c8b1bdf15f332a65a05002ddd4d99b9286a4bfaf6f0327c36ebbec", 2_368L),
    PPOCR_REC_LATIN("ppocr/ppocr_rec_latin_v5_mobile.onnx", "ppocr_rec_latin_v5_mobile.onnx", "7888113072263cb471b93f66dd5e2ad70548dc526fa1ace760d0d973dd121498", 8_042_023L),
    PPOCR_DICT_LATIN("ppocr/ppocr_latin_dict.txt", "ppocr_latin_dict.txt", "c3ab00106e4a4d151a8575b1129b91901a68a35b79a81fd63faab00418b87d75", 2_615L),
    UVDOC_GRID("uvdoc/uvdoc_grid.onnx", "uvdoc_grid.onnx", "e50d22315afd559ce3274615a6f69a48cc3a63174aa6f7d8acb83e55ca6615a7", 31_683_860L),
}

/** Pure file logic (JVM testable): copy a bundled stream to disk, verify it, repair if the copy is bad. */
object ModelFiles {

    fun sha256(file: File): String = file.inputStream().use { sha256(it) }

    fun sha256(input: InputStream): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            md.update(buf, 0, n)
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun isValid(file: File, expectedSha256: String): Boolean =
        file.isFile && file.length() > 0 && sha256(file).equals(expectedSha256, ignoreCase = true)

    /**
     * Makes sure [dest] exists with the expected checksum. A missing or damaged copy is replaced
     * from [openSource]; if the source itself is damaged we fail loudly instead of using it.
     */
    fun ensureInstalled(dest: File, expectedSha256: String, openSource: () -> InputStream): File {
        if (isValid(dest, expectedSha256)) return dest
        dest.parentFile?.mkdirs()
        val tmp = File(dest.parentFile, ".${dest.name}.tmp")
        try {
            openSource().use { input -> tmp.outputStream().use { input.copyTo(it, 64 * 1024) } }
            if (!isValid(tmp, expectedSha256)) {
                throw ModelIntegrityException("Model ${dest.name} is missing or corrupt in this build (checksum mismatch)")
            }
            if (dest.exists()) dest.delete()
            if (!tmp.renameTo(dest)) { tmp.copyTo(dest, overwrite = true); tmp.delete() }
        } finally {
            if (tmp.exists()) tmp.delete()
        }
        return dest
    }
}
