package io.legado.app.ui.book.read

import io.legado.app.feature.reader.core.navigation.ReaderChapterPagePosition
import io.legado.app.feature.reader.core.navigation.ReaderChapterPaginationSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReadSeekPageFallbackTest {

    @Test
    fun `matching compose position wins over snapshot and controller count`() {
        val page = resolveChapterPageInfo(
            currentChapterIndex = 5,
            composePagePosition = ReaderChapterPagePosition(5, pageIndex = 3, pageCount = 12),
            snapshot = snapshot(chapter = 5, pages = 10),
            snapshotChapterPosition = 0,
            directPageCount = 8,
        )

        assertEquals(ChapterPageInfo(5, 3, 12), page)
    }

    @Test
    fun `stale compose position falls through to the current snapshot`() {
        val page = resolveChapterPageInfo(
            currentChapterIndex = 5,
            composePagePosition = ReaderChapterPagePosition(4, pageIndex = 9, pageCount = 20),
            snapshot = snapshot(chapter = 5, pages = 10),
            snapshotChapterPosition = 25,
            directPageCount = 8,
        )

        assertEquals(5, page!!.chapterIndex)
        assertEquals(2, page.pageIndex)
        assertEquals(10, page.pageCount)
    }

    @Test
    fun `missing snapshot falls back to the controller page count`() {
        val page = resolveChapterPageInfo(
            currentChapterIndex = 5,
            composePagePosition = null,
            snapshot = null,
            snapshotChapterPosition = 0,
            directPageCount = 17,
        )

        assertEquals(ChapterPageInfo(5, 0, 17), page)
    }

    @Test
    fun `unknown page info stays empty instead of showing zero`() {
        assertNull(
            resolveChapterPageInfo(
                currentChapterIndex = 5,
                composePagePosition = null,
                snapshot = null,
                snapshotChapterPosition = 0,
                directPageCount = 0,
            ),
        )
    }

    private fun snapshot(chapter: Int, pages: Int) = ReaderChapterPaginationSnapshot(
        chapterIndex = chapter,
        pageStarts = List(pages) { it * 10 },
        contentEnd = pages * 10,
        generation = 1L,
    )
}
