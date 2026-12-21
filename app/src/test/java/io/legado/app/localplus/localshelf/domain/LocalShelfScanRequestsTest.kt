package io.legado.app.localplus.localshelf.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalShelfScanRequestsTest {

    @Test
    fun duplicateRequestsAreDroppedUntilTheSourceFinishes() {
        val requests = LocalShelfScanRequests()
        assertTrue(requests.enqueue("a"))
        assertFalse(requests.enqueue("a"))
        assertEquals(1, requests.size())

        requests.finish("a")
        assertTrue(requests.enqueue("a"))
    }

    @Test
    fun clearReturnsPendingIdsInInsertionOrderAndEmptiesTheSet() {
        val requests = LocalShelfScanRequests()
        requests.enqueue("a")
        requests.enqueue("b")
        requests.enqueue("c")

        assertEquals(listOf("a", "b", "c"), requests.clear())
        assertEquals(0, requests.size())
        assertFalse(requests.contains("a"))
    }

    @Test
    fun finishingAnUnknownSourceIsHarmless() {
        val requests = LocalShelfScanRequests()
        requests.finish("ghost")
        assertEquals(0, requests.size())
    }
}
