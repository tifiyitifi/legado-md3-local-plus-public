package io.legado.app.ui.book.read

import io.legado.app.constant.BookType
import io.legado.app.data.entities.Book
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadMenuActionDefsTest {

    @Test
    fun `random roam stays available for every book type`() {
        listOf(
            Book(type = BookType.text),
            Book(type = BookType.local or BookType.text, originName = "a.txt"),
            Book(type = BookType.local or BookType.image, originName = "a.cbz"),
            Book(type = BookType.local or BookType.audio, originName = "a.mp3"),
            Book(type = BookType.local, originName = "a.pdf"),
            Book(type = BookType.video, originName = "a.mp4"),
        ).forEach { book ->
            assertTrue(
                "random_roam 是面板入口，非文本类书籍也要能打开书架随机：$book",
                isReadMenuActionApplicable("random_roam", stateFor(book)),
            )
        }
    }

    @Test
    fun `in-book random is only available for text books`() {
        assertTrue(stateFor(Book(type = BookType.text)).book.supportsRandomInBook())
        assertTrue(
            stateFor(Book(type = BookType.local or BookType.text, originName = "a.txt"))
                .book.supportsRandomInBook()
        )
        assertFalse(
            stateFor(Book(type = BookType.local or BookType.image, originName = "a.cbz"))
                .book.supportsRandomInBook()
        )
        assertFalse(
            stateFor(Book(type = BookType.local or BookType.audio, originName = "a.mp3"))
                .book.supportsRandomInBook()
        )
        assertFalse(
            stateFor(Book(type = BookType.local, originName = "a.pdf")).book.supportsRandomInBook()
        )
        assertFalse(
            stateFor(Book(type = BookType.video, originName = "a.mp4")).book.supportsRandomInBook()
        )
    }

    private fun stateFor(book: Book) = ReadBookUiState(book = book)
}
