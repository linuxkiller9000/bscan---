package com.bscan.app.feature.editor

/**
 * One save at a time, held from the moment a button is tapped rather than from the moment the coroutine starts.
 *
 * The arrows in the editor are disabled while the screen is busy, but busy was only set inside the coroutine that
 * save() launched: two taps inside that gap launched two saves and two navigations, which is two editors on the
 * back stack. The state flag cannot close that gap because it changes on the next frame; this can, because it is
 * taken synchronously in the click handler's own call.
 */
class SaveGate {

    private var held = false

    /** @return true when the caller now holds the gate, false when a save is already running. */
    @Synchronized
    fun tryHold(): Boolean {
        if (held) return false
        held = true
        return true
    }

    @Synchronized
    fun release() {
        held = false
    }

    @get:Synchronized
    val isHeld: Boolean get() = held
}
