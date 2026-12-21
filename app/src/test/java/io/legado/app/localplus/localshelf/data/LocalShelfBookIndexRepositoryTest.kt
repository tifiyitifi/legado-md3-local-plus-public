package io.legado.app.localplus.localshelf.data

import androidx.room.Room
import io.legado.app.localplus.localshelf.domain.LocalEntryKind
import io.legado.app.localplus.localshelf.domain.LocalSortKey
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [35])
class LocalShelfBookIndexRepositoryTest {

    private lateinit var db: LocalShelfDatabase
    private lateinit var dao: LocalShelfEntryDao
    private lateinit var repository: LocalShelfBookIndexRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            LocalShelfDatabase::class.java,
        ).allowMainThreadQueries().build()
        dao = db.entryDao()
        repository = LocalShelfBookIndexRepository(
            dao,
            LocalShelfAggregates(dao),
            LocalShelfIndexInvalidation(),
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun book(
        path: String,
        bookUrl: String,
        kind: LocalEntryKind = LocalEntryKind.BOOK,
        parentPath: String? = null,
        depth: Int = 1,
    ): LocalShelfEntry = LocalShelfEntry(
        sourceId = "s1",
        path = path,
        parentPath = parentPath,
        depth = depth,
        name = path.substringAfterLast('/'),
        sortKey = LocalSortKey.of(path.substringAfterLast('/'), isDir = false),
        kind = kind.name,
        format = "EPUB",
        size = 1,
        modifiedAt = 1,
        isPresent = true,
        lastSeenAt = 0,
        bookUrl = bookUrl,
        scanState = "done",
    )

    private fun dir(path: String, totalBookCount: Int = 1): LocalShelfEntry = LocalShelfEntry(
        sourceId = "s1",
        path = path,
        parentPath = null,
        depth = 1,
        name = path.substringAfterLast('/'),
        sortKey = LocalSortKey.of(path.substringAfterLast('/'), isDir = true),
        kind = LocalEntryKind.DIR.name,
        isPresent = true,
        scanState = "done",
        totalBookCount = totalBookCount,
        totalItemCount = totalBookCount,
    )

    @Test
    fun `isIndexedBook matches the materialized book url`() = runBlocking {
        dao.upsertAll(
            listOf(
                book("a.epub", "content://book/a"),
                book("archive.zip", "content://book/extracted", kind = LocalEntryKind.ARCHIVE),
                book("b.epub", "content://book/b"),
            )
        )

        assertTrue(repository.isIndexedBook("content://book/a"))
        assertTrue(repository.isIndexedBook("content://book/extracted"))
        assertFalse(repository.isIndexedBook("content://book/missing"))
        assertFalse(repository.isIndexedBook(""))
    }

    @Test
    fun `deleting original removes a single book row and refreshes its parent`() = runBlocking {
        dao.upsertAll(listOf(dir("shelf"), book("shelf/a.epub", "content://book/a", parentPath = "shelf", depth = 2)))

        repository.onBookRemoved(
            bookUrl = "content://book/a",
            deleteOriginal = true,
            sourceIsBookUrl = false,
        )

        assertNull(dao.findByPath("s1", "shelf/a.epub"))
        assertTrue(dao.findByBookUrl("content://book/a").isEmpty())
        val parent = dao.findByPath("s1", "shelf")
        assertNotNull(parent)
        assertEquals(0, parent!!.totalBookCount)
        assertEquals(0, parent.totalItemCount)
        assertTrue(parent.isPresent)
    }

    @Test
    fun `deleting original keeps an archive row and returns it to unopened`() = runBlocking {
        dao.upsertAll(
            listOf(
                book("archive.zip", "content://book/extracted", kind = LocalEntryKind.ARCHIVE),
            )
        )

        repository.onBookRemoved(
            bookUrl = "content://book/extracted",
            deleteOriginal = true,
            sourceIsBookUrl = false,
        )

        val row = dao.findByPath("s1", "archive.zip")
        assertNotNull(row)
        assertNull(row!!.bookUrl)
        assertTrue(row.isPresent)
    }

    @Test
    fun `deleting a manga archive removes its source index row`() = runBlocking {
        dao.upsertAll(
            listOf(
                book("manga.cbz", "content://book/manga.cbz", kind = LocalEntryKind.ARCHIVE),
            )
        )

        repository.onBookRemoved(
            bookUrl = "content://book/manga.cbz",
            deleteOriginal = true,
            sourceIsBookUrl = true,
        )

        assertNull(dao.findByPath("s1", "manga.cbz"))
    }

    @Test
    fun `deleting a manga directory removes its source index row`() = runBlocking {
        dao.upsertAll(
            listOf(
                dir("manga"),
                book("manga/chapter", "content://book/manga", kind = LocalEntryKind.MANGA_DIR),
            )
        )

        repository.onBookRemoved(
            bookUrl = "content://book/manga",
            deleteOriginal = true,
            sourceIsBookUrl = true,
        )

        assertNull(dao.findByPath("s1", "manga/chapter"))
    }

    @Test
    fun `removing from shelf clears book url but keeps the row`() = runBlocking {
        dao.upsertAll(listOf(book("a.epub", "content://book/a")))

        repository.onBookRemoved(
            bookUrl = "content://book/a",
            deleteOriginal = false,
            sourceIsBookUrl = false,
        )

        val row = dao.findByPath("s1", "a.epub")
        assertNotNull(row)
        assertNull(row!!.bookUrl)
    }

    @Test
    fun `removing an unknown book url is a no-op`() = runBlocking {
        dao.upsertAll(listOf(book("a.epub", "content://book/a")))

        repository.onBookRemoved(
            bookUrl = "content://book/missing",
            deleteOriginal = true,
            sourceIsBookUrl = false,
        )
        repository.onBookRemoved(
            bookUrl = "",
            deleteOriginal = true,
            sourceIsBookUrl = true,
        )

        assertEquals("content://book/a", dao.findByPath("s1", "a.epub")!!.bookUrl)
    }
}
