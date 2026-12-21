package io.legado.app.localplus.localshelf.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class LocalArchiveEntriesTest {

    @Test
    fun keepsOnlyBookFilesIncludingNestedPaths() {
        val names = listOf(
            "cover.jpg",
            "三体.txt",
            "卷一/01.epub",
            "notes.md",
            "卷二/02.PDF",
            "thumb.png",
        )
        assertEquals(
            listOf("notes.md", "三体.txt", "卷一/01.epub", "卷二/02.PDF"),
            LocalArchiveEntries.bookNames(names),
        )
    }

    @Test
    fun dropsDuplicatesAndKeepsStableOrder() {
        val names = listOf("b.epub", "a.txt", "b.epub", "C.EPUB")
        assertEquals(
            listOf("a.txt", "b.epub", "C.EPUB"),
            LocalArchiveEntries.bookNames(names),
        )
    }

    @Test
    fun emptyArchiveHasNoCandidates() {
        assertEquals(emptyList<String>(), LocalArchiveEntries.bookNames(listOf("1.jpg", "2.png")))
    }
}
