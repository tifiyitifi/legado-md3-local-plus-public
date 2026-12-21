package io.legado.app.ui.main.bookshelf

import io.legado.app.data.entities.BookGroup
import io.legado.app.localplus.localshelf.LocalShelfGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BookshelfSearchHandoffTest {

    @Test
    fun enteringLocalShelfKeepsNormalSearchAndClearsIt() {
        val result = BookshelfSearchHandoff.onGroupChange(
            fromGroupId = 1L,
            toGroupId = LocalShelfGroup.Id,
            searchMode = true,
            searchKey = "三体",
            saved = BookshelfSearchSnapshot(),
        )

        assertFalse(result.searchMode)
        assertEquals("", result.searchKey)
        assertEquals(BookshelfSearchSnapshot(searchMode = true, searchKey = "三体"), result.saved)
    }

    @Test
    fun leavingLocalShelfRestoresTheSavedNormalSearch() {
        val result = BookshelfSearchHandoff.onGroupChange(
            fromGroupId = LocalShelfGroup.Id,
            toGroupId = BookGroup.IdAll,
            searchMode = false,
            searchKey = "本地关键字",
            saved = BookshelfSearchSnapshot(searchMode = true, searchKey = "三体"),
        )

        assertTrue(result.searchMode)
        assertEquals("三体", result.searchKey)
        assertEquals(BookshelfSearchSnapshot(searchMode = true, searchKey = "三体"), result.saved)
    }

    @Test
    fun normalGroupSwitchKeepsSearchAndSnapshotUntouched() {
        val saved = BookshelfSearchSnapshot(searchMode = true, searchKey = "旧")
        val result = BookshelfSearchHandoff.onGroupChange(
            fromGroupId = 1L,
            toGroupId = 2L,
            searchMode = true,
            searchKey = "当前",
            saved = saved,
        )

        assertTrue(result.searchMode)
        assertEquals("当前", result.searchKey)
        assertEquals(saved, result.saved)
    }

    @Test
    fun stayingInLocalShelfDoesNotClearItsOwnSearch() {
        val result = BookshelfSearchHandoff.onGroupChange(
            fromGroupId = LocalShelfGroup.Id,
            toGroupId = LocalShelfGroup.Id,
            searchMode = true,
            searchKey = "本地目录",
            saved = BookshelfSearchSnapshot(),
        )

        assertTrue(result.searchMode)
        assertEquals("本地目录", result.searchKey)
    }
}
