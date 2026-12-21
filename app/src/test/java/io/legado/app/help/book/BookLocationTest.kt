package io.legado.app.help.book

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BookLocationTest {

    private fun file(url: String, title: String = "同名书", author: String = "") =
        BookLocation.Candidate(key = url, title = title, author = author, bookUrl = url)

    @Test
    fun `single candidate never produces a hint`() {
        assertTrue(BookLocation.hints(listOf(file("/books/科幻/三体.txt"))).isEmpty())
    }

    @Test
    fun `different titles never produce a hint`() {
        val hints = BookLocation.hints(
            listOf(
                file("/books/a/三体.txt", title = "三体"),
                file("/books/b/球状闪电.txt", title = "球状闪电"),
            ),
        )
        assertTrue(hints.isEmpty())
    }

    @Test
    fun `same name in different folders uses the closest distinguishing folder`() {
        val hints = BookLocation.hints(
            listOf(
                file("/books/科幻/三体.txt"),
                file("/books/历史/三体.txt"),
            ),
        )
        assertEquals("科幻", hints["/books/科幻/三体.txt"])
        assertEquals("历史", hints["/books/历史/三体.txt"])
    }

    @Test
    fun `identical last segment extends one level up`() {
        val hints = BookLocation.hints(
            listOf(
                file("/books/甲/科幻/三体.txt"),
                file("/books/乙/科幻/三体.txt"),
            ),
        )
        assertEquals("甲/科幻", hints["/books/甲/科幻/三体.txt"])
        assertEquals("乙/科幻", hints["/books/乙/科幻/三体.txt"])
    }

    @Test
    fun `paths that only differ deep down still resolve`() {
        val hints = BookLocation.hints(
            listOf(
                file("/storage/emulated/0/Books/小说/作者甲/第1卷/三体.txt"),
                file("/storage/emulated/0/Books/小说/作者乙/第1卷/三体.txt"),
            ),
        )
        assertEquals("作者甲/第1卷", hints["/storage/emulated/0/Books/小说/作者甲/第1卷/三体.txt"])
        assertEquals("作者乙/第1卷", hints["/storage/emulated/0/Books/小说/作者乙/第1卷/三体.txt"])
    }

    @Test
    fun `same folder cannot be distinguished by path`() {
        val hints = BookLocation.hints(
            listOf(
                file("/books/三体.txt"),
                file("/books/三体.txt"),
            ),
        )
        assertTrue(hints.isEmpty())
    }

    @Test
    fun `same folder falls back to caller provided label`() {
        val hints = BookLocation.hints(
            listOf(
                file("/books/三体.txt", title = "三体").copy(key = "a", fallback = "合集A.rar"),
                file("/books/三体.txt", title = "三体").copy(key = "b", fallback = "合集B.rar"),
            ),
        )
        assertEquals("合集A.rar", hints["a"])
        assertEquals("合集B.rar", hints["b"])
    }

    @Test
    fun `different authors are not treated as a conflict`() {
        val hints = BookLocation.hints(
            listOf(
                file("/books/a/三体.txt", author = "刘慈欣"),
                file("/books/b/三体.txt", author = "另有其人"),
            ),
        )
        assertTrue(hints.isEmpty())
    }

    @Test
    fun `blank author does not split the bucket`() {
        val hints = BookLocation.hints(
            listOf(
                file("/books/a/三体.txt", author = "刘慈欣"),
                file("/books/b/三体.txt", author = ""),
            ),
        )
        assertEquals("a", hints["/books/a/三体.txt"])
        assertEquals("b", hints["/books/b/三体.txt"])
    }

    @Test
    fun `full width titles are normalized before grouping`() {
        val hints = BookLocation.hints(
            listOf(
                file("/books/a/三体１.txt", title = "三体１"),
                file("/books/b/三体1.txt", title = "三体1"),
            ),
        )
        assertEquals(2, hints.size)
    }

    @Test
    fun `missing location is reported through the fallback label`() {
        val hints = BookLocation.hints(
            listOf(
                file("/books/a/三体.txt", title = "三体")
                    .copy(key = "path", fallback = "来源甲"),
                BookLocation.Candidate(
                    key = "opaque",
                    title = "三体",
                    bookUrl = "",
                    fallback = "下载",
                ),
            ),
        )
        assertEquals("来源甲", hints["path"])
        assertEquals("下载", hints["opaque"])
    }

    @Test
    fun `a partially unknown location does not produce a one sided hint`() {
        val hints = BookLocation.hints(
            listOf(
                file("/books/a/三体.txt", title = "三体"),
                BookLocation.Candidate(key = "opaque", title = "三体", bookUrl = ""),
            ),
        )
        assertTrue(hints.isEmpty())
    }

    @Test
    fun `document id becomes readable segments`() {
        assertEquals(
            listOf("Books", "科幻", "三体.txt"),
            BookLocation.documentSegments("primary:Books/科幻/三体.txt"),
        )
        assertEquals(
            listOf("Books", "三体.txt"),
            BookLocation.documentSegments("Books/三体.txt"),
        )
    }

    @Test
    fun `opaque document ids are not turned into fake paths`() {
        assertTrue(BookLocation.documentSegments("msf:100").isEmpty())
        assertTrue(BookLocation.documentSegments("primary:三体.txt").isEmpty())
        assertTrue(BookLocation.documentSegments("").isEmpty())
    }

    @Test
    fun `windows separators are normalized`() {
        assertEquals(
            listOf("books", "科幻", "三体.txt"),
            BookLocation.segments("books\\科幻\\三体.txt"),
        )
        assertEquals("books/科幻/三体.txt", BookLocation.identity("books\\科幻\\三体.txt"))
    }

    @Test
    fun `file uri segments skip the scheme`() {
        assertEquals(
            listOf("sdcard", "Books", "三体.txt"),
            BookLocation.segments("file:///sdcard/Books/三体.txt"),
        )
    }

    @Test
    fun `blank url has no identity`() {
        assertNull(BookLocation.identity(""))
        assertTrue(BookLocation.segments("").isEmpty())
    }

    @Test
    fun `display path keeps the file name`() {
        assertEquals("/books/科幻/三体.txt", "/" + BookLocation.displayPath("/books/科幻/三体.txt"))
    }

    @Test
    fun `always mode gives a single book its parent folder`() {
        val hints = BookLocation.hints(
            listOf(file("/books/科幻/三体.txt")),
            BookLocation.LocationHintMode.Always,
        )
        assertEquals("科幻", hints["/books/科幻/三体.txt"])
    }

    @Test
    fun `storage roots never become the hint`() {
        val hints = BookLocation.hints(
            listOf(
                file("/storage/emulated/0/三体.txt", title = "三体"),
                file("/storage/emulated/0/球状闪电.txt", title = "球状闪电"),
            ),
            BookLocation.LocationHintMode.Always,
        )
        assertTrue(hints.isEmpty())
    }

    @Test
    fun `storage root is folded before choosing the folder`() {
        val hints = BookLocation.hints(
            listOf(file("/storage/emulated/0/Books/科幻/三体.txt")),
            BookLocation.LocationHintMode.Always,
        )
        assertEquals("科幻", hints["/storage/emulated/0/Books/科幻/三体.txt"])
    }

    @Test
    fun `always mode keeps the same folder for indistinguishable duplicates`() {
        val hints = BookLocation.hints(
            listOf(
                file("/books/科幻/三体.txt").copy(key = "a"),
                file("/books/科幻/三体.txt").copy(key = "b"),
            ),
            BookLocation.LocationHintMode.Always,
        )
        assertEquals("科幻", hints["a"])
        assertEquals("科幻", hints["b"])
    }

    @Test
    fun `always mode deepens only when names collide`() {
        val hints = BookLocation.hints(
            listOf(
                file("/books/甲/科幻/三体.txt", title = "三体"),
                file("/books/乙/科幻/三体.txt", title = "三体"),
                file("/books/丙/球状闪电.txt", title = "球状闪电"),
            ),
            BookLocation.LocationHintMode.Always,
        )
        assertEquals("甲/科幻", hints["/books/甲/科幻/三体.txt"])
        assertEquals("乙/科幻", hints["/books/乙/科幻/三体.txt"])
        assertEquals("丙", hints["/books/丙/球状闪电.txt"])
    }

    @Test
    fun `archive label wins over the shared app folder`() {
        val hints = BookLocation.hints(
            listOf(
                file("/app/books/三体.txt").copy(key = "a", locationLabel = "合集A.rar"),
                file("/app/books/球状闪电.txt").copy(key = "b", locationLabel = "合集B.rar"),
            ),
            BookLocation.LocationHintMode.Always,
        )
        assertEquals("合集A.rar", hints["a"])
        assertEquals("合集B.rar", hints["b"])
    }

    @Test
    fun `same folder prefers the archive label over an identical path`() {
        val hints = BookLocation.hints(
            listOf(
                file("/app/books/三体.txt").copy(key = "a", locationLabel = "合集A.rar"),
                file("/app/books/三体.txt").copy(key = "b", locationLabel = "合集B.rar"),
            ),
            BookLocation.LocationHintMode.Always,
        )
        assertEquals("合集A.rar", hints["a"])
        assertEquals("合集B.rar", hints["b"])
    }

    @Test
    fun `off mode produces nothing`() {
        val hints = BookLocation.hints(
            listOf(file("/books/科幻/三体.txt")),
            BookLocation.LocationHintMode.Off,
        )
        assertTrue(hints.isEmpty())
    }

    @Test
    fun `hint details mark real distinctions only`() {
        val details = BookLocation.hintsDetailed(
            listOf(
                file("/books/甲/三体.txt").copy(key = "a"),
                file("/books/乙/三体.txt").copy(key = "b"),
                file("/books/丙/球状闪电.txt").copy(key = "c", title = "球状闪电"),
            ),
            BookLocation.LocationHintMode.Always,
        )
        assertTrue(details.getValue("a").distinguishes)
        assertTrue(details.getValue("b").distinguishes)
        assertFalse(details.getValue("c").distinguishes)
    }
}
