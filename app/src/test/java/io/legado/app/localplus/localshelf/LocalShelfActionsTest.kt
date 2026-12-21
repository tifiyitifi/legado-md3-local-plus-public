package io.legado.app.localplus.localshelf

import io.legado.app.localplus.localshelf.domain.LocalEntryKind
import io.legado.app.localplus.localshelf.domain.LocalShelfActions
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalShelfActionsTest {

    @Test
    fun `open with is only for files`() {
        assertTrue(LocalShelfActions.canOpenWith(LocalEntryKind.BOOK))
        assertTrue(LocalShelfActions.canOpenWith(LocalEntryKind.ARCHIVE))
        assertFalse(LocalShelfActions.canOpenWith(LocalEntryKind.DIR))
        assertFalse(LocalShelfActions.canOpenWith(LocalEntryKind.SOURCE))
        assertFalse(LocalShelfActions.canOpenWith(LocalEntryKind.MANGA_DIR))
    }

    @Test
    fun `permanent delete is only for single book files`() {
        assertTrue(LocalShelfActions.canDeleteFile(LocalEntryKind.BOOK))
        assertFalse(LocalShelfActions.canDeleteFile(LocalEntryKind.ARCHIVE))
        assertFalse(LocalShelfActions.canDeleteFile(LocalEntryKind.MANGA_DIR))
        assertFalse(LocalShelfActions.canDeleteFile(LocalEntryKind.DIR))
    }

    @Test
    fun addToShelfOnlyForUnopenedBookLikeEntries() {
        assertTrue(LocalShelfActions.canAddToShelf(LocalEntryKind.BOOK, hasBook = false))
        assertTrue(LocalShelfActions.canAddToShelf(LocalEntryKind.ARCHIVE, hasBook = false))
        assertTrue(LocalShelfActions.canAddToShelf(LocalEntryKind.MANGA_DIR, hasBook = false))
        assertFalse(LocalShelfActions.canAddToShelf(LocalEntryKind.BOOK, hasBook = true))
        assertFalse(LocalShelfActions.canAddToShelf(LocalEntryKind.ARCHIVE, hasBook = true))
        assertFalse(LocalShelfActions.canAddToShelf(LocalEntryKind.MANGA_DIR, hasBook = true))
        assertFalse(LocalShelfActions.canAddToShelf(LocalEntryKind.DIR, hasBook = false))
        assertFalse(LocalShelfActions.canAddToShelf(LocalEntryKind.SOURCE, hasBook = false))
    }
}
