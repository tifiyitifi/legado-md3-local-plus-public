package io.legado.app.localplus.localshelf

import io.legado.app.localplus.localshelf.domain.EmptyListingOutcome
import io.legado.app.localplus.localshelf.domain.emptyListingOutcome
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 回归：provider 返回空列表时不能立即把整层有效索引标成失效。
 */
class LocalShelfScanPolicyTest {

    @Test
    fun `first empty listing keeps the index as suspicious`() {
        assertEquals(
            EmptyListingOutcome.KEEP_SUSPECT,
            emptyListingOutcome(
                permissionValid = true,
                directoryExists = true,
                alreadySuspected = false,
            ),
        )
    }

    @Test
    fun `second empty listing confirms the deletion`() {
        assertEquals(
            EmptyListingOutcome.CONFIRM_ABSENT,
            emptyListingOutcome(
                permissionValid = true,
                directoryExists = true,
                alreadySuspected = true,
            ),
        )
    }

    @Test
    fun `revoked permission always keeps the index`() {
        assertEquals(
            EmptyListingOutcome.FORBIDDEN,
            emptyListingOutcome(
                permissionValid = false,
                directoryExists = true,
                alreadySuspected = true,
            ),
        )
    }

    @Test
    fun `missing directory is unreadable instead of absent`() {
        assertEquals(
            EmptyListingOutcome.UNREADABLE,
            emptyListingOutcome(
                permissionValid = true,
                directoryExists = false,
                alreadySuspected = true,
            ),
        )
    }
}
