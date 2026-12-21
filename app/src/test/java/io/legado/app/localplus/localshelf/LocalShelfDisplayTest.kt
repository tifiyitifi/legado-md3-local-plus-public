package io.legado.app.localplus.localshelf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar

class LocalShelfDisplayTest {

    @Test
    fun `short text is left untouched`() {
        assertEquals("书架/小说", LocalShelfDisplay.middleEllipsis("书架/小说", 18))
    }

    @Test
    fun `long path keeps both ends and drops the middle`() {
        val path = "书架/小说/武侠/金庸/射雕英雄传/第一部"

        val shortened = LocalShelfDisplay.middleEllipsis(path, 12)

        assertEquals(12, shortened.length)
        assert(shortened.startsWith("书架/")) { shortened }
        assert(shortened.endsWith("传/第一部")) { shortened }
        assert(shortened.contains("…")) { shortened }
    }

    @Test
    fun `tail keeps more characters than the head`() {
        val path = "abcdefghijklmnopqrstuvwxyz"

        val shortened = LocalShelfDisplay.middleEllipsis(path, 11)

        val head = shortened.substringBefore("…")
        val tail = shortened.substringAfter("…")
        assertEquals(11, shortened.length)
        assert(tail.length > head.length) { "head=$head tail=$tail" }
    }

    @Test
    fun `tiny budgets do not loop or throw`() {
        assertEquals("abc", LocalShelfDisplay.middleEllipsis("abc", 0))
        assertEquals("a…e", LocalShelfDisplay.middleEllipsis("abcde", 3))
    }

    @Test
    fun `default date format is year month day`() {
        val calendar = Calendar.getInstance().apply {
            clear()
            set(2018, Calendar.MAY, 3, 12, 0, 0)
        }

        assertEquals("2018-05-03", LocalShelfDisplay.formatDate(calendar.timeInMillis))
        assertNull(LocalShelfDisplay.formatDate(0))
    }

    @Test
    fun `custom date pattern is honored`() {
        val calendar = Calendar.getInstance().apply {
            clear()
            set(2018, Calendar.MAY, 3, 12, 0, 0)
        }

        assertEquals("2018-05", LocalShelfDisplay.formatDate(calendar.timeInMillis, "yyyy-MM"))
        assertEquals("05-03", LocalShelfDisplay.formatDate(calendar.timeInMillis, "MM-dd"))
    }

    @Test
    fun `invalid pattern falls back to the default`() {
        val calendar = Calendar.getInstance().apply {
            clear()
            set(2018, Calendar.MAY, 3, 12, 0, 0)
        }

        assertEquals("2018-05-03", LocalShelfDisplay.formatDate(calendar.timeInMillis, "not a pattern"))
    }
}
