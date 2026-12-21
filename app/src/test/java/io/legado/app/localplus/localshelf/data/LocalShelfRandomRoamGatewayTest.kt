package io.legado.app.localplus.localshelf.data

import io.legado.app.constant.BookType
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookChapter
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalShelfRandomRoamGatewayTest {

    @Test
    fun localBookWithoutPersistedChaptersNeedsBackfill() {
        assertTrue(shouldEnsureLocalChapters(localBook(), emptyList()))
    }

    @Test
    fun localBookWithPersistedChaptersDoesNotNeedBackfill() {
        assertFalse(shouldEnsureLocalChapters(localBook(), listOf(BookChapter())))
    }

    @Test
    fun onlineBookWithoutPersistedChaptersIsNotParsed() {
        assertFalse(
            shouldEnsureLocalChapters(
                Book(bookUrl = "https://example.com/book", type = BookType.text),
                emptyList(),
            ),
        )
    }

    private fun localBook() = Book(
        bookUrl = "content://local/book.txt",
        type = BookType.local or BookType.text,
        origin = BookType.localTag,
    )
}
