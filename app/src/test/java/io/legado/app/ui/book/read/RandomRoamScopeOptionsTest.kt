package io.legado.app.ui.book.read

import io.legado.app.feature.reader.core.random.RandomRoamScope
import io.legado.app.feature.reader.core.random.sameTarget
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RandomRoamScopeOptionsTest {

    @Test
    fun `captured folder stays selected after the current book moves into a subfolder`() {
        // 用户抓取的是 novels/a；当前书后来漫游到 novels/a/sub，范围本身不变。
        val captured = RandomRoamScope.LocalDirectory(
            sourceId = "s1",
            path = "novels/a",
            recursive = true,
            displayPath = "内部存储/Books/novels/a",
        )

        assertTrue(isDirectoryScopeSelected(captured, recursive = true))
        assertFalse(isDirectoryScopeSelected(captured, recursive = false))
    }

    @Test
    fun `recursion must match the active folder scope`() {
        val nonRecursive = RandomRoamScope.LocalDirectory("s1", "novels/a", recursive = false)

        assertFalse(isDirectoryScopeSelected(nonRecursive, recursive = true))
        assertTrue(isDirectoryScopeSelected(nonRecursive, recursive = false))
    }

    @Test
    fun `non directory scope is never selected`() {
        assertFalse(isDirectoryScopeSelected(RandomRoamScope.LocalShelf, recursive = true))
        assertFalse(isDirectoryScopeSelected(RandomRoamScope.Bookshelf, recursive = false))
    }

    @Test
    fun `display path does not change folder scope identity`() {
        val captured = RandomRoamScope.LocalDirectory(
            sourceId = "s1",
            path = "novels/a",
            recursive = true,
            displayPath = "内部存储/Books/novels/a",
        )
        val restored = RandomRoamScope.LocalDirectory(
            sourceId = "s1",
            path = "novels/a",
            recursive = true,
        )

        assertTrue(captured.sameTarget(restored))
        assertFalse(captured.sameTarget(restored.copy(recursive = false)))
        assertFalse(captured.sameTarget(restored.copy(path = "novels/b")))
    }
}
