package io.legado.app.localplus.localshelf.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalShelfPathHintsTest {

    @Test
    fun `root mode keeps the baseline hint`() {
        assertTrue(
            LocalShelfPathHints.shouldShow(
                inPathMode = false,
                relativePath = "",
                distinguishes = false,
            )
        )
    }

    @Test
    fun `direct child hides a non distinguishing baseline`() {
        assertFalse(
            LocalShelfPathHints.shouldShow(
                inPathMode = true,
                relativePath = "book.txt",
                distinguishes = false,
            )
        )
    }

    @Test
    fun `nested child keeps the parent folder hint`() {
        assertTrue(
            LocalShelfPathHints.shouldShow(
                inPathMode = true,
                relativePath = "scifi/book.txt",
                distinguishes = false,
            )
        )
    }

    @Test
    fun `conflict hint is always shown`() {
        assertTrue(
            LocalShelfPathHints.shouldShow(
                inPathMode = true,
                relativePath = "book.txt",
                distinguishes = true,
            )
        )
    }

    @Test
    fun `path outside the current directory keeps its hint`() {
        assertTrue(
            LocalShelfPathHints.shouldShow(
                inPathMode = true,
                relativePath = "other/dir/book.txt",
                distinguishes = false,
            )
        )
    }
}
