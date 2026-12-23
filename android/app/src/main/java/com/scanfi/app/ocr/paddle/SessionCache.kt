package com.scanfi.app.ocr.paddle

/**
 * One value per key, built the first time it is asked for and kept for the life of the process.
 *
 * The OCR engine used to build and close a fresh ONNX session for every page, so every page paid for
 * loading a 4.8 MB detector and an 8 MB recogniser again, and two pages in flight kept two copies of both.
 * The models never change while the app runs, so they are loaded once. The lock is held while a value is
 * built on purpose: two pages starting at the same moment must not both load the same model.
 */
internal class SessionCache<V>(private val load: (String) -> V) {

    private val lock = Any()
    private val values = HashMap<String, V>()

    fun get(key: String): V = synchronized(lock) { values.getOrPut(key) { load(key) } }

    fun size(): Int = synchronized(lock) { values.size }
}
