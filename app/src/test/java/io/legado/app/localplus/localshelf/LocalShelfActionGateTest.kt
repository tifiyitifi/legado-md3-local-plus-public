package io.legado.app.localplus.localshelf

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalShelfActionGateTest {

    @Test
    fun sameKeyRunsOnceUntilFinished() {
        val gate = LocalShelfActionGate()

        assertTrue(gate.tryStart("source:book.txt"))
        assertTrue(gate.isRunning("source:book.txt"))
        assertFalse(gate.tryStart("source:book.txt"))

        gate.finish("source:book.txt")

        assertFalse(gate.isRunning("source:book.txt"))
        assertTrue(gate.tryStart("source:book.txt"))
    }

    @Test
    fun differentKeysDoNotBlockEachOther() {
        val gate = LocalShelfActionGate()

        assertTrue(gate.tryStart("source:a.txt"))
        assertTrue(gate.tryStart("source:b.txt"))
        assertTrue(gate.isRunning("source:a.txt"))
        assertTrue(gate.isRunning("source:b.txt"))
    }
}
