package io.legado.app.localplus.localshelf

import io.legado.app.data.entities.Book
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class LocalShelfOpenStateTest {

    private val book = Book(bookUrl = "content://source/book.txt", name = "book")

    @Test
    fun pendingOpenSurvivesWithoutACollector() {
        val state = LocalShelfUiState().withPendingOpenBook(book, count = 2)

        assertEquals(book, state.pendingOpenBook?.book)
        assertEquals(2, state.pendingOpenBook?.count)
    }

    @Test
    fun acknowledgeClearsThePendingBook() {
        val state = LocalShelfUiState().withPendingOpenBook(book, count = 1)

        val acknowledged = state.acknowledgeOpenBook()

        assertNull(acknowledged.pendingOpenBook)
    }

    @Test
    fun acknowledgingNothingKeepsTheSameInstance() {
        val state = LocalShelfUiState()

        assertSame(state, state.acknowledgeOpenBook())
    }

    @Test
    fun repeatedOpenReplacesThePendingTarget() {
        val other = Book(bookUrl = "content://source/other.txt", name = "other")

        val state = LocalShelfUiState()
            .withPendingOpenBook(book, count = 1)
            .withPendingOpenBook(other, count = 3)

        assertEquals(other, state.pendingOpenBook?.book)
        assertEquals(3, state.pendingOpenBook?.count)
    }
}
