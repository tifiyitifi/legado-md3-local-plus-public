package io.legado.app.localplus.localshelf.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalMangaDirDetectorTest {

    private fun manga(
        images: Int = 2,
        books: Int = 0,
        archives: Int = 0,
        subdirs: Int = 0,
        parentKind: LocalEntryKind? = null,
        parentContainer: Boolean = false,
        hasBook: Boolean = false,
    ) = LocalMangaDirDetector.isMangaDirectory(
        directImages = images,
        directBookFiles = books,
        directArchiveFiles = archives,
        directSubdirs = subdirs,
        parentKind = parentKind,
        parentIsChapterContainer = parentContainer,
        alreadyHasBook = hasBook,
    )

    @Test
    fun flatImageFolderIsManga() {
        assertTrue(manga())
        assertTrue(manga(parentKind = LocalEntryKind.DIR))
    }

    @Test
    fun foldersWithBooksOrArchivesAreNotManga() {
        assertFalse(manga(books = 1))
        assertFalse(manga(archives = 1))
        assertFalse(manga(images = 0))
    }

    @Test
    fun chapterFoldersAndNestedMangaAreNotManga() {
        assertFalse(manga(parentContainer = true))
        assertFalse(manga(parentKind = LocalEntryKind.MANGA_DIR))
        assertFalse(manga(subdirs = 1))
    }

    @Test
    fun anAlreadyOpenedFileIsNotReclassified() {
        assertFalse(manga(hasBook = true))
    }

    @Test
    fun aDirectoryWithOnlySubdirectoriesIsAChapterContainer() {
        assertTrue(LocalMangaDirDetector.isChapterContainer(0, 0, 0, 2))
        assertFalse(LocalMangaDirDetector.isChapterContainer(1, 0, 0, 2))
        assertFalse(LocalMangaDirDetector.isChapterContainer(0, 1, 0, 2))
        assertFalse(LocalMangaDirDetector.isChapterContainer(0, 0, 0, 0))
    }
}
