package com.scanfi.app.core.util

/**
 * One run at a time, held from the moment a button is tapped rather than from the moment the coroutine starts.
 *
 * A screen that guards a long action with a `busy` flag alone has a gap: the flag is set inside the coroutine, and
 * a second tap can arrive before that coroutine runs. In the editor that gap opened two editors; in the export
 * screen it starts two exports writing the same file. The flag cannot close it because it changes on the next
 * frame; this can, because it is taken synchronously in the click handler's own call.
 */
class SingleFlight {

    private var held = false

    /** @return true when the caller now holds it, false when a run is already in flight. */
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
