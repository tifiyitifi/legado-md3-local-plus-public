package io.legado.app.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadLandingGateTest {

    @Test
    fun `same route token is applied only once`() {
        assertTrue(ReadLandingGate.shouldApply(token = 42L, lastAppliedToken = 0L))
        assertFalse(ReadLandingGate.shouldApply(token = 42L, lastAppliedToken = 42L))
    }

    @Test
    fun `a new random jump applies even to the same book`() {
        assertTrue(ReadLandingGate.shouldApply(token = 43L, lastAppliedToken = 42L))
    }

    @Test
    fun `legacy routes without a token keep the old behavior`() {
        assertTrue(ReadLandingGate.shouldApply(token = 0L, lastAppliedToken = 42L))
    }
}
