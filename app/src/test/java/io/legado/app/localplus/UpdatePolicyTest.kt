package io.legado.app.localplus

import io.legado.app.exception.NoStackTraceException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class UpdatePolicyTest {
    @Test
    fun neverUsesUpstreamReleases() {
        assertFalse(UpdatePolicy.isEnabled)
        assertThrows(NoStackTraceException::class.java) {
            UpdatePolicy.ensureDisabled()
        }
    }
}
