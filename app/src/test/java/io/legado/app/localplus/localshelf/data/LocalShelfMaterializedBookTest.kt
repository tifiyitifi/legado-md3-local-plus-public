package io.legado.app.localplus.localshelf.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalShelfMaterializedBookTest {

    @Test
    fun reusesOnlyWhenBookExistsAndFileIsResolvable() {
        assertTrue(
            shouldReuseMaterializedBook(
                bookUrl = "content://source/book.txt",
                bookExists = true,
                fileResolvable = true,
            ),
        )
    }

    @Test
    fun importsWhenTheBookRowIsGone() {
        assertFalse(
            shouldReuseMaterializedBook(
                bookUrl = "content://source/book.txt",
                bookExists = false,
                fileResolvable = true,
            ),
        )
    }

    @Test
    fun importsWhenTheSourceFileIsGone() {
        assertFalse(
            shouldReuseMaterializedBook(
                bookUrl = "content://source/book.txt",
                bookExists = true,
                fileResolvable = false,
            ),
        )
    }

    @Test
    fun importsWhenTheEntryHasNoMaterializedUrl() {
        assertFalse(
            shouldReuseMaterializedBook(
                bookUrl = null,
                bookExists = false,
                fileResolvable = true,
            ),
        )
        assertFalse(
            shouldReuseMaterializedBook(
                bookUrl = "",
                bookExists = true,
                fileResolvable = true,
            ),
        )
    }
}
