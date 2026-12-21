package io.legado.app.localplus.localshelf

import org.junit.Assert.assertEquals
import org.junit.Test

class LocalShelfPickerTargetTest {

    @Test
    fun cancelledRelinkDoesNotBecomeAdd() {
        assertEquals(
            LocalShelfPickerTarget.None,
            LocalShelfPickerTarget.resolve(pendingRelinkId = "source-1", hasUri = false),
        )
    }

    @Test
    fun cancelledAddDoesNotBecomeAdd() {
        assertEquals(
            LocalShelfPickerTarget.None,
            LocalShelfPickerTarget.resolve(pendingRelinkId = null, hasUri = false),
        )
    }

    @Test
    fun pendingRelinkWithUriRelinksThatSource() {
        assertEquals(
            LocalShelfPickerTarget.RelinkSource("source-1"),
            LocalShelfPickerTarget.resolve(pendingRelinkId = "source-1", hasUri = true),
        )
    }

    @Test
    fun noPendingIntentWithUriAddsSource() {
        assertEquals(
            LocalShelfPickerTarget.AddSource,
            LocalShelfPickerTarget.resolve(pendingRelinkId = null, hasUri = true),
        )
    }
}
