package io.legado.app.localplus

import io.legado.app.exception.NoStackTraceException

/** Local+ has no release channel in Phase 0; never offer upstream APKs. */
object UpdatePolicy {
    const val isEnabled: Boolean = false

    fun ensureDisabled() {
        if (!isEnabled) {
            throw NoStackTraceException("Local+ online updates are disabled")
        }
    }
}
