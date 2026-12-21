package io.legado.app.ui.book.read.pageestimate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WholeBookPageIndexTest {

    @Test
    fun `query uses cumulative page counts`() {
        val index = WholeBookPageIndex(3)
        index.initialize(intArrayOf(3, 5, 2))

        val state = requireNotNull(index.getState(chapterIndex = 1, localPageIndex = 2))

        assertEquals(6, state.currentPage)
        assertEquals(10, state.totalPages)
        assertEquals(3, state.chapterPage)
        assertEquals(5, state.chapterPageCount)
        assertTrue(state.estimated)
    }

    @Test
    fun `correction shifts current and following cumulative totals`() {
        val index = WholeBookPageIndex(3)
        index.initialize(intArrayOf(3, 5, 2))

        assertTrue(index.correct(chapterIndex = 1, realPageCount = 8))

        val corrected = requireNotNull(index.getState(chapterIndex = 1, localPageIndex = 0))
        val following = requireNotNull(index.getState(chapterIndex = 2, localPageIndex = 0))
        assertEquals(13, corrected.totalPages)
        assertEquals(8, corrected.chapterPageCount)
        assertEquals(12, following.currentPage)
        assertTrue(corrected.currentChapterExact)
        assertFalse(corrected.allPreviousChaptersExact)
    }

    @Test
    fun `estimated length update shifts suffix without marking chapter exact`() {
        val index = WholeBookPageIndex(3)
        index.initialize(intArrayOf(3, 5, 2))

        assertTrue(index.updateEstimatedPageCount(chapterIndex = 1, estimatedPageCount = 8))

        val updated = requireNotNull(index.getState(chapterIndex = 1, localPageIndex = 0))
        assertEquals(13, updated.totalPages)
        assertEquals(8, updated.chapterPageCount)
        assertFalse(updated.currentChapterExact)
        assertTrue(updated.estimated)
    }

    @Test
    fun `estimated length update cannot replace exact chapter`() {
        val index = WholeBookPageIndex(1)
        index.initialize(intArrayOf(3))
        index.correct(chapterIndex = 0, realPageCount = 5)

        assertFalse(index.updateEstimatedPageCount(chapterIndex = 0, estimatedPageCount = 8))
        assertEquals(5, index.getState(chapterIndex = 0, localPageIndex = 0)?.totalPages)
    }

    @Test
    fun `all exact chapters clear estimated flag`() {
        val index = WholeBookPageIndex(2)
        index.initialize(intArrayOf(2, 2))

        index.correct(1, 2)
        index.correct(0, 2)

        val state = requireNotNull(index.getState(1, 0))
        assertFalse(state.estimated)
        assertTrue(state.allPreviousChaptersExact)
    }

    @Test
    fun `invalidating changed exact chapter restores estimated suffix`() {
        val index = WholeBookPageIndex(2)
        index.initialize(intArrayOf(7, 3), exactChapters = setOf(0))

        assertTrue(index.invalidateExact(chapterIndex = 0, estimatedPageCount = 4))

        val state = requireNotNull(index.getState(0, 0))
        assertEquals(7, state.totalPages)
        assertEquals(4, state.chapterPageCount)
        assertFalse(state.currentChapterExact)
        assertTrue(state.estimated)
    }

    @Test
    fun `locate maps a whole book page back to chapter and local page`() {
        val index = WholeBookPageIndex(3)
        index.initialize(intArrayOf(3, 5, 2), exactChapters = setOf(1))

        // 第 0 章 3 页（0..2），第 1 章 5 页（3..7），第 2 章 2 页（8..9）
        assertLocation(index.locate(0), chapter = 0, localPage = 0, chapterPages = 3, exact = false)
        assertLocation(index.locate(2), chapter = 0, localPage = 2, chapterPages = 3, exact = false)
        assertLocation(index.locate(3), chapter = 1, localPage = 0, chapterPages = 5, exact = true)
        assertLocation(index.locate(7), chapter = 1, localPage = 4, chapterPages = 5, exact = true)
        assertLocation(index.locate(8), chapter = 2, localPage = 0, chapterPages = 2, exact = false)
        assertLocation(index.locate(9), chapter = 2, localPage = 1, chapterPages = 2, exact = false)
    }

    @Test
    fun `locate clamps out of range pages and reports fractions`() {
        val index = WholeBookPageIndex(2)
        index.initialize(intArrayOf(1, 4))

        assertLocation(index.locate(-5), chapter = 0, localPage = 0, chapterPages = 1, exact = false)
        val last = requireNotNull(index.locate(99))
        assertEquals(1, last.chapterIndex)
        assertEquals(3, last.localPageIndex)
        assertEquals(1f, last.pageFraction)

        assertTrue(requireNotNull(index.locate(0)).pageFraction == 0f)
    }

    @Test
    fun `locate returns null before the estimate is initialized`() {
        assertEquals(null, WholeBookPageIndex(3).locate(0))
    }

    @Test
    fun `interval is a single page when the target and its prefix are exact`() {
        val index = WholeBookPageIndex(3)
        index.initialize(intArrayOf(3, 5, 2), exactChapters = setOf(0, 1, 2))

        val interval = requireNotNull(index.locateInterval(4))

        assertFalse(interval.estimated)
        assertEquals(4, interval.firstPage)
        assertEquals(4, interval.lastPage)
        assertEquals(4, interval.randomPage(kotlin.random.Random(1)))
    }

    @Test
    fun `estimated chapter gets a bounded page interval inside that chapter`() {
        val index = WholeBookPageIndex(3)
        index.initialize(intArrayOf(3, 5, 2), exactChapters = setOf(1))

        val interval = requireNotNull(index.locateInterval(4))

        assertTrue(interval.estimated)
        // 第 1 章从整书页 3 开始，5 页；目标 local=1，±1 页后仍是 3..5。
        assertEquals(3, interval.firstPage)
        assertEquals(5, interval.lastPage)
        repeat(20) { seed ->
            assertTrue(interval.randomPage(kotlin.random.Random(seed)) in 3..5)
        }
    }

    @Test
    fun `exact chapter still randomizes when earlier chapters are estimated`() {
        val index = WholeBookPageIndex(3)
        index.initialize(intArrayOf(3, 5, 2), exactChapters = setOf(1))

        val interval = requireNotNull(index.locateInterval(3))

        assertTrue(interval.estimated)
        assertEquals(3, interval.firstPage)
        assertEquals(4, interval.lastPage)
    }

    @Test
    fun `interval never crosses chapter boundaries`() {
        val index = WholeBookPageIndex(3)
        index.initialize(intArrayOf(3, 5, 2))

        val first = requireNotNull(index.locateInterval(0))
        assertEquals(0, first.firstPage)
        assertTrue(first.lastPage <= 2)

        val last = requireNotNull(index.locateInterval(9))
        assertTrue(last.firstPage >= 8)
        assertEquals(9, last.lastPage)
    }

    @Test
    fun `out of range interval clamps to the last page`() {
        val index = WholeBookPageIndex(2)
        index.initialize(intArrayOf(1, 4))

        val interval = requireNotNull(index.locateInterval(99))

        assertEquals(4, interval.lastPage)
        assertTrue(interval.randomPage(kotlin.random.Random(2)) in 3..4)
    }

    private fun assertLocation(
        location: WholeBookPageLocation?,
        chapter: Int,
        localPage: Int,
        chapterPages: Int,
        exact: Boolean,
    ) {
        val resolved = requireNotNull(location)
        assertEquals(chapter, resolved.chapterIndex)
        assertEquals(localPage, resolved.localPageIndex)
        assertEquals(chapterPages, resolved.chapterPageCount)
        assertEquals(exact, resolved.chapterExact)
    }
}
