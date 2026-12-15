package com.bscan.app.feature.editor

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SaveGateTest {

    @Test
    fun `a second tap while a save runs gets nothing`() {
        val gate = SaveGate()

        assertTrue(gate.tryHold())
        assertFalse("a double tap must not start a second save", gate.tryHold())
        assertTrue(gate.isHeld)
    }

    @Test
    fun `the next save works once the first one finished`() {
        val gate = SaveGate()

        assertTrue(gate.tryHold())
        gate.release()

        assertFalse(gate.isHeld)
        assertTrue(gate.tryHold())
    }

    @Test
    fun `a failed save still frees the gate`() {
        val gate = SaveGate()

        assertTrue(gate.tryHold())
        runCatching { throw IllegalStateException("save failed") }
        gate.release()

        assertTrue("a failure must not lock the editor out of saving", gate.tryHold())
    }
}
