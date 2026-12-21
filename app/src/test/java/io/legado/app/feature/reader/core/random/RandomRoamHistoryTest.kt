package io.legado.app.feature.reader.core.random

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RandomRoamHistoryTest {

    private fun stop(
        chapter: Int,
        pos: Int = 0,
        book: String = "book",
    ) = RandomRoamStop(
        bookUrl = book,
        bookName = book,
        chapterIndex = chapter,
        chapterPos = pos,
        chapterTitle = "第${chapter + 1}章",
        chapterCount = 100,
        createdAt = chapter.toLong(),
    )

    @Test
    fun `push appends and moves the cursor to the newest entry`() {
        var state = RandomRoamHistory.push(RandomRoamHistoryState(), stop(1), limit = 100)
        state = RandomRoamHistory.push(state, stop(2), limit = 100)

        assertEquals(listOf(1, 2), state.entries.map { it.chapterIndex })
        assertEquals(1, state.cursor)
        assertEquals(2, state.current?.chapterIndex)
        assertEquals(1, state.previous?.chapterIndex)
        assertEquals(1, state.next?.chapterIndex)
        assertTrue(state.canTraverse)
    }

    @Test
    fun `push from an older cursor keeps the newer entries`() {
        var state = RandomRoamHistoryState()
        (1..3).forEach { state = RandomRoamHistory.push(state, stop(it), limit = 100) }
        state = RandomRoamHistory.previous(state) // cursor -> 1 (chapter 2)

        state = RandomRoamHistory.push(state, stop(9), limit = 100)

        assertEquals(listOf(1, 2, 3, 9), state.entries.map { it.chapterIndex })
        assertEquals(3, state.cursor)
        assertEquals(9, state.current?.chapterIndex)
    }

    @Test
    fun `previous wraps from the oldest to the newest`() {
        var state = RandomRoamHistoryState()
        (1..3).forEach { state = RandomRoamHistory.push(state, stop(it), limit = 100) }
        state = RandomRoamHistory.moveCursor(state, 0)

        state = RandomRoamHistory.previous(state)

        assertEquals(2, state.cursor)
        assertEquals(3, state.current?.chapterIndex)
    }

    @Test
    fun `next wraps from the newest to the oldest`() {
        var state = RandomRoamHistoryState()
        (1..3).forEach { state = RandomRoamHistory.push(state, stop(it), limit = 100) }
        // push leaves the cursor on the newest entry
        state = RandomRoamHistory.next(state)

        assertEquals(0, state.cursor)
        assertEquals(1, state.current?.chapterIndex)
    }

    @Test
    fun `previous and next do nothing with one entry`() {
        val state = RandomRoamHistory.push(RandomRoamHistoryState(), stop(1), limit = 100)

        assertEquals(state, RandomRoamHistory.previous(state))
        assertEquals(state, RandomRoamHistory.next(state))
        assertFalse(state.canTraverse)
    }

    @Test
    fun `limit drops the oldest entries and keeps the cursor on the newest`() {
        var state = RandomRoamHistoryState()
        (1..12).forEach { state = RandomRoamHistory.push(state, stop(it), limit = 10) }

        assertEquals((3..12).toList(), state.entries.map { it.chapterIndex })
        assertEquals(9, state.cursor)
        assertEquals(12, state.current?.chapterIndex)
    }

    @Test
    fun `limit is clamped to the supported range`() {
        assertEquals(RandomRoamHistory.MIN_LIMIT, RandomRoamHistory.clampLimit(1))
        assertEquals(RandomRoamHistory.MAX_LIMIT, RandomRoamHistory.clampLimit(100_000))
        assertEquals(100, RandomRoamHistory.clampLimit(100))
    }

    @Test
    fun `moveCursor ignores out of range indexes`() {
        var state = RandomRoamHistoryState()
        (1..2).forEach { state = RandomRoamHistory.push(state, stop(it), limit = 100) }

        assertEquals(1, RandomRoamHistory.moveCursor(state, 99).cursor)
        assertEquals(1, RandomRoamHistory.moveCursor(state, -1).cursor)
        assertEquals(1, RandomRoamHistory.moveCursor(state, 1).cursor)
        assertEquals(0, RandomRoamHistory.moveCursor(state, 0).cursor)
    }

    @Test
    fun `clear empties the queue`() {
        var state = RandomRoamHistory.push(RandomRoamHistoryState(), stop(1), limit = 100)
        state = RandomRoamHistory.clear()

        assertTrue(state.entries.isEmpty())
        assertEquals(-1, state.cursor)
        assertNull(state.current)
        assertNull(state.previous)
        assertNull(state.next)
    }

    @Test
    fun `percent uses the chapter position of the whole book`() {
        assertEquals(1, stop(0).percent)
        assertEquals(50, stop(49).percent)
        assertEquals(100, stop(99).percent)
        assertEquals(0, stop(1).copy(chapterCount = 0).percent)
    }

    @Test
    fun `entry scope replaces stale scope when not handing off a roam stop`() {
        assertEquals(
            RandomRoamScope.Bookshelf,
            resolveEntryRoamScope(
                current = RandomRoamScope.LocalShelf,
                entry = RandomRoamScope.Bookshelf,
                handlingRoamHandoff = false,
            ),
        )
    }

    @Test
    fun `roam handoff keeps the scope of the target stop`() {
        assertEquals(
            RandomRoamScope.LocalShelf,
            resolveEntryRoamScope(
                current = RandomRoamScope.LocalShelf,
                entry = RandomRoamScope.Bookshelf,
                handlingRoamHandoff = true,
            ),
        )
    }
}
