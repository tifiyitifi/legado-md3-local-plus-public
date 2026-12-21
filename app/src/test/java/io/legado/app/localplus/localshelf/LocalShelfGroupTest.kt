package io.legado.app.localplus.localshelf

import io.legado.app.data.entities.BookGroup
import io.legado.app.ui.main.bookshelf.BookGroupUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalShelfGroupTest {

    private val local = LocalShelfGroup.toBookGroupUi("本地书库")

    private fun group(id: Long, name: String = "g$id") = BookGroupUi(
        groupId = id,
        groupName = name,
        cover = null,
        order = 0,
        enableRefresh = true,
        show = true,
        bookSort = -1,
        isPrivate = false,
    )

    @Test
    fun injectsAfterAllGroup() {
        val groups = listOf(group(BookGroup.IdAll, "全部"), group(1L, "A"), group(2L, "B"))

        val injected = LocalShelfGroupInjection.inject(groups, local)

        assertEquals(listOf(BookGroup.IdAll, LocalShelfGroup.Id, 1L, 2L), injected.map { it.groupId })
        assertSame(local, injected[1])
    }

    @Test
    fun appendsWhenAllGroupIsMissing() {
        val groups = listOf(group(1L, "A"))

        val injected = LocalShelfGroupInjection.inject(groups, local)

        assertEquals(listOf(1L, LocalShelfGroup.Id), injected.map { it.groupId })
    }

    @Test
    fun doesNotDuplicateAnExistingLocalGroup() {
        val groups = listOf(group(BookGroup.IdAll), local, group(1L))

        val injected = LocalShelfGroupInjection.inject(groups, local)

        assertSame(groups, injected)
        assertEquals(1, injected.count { it.groupId == LocalShelfGroup.Id })
    }

    @Test
    fun selectedIndexFindsInjectedGroup() {
        val groups = listOf(group(BookGroup.IdAll), local, group(1L))

        assertEquals(1, LocalShelfGroupInjection.selectedIndex(groups, LocalShelfGroup.Id))
    }

    @Test
    fun selectedIndexFallsBackToAllWhenPersistedGroupIsGone() {
        val groups = listOf(group(BookGroup.IdAll), group(1L))

        assertEquals(0, LocalShelfGroupInjection.selectedIndex(groups, LocalShelfGroup.Id))
    }

    @Test
    fun selectedIndexFallsBackToFirstWhenAllIsAlsoGone() {
        val groups = listOf(group(1L), group(2L))

        assertEquals(0, LocalShelfGroupInjection.selectedIndex(groups, LocalShelfGroup.Id))
    }

    @Test
    fun virtualIdNeverCollidesWithSystemGroups() {
        val systemIds = listOf(
            BookGroup.IdRoot, BookGroup.IdAll, BookGroup.IdLocal, BookGroup.IdAudio,
            BookGroup.IdNetNone, BookGroup.IdLocalNone, BookGroup.IdManga, BookGroup.IdVideo,
            BookGroup.IdText, BookGroup.IdError, BookGroup.IdReading, BookGroup.IdUnread,
            BookGroup.IdReadFinished, BookGroup.IdReadFinishedUpdate, BookGroup.IdReadFinishedComplete,
        )

        assertTrue(systemIds.none { it == LocalShelfGroup.Id })
    }
}
