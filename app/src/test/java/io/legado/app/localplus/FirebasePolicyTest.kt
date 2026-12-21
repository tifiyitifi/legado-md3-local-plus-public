package io.legado.app.localplus

import io.legado.app.domain.model.settings.OtherSettings
import io.legado.app.utils.FirebaseManager
import org.junit.Assert.assertFalse
import org.junit.Test

class FirebasePolicyTest {
    @Test
    fun analyticsDisabledByDefault() {
        assertFalse(OtherSettings().firebaseEnable)
        assertFalse(FirebaseManager.isEnabled)
    }
}
