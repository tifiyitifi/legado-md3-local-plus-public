package io.legado.app.help.book

import io.legado.app.constant.BookType
import io.legado.app.data.entities.Book
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalLocationHintsTest {

    private fun book(
        url: String,
        name: String = "三体",
        author: String = "",
        origin: String = BookType.localTag,
        type: Int = BookType.local or BookType.text,
    ) = Book(
        bookUrl = url,
        name = name,
        author = author,
        origin = origin,
        type = type,
    )

    @Test
    fun `same name in different folders gets a folder hint`() {
        val hints = listOf(
            book("/books/科幻/三体.txt"),
            book("/books/历史/三体.txt"),
        ).localLocationHints()

        assertEquals("科幻", hints["/books/科幻/三体.txt"])
        assertEquals("历史", hints["/books/历史/三体.txt"])
    }

    @Test
    fun `unique names produce no hint`() {
        val hints = listOf(
            book("/books/a/三体.txt", name = "三体"),
            book("/books/b/球状闪电.txt", name = "球状闪电"),
        ).localLocationHints()

        assertTrue(hints.isEmpty())
    }

    @Test
    fun `webdav books are excluded from local hints`() {
        val hints = listOf(
            book("/books/a/三体.txt"),
            book(
                "https://dav.example.com/books/b/三体.txt",
                origin = "${BookType.webDavTag}https://dav.example.com",
            ),
        ).localLocationHints()

        assertTrue(hints.isEmpty())
    }

    @Test
    fun `same folder falls back to the archive name`() {
        val hints = listOf(
            book("/app/books/三体.txt", origin = "${BookType.localTag}::合集A.rar"),
            book("/app/books/三体.epub", origin = "${BookType.localTag}::合集B.rar"),
        ).localLocationHints()

        assertEquals("合集A.rar", hints["/app/books/三体.txt"])
        assertEquals("合集B.rar", hints["/app/books/三体.epub"])
    }

    @Test
    fun `always mode shows a hint for a single local book`() {
        val hints = listOf(
            book("/books/科幻/三体.txt"),
        ).localLocationHints(BookLocation.LocationHintMode.Always)

        assertEquals("科幻", hints["/books/科幻/三体.txt"])
    }

    @Test
    fun `off mode hides every hint`() {
        val hints = listOf(
            book("/books/科幻/三体.txt"),
            book("/books/历史/三体.txt"),
        ).localLocationHints(BookLocation.LocationHintMode.Off)

        assertTrue(hints.isEmpty())
    }
}
