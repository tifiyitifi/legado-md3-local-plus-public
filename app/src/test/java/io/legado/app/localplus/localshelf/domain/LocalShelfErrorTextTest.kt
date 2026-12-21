package io.legado.app.localplus.localshelf.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class LocalShelfErrorTextTest {

    private val allCodes = listOf(
        LocalShelfErrorCode.SOURCE_UNREADABLE,
        LocalShelfErrorCode.DIR_UNREADABLE,
        LocalShelfErrorCode.DIR_FORBIDDEN,
        LocalShelfErrorCode.DIR_EMPTY_IGNORED,
        LocalShelfErrorCode.DIR_EMPTY_SUSPECT,
        LocalShelfErrorCode.SCAN_FAILED,
        LocalShelfErrorCode.PARTIAL_SCAN_FAILURE,
        LocalShelfErrorCode.ENTRY_MISSING,
        LocalShelfErrorCode.DIR_MISSING,
        LocalShelfErrorCode.NO_OPENABLE_BOOK,
        LocalShelfErrorCode.NO_BOOKS_DIR,
        LocalShelfErrorCode.ARCHIVE_NO_BOOKS,
        LocalShelfErrorCode.ARCHIVE_READ_FAILED,
        LocalShelfErrorCode.DELETE_FILE_FAILED,
        LocalShelfErrorCode.DIR_ENTRY_RELINK,
        LocalShelfErrorCode.RELINK_OUTSIDE_SOURCE,
        LocalShelfErrorCode.RELINK_TARGET_MISSING,
        LocalShelfErrorCode.RELINK_PICK_FILE,
        LocalShelfErrorCode.RELINK_PICK_MANGA_DIR,
        LocalShelfErrorCode.RELINK_TARGET_OCCUPIED,
        LocalShelfErrorCode.RELINK_TARGET_CONFLICT,
    )

    @Test
    fun everyDeclaredCodeHasALocalizedMessage() {
        allCodes.forEach { code ->
            assertNotNull("No string resource mapped for $code", LocalShelfErrorText.resourceOf(code))
        }
    }

    @Test
    fun unknownValuesFallBackToNull() {
        assertNull(LocalShelfErrorText.resourceOf(null as String?))
        assertNull(LocalShelfErrorText.resourceOf(""))
        assertNull(LocalShelfErrorText.resourceOf("SOME_UPSTREAM_MESSAGE"))
    }

    @Test
    fun aFailureCarriesItsCodeAndMapsToText() {
        val failure = LocalShelfFailure(LocalShelfErrorCode.DIR_UNREADABLE)
        assertEquals(LocalShelfErrorCode.DIR_UNREADABLE, failure.code)
        assertNotNull(LocalShelfErrorText.resourceOf(failure))
    }

    @Test
    fun rawUpstreamMessagesAreNotMistakenForCodes() {
        assertNull(LocalShelfErrorText.resourceOf(IllegalStateException("disk read error")))
    }
}
