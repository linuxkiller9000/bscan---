package com.scanfi.app.core.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SingleFlightTest {

    @Test
    fun `a second tap while a run is in flight gets nothing`() {
        val gate = SingleFlight()

        assertTrue(gate.tryHold())
        assertFalse("a double tap must not start a second run", gate.tryHold())
        assertTrue(gate.isHeld)
    }

    @Test
    fun `the next run works once the first one finished`() {
        val gate = SingleFlight()

        assertTrue(gate.tryHold())
        gate.release()

        assertFalse(gate.isHeld)
        assertTrue(gate.tryHold())
    }

    @Test
    fun `a failed run still frees it`() {
        val gate = SingleFlight()

        assertTrue(gate.tryHold())
        runCatching { throw IllegalStateException("save failed") }
        gate.release()

        assertTrue("a failure must not lock the next run out", gate.tryHold())
    }
}
