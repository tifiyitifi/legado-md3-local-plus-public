package io.legado.app.ui.book.read

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadBookShelfActionsTest {

    @Test
    fun `deleting the book being read aloud stops it`() {
        assertTrue(
            shouldStopReadAloudForDeletedBook(
                isReadAloudRunning = true,
                ownsDeletedBook = true,
            ),
        )
    }

    @Test
    fun `deleting another book keeps read aloud running`() {
        assertFalse(
            shouldStopReadAloudForDeletedBook(
                isReadAloudRunning = true,
                ownsDeletedBook = false,
            ),
        )
    }

    @Test
    fun `stopped read aloud needs no further stop`() {
        assertFalse(
            shouldStopReadAloudForDeletedBook(
                isReadAloudRunning = false,
                ownsDeletedBook = true,
            ),
        )
    }
}
