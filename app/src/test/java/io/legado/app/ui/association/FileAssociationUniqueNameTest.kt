package io.legado.app.ui.association

import org.junit.Assert.assertEquals
import org.junit.Test

class FileAssociationUniqueNameTest {

    @Test
    fun `keeps the original name when there is no conflict`() {
        assertEquals("book.txt", uniqueFileName("book.txt") { false })
    }

    @Test
    fun `appends a sequence before the extension`() {
        val taken = mutableSetOf("book.txt", "book (1).txt")
        assertEquals(
            "book (2).txt",
            uniqueFileName("book.txt") { it in taken },
        )
    }

    @Test
    fun `files without an extension still get a sequence`() {
        val taken = mutableSetOf("book")
        assertEquals("book (1)", uniqueFileName("book") { it in taken })
    }

    @Test
    fun `a leading dot is treated as a hidden name not an extension`() {
        val taken = mutableSetOf(".book")
        assertEquals(".book (1)", uniqueFileName(".book") { it in taken })
    }
}
