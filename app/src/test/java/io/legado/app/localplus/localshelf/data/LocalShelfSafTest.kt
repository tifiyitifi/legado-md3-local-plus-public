package io.legado.app.localplus.localshelf.data

import org.junit.Assert.assertEquals
import org.junit.Test

class LocalShelfSafTest {

    @Test
    fun `tree document id becomes a readable path`() {
        assertEquals("Books", LocalShelfSaf.displayDocId("primary:Books"))
        assertEquals("Books/Novels", LocalShelfSaf.displayDocId("primary:Books/Novels"))
    }

    @Test
    fun `document id without provider prefix is kept`() {
        assertEquals("Books/Novels", LocalShelfSaf.displayDocId("Books/Novels"))
        assertEquals("", LocalShelfSaf.displayDocId(""))
    }

    @Test
    fun `readable path joins root and relative folder`() {
        assertEquals(
            "内部存储/Books/novels/a",
            LocalShelfSaf.readablePath("内部存储/Books", "novels/a"),
        )
        assertEquals(
            "内部存储/Books",
            LocalShelfSaf.readablePath("内部存储/Books/", ""),
        )
        assertEquals(
            "novels/a",
            LocalShelfSaf.readablePath("", "/novels/a/"),
        )
    }
}
