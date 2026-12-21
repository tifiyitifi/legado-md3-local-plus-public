package io.legado.app.ui.book.read

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadRandomDelegateTest {

    @Test
    fun `empty local pool always picks the shelf bucket`() {
        assertFalse(pickCombinedLocalBucket(shelfCount = 3, localCount = 0, dice = 0))
        assertFalse(pickCombinedLocalBucket(shelfCount = 0, localCount = 0, dice = 0))
    }

    @Test
    fun `empty shelf pool always picks the local bucket`() {
        assertTrue(pickCombinedLocalBucket(shelfCount = 0, localCount = 3, dice = 0))
    }

    @Test
    fun `local bucket wins only inside its weighted slice`() {
        // 书架 2 本、仅本地 1 本：骰子 0 选本地，1/2 选书架。
        assertTrue(pickCombinedLocalBucket(shelfCount = 2, localCount = 1, dice = 0))
        assertFalse(pickCombinedLocalBucket(shelfCount = 2, localCount = 1, dice = 1))
        assertFalse(pickCombinedLocalBucket(shelfCount = 2, localCount = 1, dice = 2))
    }

    @Test
    fun `out of range dice is treated as shelf`() {
        assertFalse(pickCombinedLocalBucket(shelfCount = 2, localCount = 2, dice = 4))
        assertFalse(pickCombinedLocalBucket(shelfCount = 2, localCount = 2, dice = -1))
    }

    @Test
    fun `only local bucket when shelf was fully excluded`() {
        assertTrue(pickCombinedLocalBucket(shelfCount = 0, localCount = 1, dice = 0))
    }
}
