package io.legado.app.localplus.localshelf.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalSortKeyTest {

    @Test
    fun padsNumericRuns() {
        assertEquals("book 0000000002", LocalSortKey.padNumbers("book 2"))
        assertEquals("book 0000000010", LocalSortKey.padNumbers("book 10"))
        assertEquals("a0000000001b0000000022", LocalSortKey.padNumbers("a1b22"))
    }

    @Test
    fun naturalNumbersSortBeforeLongerNumbers() {
        val two = LocalSortKey.of("Book 2.epub", isDir = false)
        val ten = LocalSortKey.of("Book 10.epub", isDir = false)
        assertTrue(two < ten)
    }

    @Test
    fun numericRunsAtOrAboveTenDigitsKeepOrder() {
        assertEquals("book 10109999999999", LocalSortKey.padNumbers("book 9999999999"))
        assertEquals("book 101110000000000", LocalSortKey.padNumbers("book 10000000000"))
        assertTrue(
            LocalSortKey.of("Book 9999999999.epub", isDir = false) <
                LocalSortKey.of("Book 10000000000.epub", isDir = false)
        )
    }

    @Test
    fun filesCompareWithoutExtension() {
        val epub = LocalSortKey.of("Three-Body.epub", isDir = false)
        val txt = LocalSortKey.of("Three-Body.txt", isDir = false)
        assertEquals(epub, txt)
    }

    @Test
    fun directoriesKeepTheirFullName() {
        val a = LocalSortKey.of("v1.2", isDir = true)
        val b = LocalSortKey.of("v1.2.epub", isDir = false)
        assertEquals(a, b)
    }

    @Test
    fun chineseNamesHaveStableOrder() {
        val a = LocalSortKey.of("三体", isDir = false)
        val b = LocalSortKey.of("三体 2", isDir = false)
        assertTrue(a < b)
    }
}
