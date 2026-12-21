package io.legado.app.localplus.localshelf.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalShelfRefreshPolicyTest {

    private val base = LocalShelfQuerySpec(
        mode = LocalShelfMode.BOOKS,
        sourceIds = listOf("s1"),
    )

    @Test
    fun firstRefreshStartsFromTheFirstPage() {
        assertFalse(LocalShelfRefreshPolicy.shouldPreservePage(null, base))
        assertEquals(1, LocalShelfRefreshPolicy.pagesToLoad(0, false))
    }

    @Test
    fun unchangedSpecKeepsLoadedPages() {
        assertTrue(LocalShelfRefreshPolicy.shouldPreservePage(base, base))
        assertEquals(3, LocalShelfRefreshPolicy.pagesToLoad(2, true))
    }

    @Test
    fun changedPathResetsToTheFirstPage() {
        val moved = base.copy(mode = LocalShelfMode.PATH, sourceId = "s1", path = "novel")

        assertFalse(LocalShelfRefreshPolicy.shouldPreservePage(base, moved))
        assertEquals(1, LocalShelfRefreshPolicy.pagesToLoad(4, false))
    }

    @Test
    fun changedSortOrFilterResetsToTheFirstPage() {
        assertFalse(LocalShelfRefreshPolicy.shouldPreservePage(base, base.copy(sort = LocalShelfSort.SIZE)))
        assertFalse(
            LocalShelfRefreshPolicy.shouldPreservePage(
                base,
                base.copy(sortDescending = true),
            ),
        )
        assertFalse(LocalShelfRefreshPolicy.shouldPreservePage(base, base.copy(includeMissing = true)))
        assertFalse(
            LocalShelfRefreshPolicy.shouldPreservePage(
                base,
                base.copy(sourceIds = listOf("s1", "s2")),
            ),
        )
    }

    @Test
    fun searchOnlyIsNotAPageResetWhenQueryIsUnchanged() {
        // 搜索词是 spec 的一部分；只有它变化时才重置，扫描进度变化不会动它。
        assertTrue(LocalShelfRefreshPolicy.shouldPreservePage(base, base))
        assertFalse(LocalShelfRefreshPolicy.shouldPreservePage(base, base.copy(searchKey = "abc")))
    }
}
