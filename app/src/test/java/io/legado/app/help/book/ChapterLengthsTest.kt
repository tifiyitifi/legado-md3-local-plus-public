package io.legado.app.help.book

import io.legado.app.data.entities.BookChapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChapterLengthsTest {

    @Test
    fun `parses plain thousands and chinese multipliers`() {
        assertEquals(1200, "1,200".parseContentLength())
        assertEquals(12_000, "1.2万".parseContentLength())
        assertEquals(3_500, "3.5千".parseContentLength())
        assertEquals(900, "9百".parseContentLength())
    }

    @Test
    fun `ignores blank and non positive counts`() {
        assertNull("".parseContentLength())
        assertNull("   ".parseContentLength())
        assertNull("0".parseContentLength())
        assertNull("unknown".parseContentLength())
    }

    @Test
    fun `offset length requires both bounds and positive span`() {
        assertEquals(
            100L,
            BookChapter(start = 20L, end = 120L).offsetContentLength(),
        )
        assertNull(BookChapter(start = 20L).offsetContentLength())
        assertNull(BookChapter(start = 120L, end = 20L).offsetContentLength())
    }
}
