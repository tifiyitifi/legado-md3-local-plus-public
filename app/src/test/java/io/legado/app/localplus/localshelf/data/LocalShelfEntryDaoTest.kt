package io.legado.app.localplus.localshelf.data

import androidx.room.Room
import androidx.sqlite.db.SimpleSQLiteQuery
import io.legado.app.localplus.localshelf.domain.LocalEntryKind
import io.legado.app.localplus.localshelf.domain.LocalShelfMode
import io.legado.app.localplus.localshelf.domain.LocalShelfQuerySpec
import io.legado.app.localplus.localshelf.domain.LocalShelfSort
import io.legado.app.localplus.localshelf.domain.LocalShelfSqlBuilder
import io.legado.app.localplus.localshelf.domain.LocalSortKey
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class LocalShelfEntryDaoTest {

    private lateinit var db: LocalShelfDatabase
    private lateinit var dao: LocalShelfEntryDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            LocalShelfDatabase::class.java,
        ).allowMainThreadQueries().build()
        dao = db.entryDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun book(index: Int, present: Boolean = true): LocalShelfEntry {
        val name = "book-$index.epub"
        return LocalShelfEntry(
            sourceId = "s1",
            path = name,
            parentPath = null,
            depth = 1,
            name = name,
            sortKey = LocalSortKey.of(name, isDir = false),
            kind = LocalEntryKind.BOOK.name,
            format = "EPUB",
            size = index.toLong(),
            modifiedAt = index.toLong(),
            isPresent = present,
            lastSeenAt = 0,
            bookUrl = null,
            scanState = "done",
        )
    }

    private fun dir(path: String): LocalShelfEntry = LocalShelfEntry(
        sourceId = "s1",
        path = path,
        parentPath = null,
        depth = 1,
        name = path.substringAfterLast('/'),
        sortKey = LocalSortKey.of(path.substringAfterLast('/'), isDir = true),
        kind = LocalEntryKind.DIR.name,
        isPresent = true,
        scanState = "notScan",
    )

    private fun query(page: Int, pageSize: Int): List<LocalShelfEntry> = runBlocking {
        val spec = LocalShelfQuerySpec(
            mode = LocalShelfMode.BOOKS,
            sourceIds = listOf("s1"),
            page = page,
            pageSize = pageSize,
        )
        val sql = LocalShelfSqlBuilder.page(spec)
        dao.queryEntries(SimpleSQLiteQuery(sql.sql, sql.args.toTypedArray()))
    }

    private fun count(): Int = runBlocking {
        val spec = LocalShelfQuerySpec(
            mode = LocalShelfMode.BOOKS,
            sourceIds = listOf("s1"),
            page = 0,
            pageSize = 100,
        )
        val sql = LocalShelfSqlBuilder.count(spec)
        dao.queryCount(SimpleSQLiteQuery(sql.sql, sql.args.toTypedArray()))
    }

    private fun search(key: String): List<LocalShelfEntry> = runBlocking {
        val spec = LocalShelfQuerySpec(
            mode = LocalShelfMode.BOOKS,
            sourceIds = listOf("s1"),
            searchKey = key,
            page = 0,
            pageSize = 100,
        )
        val sql = LocalShelfSqlBuilder.page(spec)
        dao.queryEntries(SimpleSQLiteQuery(sql.sql, sql.args.toTypedArray()))
    }

    private fun searchCount(key: String): Int = runBlocking {
        val spec = LocalShelfQuerySpec(
            mode = LocalShelfMode.BOOKS,
            sourceIds = listOf("s1"),
            searchKey = key,
            page = 0,
            pageSize = 100,
        )
        val sql = LocalShelfSqlBuilder.count(spec)
        dao.queryCount(SimpleSQLiteQuery(sql.sql, sql.args.toTypedArray()))
    }

    private fun namedEntry(index: Int, name: String): LocalShelfEntry =
        book(index).copy(path = name, name = name)

    @Test
    fun pagesAreStableAndDistinct() = runBlocking {
        dao.upsertAll((0 until 250).map(::book))
        val first = query(page = 0, pageSize = 100)
        val second = query(page = 1, pageSize = 100)
        assertEquals(100, first.size)
        assertEquals(100, second.size)
        assertEquals(250, count())
        assertEquals(200, (first + second).map { it.id }.toSet().size)
    }

    @Test
    fun absentRowsAreHiddenByDefault() = runBlocking {
        dao.upsertAll((0 until 10).map { book(it, present = it != 3) })
        assertEquals(9, count())
        assertTrue(query(0, 100).none { it.name == "book-3.epub" })
    }

    @Test
    fun folderFirstAndNameOrder() = runBlocking {
        dao.upsertAll(listOf(book(2), book(10), dir("A Folder")))
        val rows = query(0, 100)
        assertEquals(LocalEntryKind.DIR.name, rows.first().kind)
        assertEquals("book-2.epub", rows[1].name)
        assertEquals("book-10.epub", rows[2].name)
    }

    @Test
    fun searchSplitsWhitespaceAndRequiresEveryToken() = runBlocking {
        dao.upsertAll(
            listOf(
                namedEntry(1, "我的XX系统.epub"),
                namedEntry(2, "我的系统.epub"),
                namedEntry(3, "系统我的.epub"),
                namedEntry(4, "其他.epub"),
            )
        )

        assertEquals(
            setOf("我的XX系统.epub", "我的系统.epub", "系统我的.epub"),
            search("我的 系统").map { it.name }.toSet(),
        )
        assertEquals(3, searchCount("我的 系统"))
        assertEquals(3, search("我的\u3000系统").size)
        assertTrue(search("我的 不存在").isEmpty())
    }

    @Test
    fun subtreeSoftDeleteKeepsTheDirectoryRow() = runBlocking {
        dao.upsertAll(
            listOf(
                dir("a"),
                book(1).copy(path = "a/1.epub", parentPath = "a", name = "1.epub"),
                book(2).copy(path = "a/2.epub", parentPath = "a", name = "2.epub"),
                book(3),
            )
        )
        dao.markSubtreeAbsent("s1", "a/%")
        val children = dao.listChildren("s1", "a")
        assertFalse(children[0].isPresent)
        assertFalse(children[1].isPresent)
        assertTrue(dao.findByPath("s1", "a")!!.isPresent)
        assertTrue(dao.findByPath("s1", "book-3.epub")!!.isPresent)
    }

    @Test
    fun absentRowBecomesPresentAgainOnUpsert() = runBlocking {
        val row = book(7, present = false)
        dao.upsertAll(listOf(row))
        assertEquals(0, count())
        dao.upsertAll(listOf(row.copy(isPresent = true)))
        assertEquals(1, count())
    }

    @Test
    fun aggregateChildrenIncludesSubtreeTotals() = runBlocking {
        val childDir = dir("a/b").copy(
            parentPath = "a",
            depth = 2,
            totalBookCount = 2,
            totalItemCount = 2,
            totalBytes = 30,
        )
        dao.upsertAll(
            listOf(
                dir("a"),
                childDir,
                book(1).copy(
                    path = "a/x.epub",
                    parentPath = "a",
                    name = "x.epub",
                    size = 5,
                ),
            )
        )
        val aggregate = dao.aggregateChildren("s1", "a")
        assertEquals(2L, aggregate.itemCount)
        assertEquals(1L, aggregate.bookCount)
        assertEquals(1L, aggregate.dirCount)
        assertEquals(3L, aggregate.totalBookCount)
        assertEquals(1L, aggregate.totalDirCount)
        assertEquals(4L, aggregate.totalItemCount)
        assertEquals(35L, aggregate.totalBytes)
    }

    @Test
    fun aggregateChildrenCountsMangaFoldersByTheirSubtreeBytes() = runBlocking {
        dao.upsertAll(
            listOf(
                dir("a"),
                dir("a/manga").copy(
                    parentPath = "a",
                    kind = LocalEntryKind.MANGA_DIR.name,
                    size = 1,
                    totalBytes = 40,
                ),
                book(1).copy(path = "a/x.epub", parentPath = "a", name = "x.epub", size = 5),
            )
        )
        val aggregate = dao.aggregateChildren("s1", "a")
        // 漫画目录按自己的子树累计，而不是目录自身的 stat size。
        assertEquals(45L, aggregate.totalBytes)
    }

    @Test
    fun sizeSortOrdersMangaFoldersByTheirSubtreeBytes() = runBlocking {
        dao.upsertAll(
            listOf(
                dir("manga").copy(kind = LocalEntryKind.MANGA_DIR.name, size = 1, totalBytes = 100),
                book(1).copy(size = 10),
            )
        )
        val spec = LocalShelfQuerySpec(
            mode = LocalShelfMode.PATH,
            sourceIds = listOf("s1"),
            sourceId = "s1",
            sort = LocalShelfSort.SIZE,
            sortDescending = true,
            pageSize = 100,
        )
        val sql = LocalShelfSqlBuilder.page(spec)
        val rows = dao.queryEntries(SimpleSQLiteQuery(sql.sql, sql.args.toTypedArray()))
        assertEquals("manga", rows.first().path)
    }

    @Test
    fun deleteDeeperThanKeepsDirectChildren() = runBlocking {
        dao.upsertAll(
            listOf(
                dir("a").copy(depth = 1),
                dir("a/b").copy(depth = 2, parentPath = "a"),
            )
        )
        dao.deleteDeeperThan("s1", depth = 1)
        assertTrue(dao.findByPath("s1", "a") != null)
        assertTrue(dao.findByPath("s1", "a/b") == null)
    }

    @Test
    fun includeMissingListsAbsentRows() = runBlocking {
        dao.upsertAll(listOf(book(1), book(2, present = false)))
        assertEquals(1, count())

        val spec = LocalShelfQuerySpec(
            mode = LocalShelfMode.BOOKS,
            sourceIds = listOf("s1"),
            includeMissing = true,
            pageSize = 100,
        )
        val sql = LocalShelfSqlBuilder.page(spec)
        val rows = dao.queryEntries(SimpleSQLiteQuery(sql.sql, sql.args.toTypedArray()))
        assertEquals(2, rows.size)
        assertTrue(rows.any { it.name == "book-2.epub" && !it.isPresent })
    }

    @Test
    fun cleanupDeletesOnlyAbsentRows() = runBlocking {
        dao.upsertAll(
            listOf(book(1), book(2, present = false), book(3, present = false))
        )
        assertEquals(2, dao.countAllAbsent())
        assertEquals(2, dao.deleteAllAbsent())
        assertEquals(0, dao.countAllAbsent())
        assertTrue(dao.findByPath("s1", "book-1.epub") != null)
        assertNull(dao.findByPath("s1", "book-2.epub"))
    }

    @Test
    fun deleteByPathRemovesOnlyThatRow() = runBlocking {
        dao.upsertAll(listOf(book(1), book(2)))
        dao.deleteByPath("s1", "book-1.epub")
        assertNull(dao.findByPath("s1", "book-1.epub"))
        assertTrue(dao.findByPath("s1", "book-2.epub") != null)
    }

    @Test
    fun renameKeepsRowIdAndBookUrl() = runBlocking {
        dao.upsertAll(listOf(book(5).copy(bookUrl = "content://book/5")))
        val original = dao.findByPath("s1", "book-5.epub")!!
        dao.upsertAll(
            listOf(
                original.copy(
                    path = "renamed.epub",
                    name = "renamed.epub",
                    sortKey = LocalSortKey.of("renamed.epub", isDir = false),
                )
            )
        )
        val renamed = dao.findByPath("s1", "renamed.epub")!!
        assertEquals(original.id, renamed.id)
        assertEquals("content://book/5", renamed.bookUrl)
        assertNull(dao.findByPath("s1", "book-5.epub"))
    }

    @Test
    fun randomCandidatesOnlyIncludePresentTextBooksFromEnabledSources() = runBlocking {
        dao.upsertAll(
            listOf(
                book(1).copy(bookUrl = "url-1"),
                book(2).copy(format = "PDF"),
                book(3).copy(kind = LocalEntryKind.ARCHIVE.name),
                book(4, present = false),
                book(5),
                book(6).copy(sourceId = "s2"),
                dir("a"),
            )
        )

        val candidates = dao.randomBookCandidates(
            sourceIds = listOf("s1"),
            excludeBookUrl = "url-1",
            excludedBookUrls = listOf(NO_EXCLUDED_BOOK_URL),
            directorySourceId = null,
            directoryPath = null,
            directoryRecursive = true,
            directoryPrefix = null,
            limit = 20,
        )

        assertEquals(listOf("book-5.epub"), candidates.map { it.name })

        val includingCurrent = dao.randomBookCandidates(
            sourceIds = listOf("s1"),
            excludeBookUrl = null,
            excludedBookUrls = listOf(NO_EXCLUDED_BOOK_URL),
            directorySourceId = null,
            directoryPath = null,
            directoryRecursive = true,
            directoryPrefix = null,
            limit = 20,
        )
        assertTrue(includingCurrent.any { it.name == "book-1.epub" })
    }

    @Test
    fun randomCandidatesRespectDirectoryRecursion() = runBlocking {
        val direct = book(11).copy(
            path = "a/book-11.epub",
            parentPath = "a",
            depth = 2,
            name = "book-11.epub",
        )
        val nested = book(12).copy(
            path = "a/sub/book-12.epub",
            parentPath = "a/sub",
            depth = 3,
            name = "book-12.epub",
        )
        val outside = book(13).copy(
            path = "b/book-13.epub",
            parentPath = "b",
            depth = 2,
            name = "book-13.epub",
        )
        dao.upsertAll(listOf(direct, nested, outside))

        val recursive = dao.randomBookCandidates(
            sourceIds = listOf("s1"),
            excludeBookUrl = null,
            excludedBookUrls = listOf(NO_EXCLUDED_BOOK_URL),
            directorySourceId = "s1",
            directoryPath = "a",
            directoryRecursive = true,
            directoryPrefix = "a/%",
            limit = 20,
        )
        val nonRecursive = dao.randomBookCandidates(
            sourceIds = listOf("s1"),
            excludeBookUrl = null,
            excludedBookUrls = listOf(NO_EXCLUDED_BOOK_URL),
            directorySourceId = "s1",
            directoryPath = "a",
            directoryRecursive = false,
            directoryPrefix = "a/%",
            limit = 20,
        )

        assertEquals(setOf("book-11.epub", "book-12.epub"), recursive.map { it.name }.toSet())
        assertEquals(listOf("book-11.epub"), nonRecursive.map { it.name })
    }

    @Test
    fun randomCandidatesExcludeAlreadyShelfBookUrlsButKeepUnmaterializedRows() = runBlocking {
        dao.upsertAll(
            listOf(
                book(1).copy(bookUrl = "shelf-1"),
                book(2).copy(bookUrl = "local-2"),
                book(3),
                book(4).copy(bookUrl = "shelf-3"),
            )
        )

        val candidates = dao.randomBookCandidates(
            sourceIds = listOf("s1"),
            excludeBookUrl = null,
            excludedBookUrls = listOf("shelf-1", "shelf-3"),
            directorySourceId = null,
            directoryPath = null,
            directoryRecursive = true,
            directoryPrefix = null,
            limit = 20,
        )

        assertEquals(setOf("book-2.epub", "book-3.epub"), candidates.map { it.name }.toSet())
    }

    @Test
    fun largeExclusionFallbackPagesAllCandidatesWithoutDuplicates() = runBlocking {
        dao.upsertAll(
            (0 until 601).map { index ->
                book(index).copy(bookUrl = "url-$index")
            }.toMutableList().apply {
                add(book(700).copy(format = "PDF", bookUrl = "pdf"))
                add(book(701, present = false).copy(bookUrl = "absent"))
            }
        )

        suspend fun page(offset: Int) = dao.randomBookCandidatePage(
            sourceIds = listOf("s1"),
            excludeBookUrl = null,
            directorySourceId = null,
            directoryPath = null,
            directoryRecursive = true,
            directoryPrefix = null,
            limit = 250,
            offset = offset,
        )

        val first = page(0)
        val second = page(250)
        val third = page(500)

        assertEquals(250, first.size)
        assertEquals(250, second.size)
        assertEquals(101, third.size)
        assertEquals(601, (first + second + third).map { it.id }.toSet().size)
        assertTrue((first + second + third).none { it.name == "book-700.epub" })
        assertTrue((first + second + third).none { it.name == "book-701.epub" })
    }

    @Test
    fun countCanSubtractExcludedBookUrlsFromTotal() = runBlocking {
        dao.upsertAll(
            listOf(
                book(1).copy(bookUrl = "shelf-1"),
                book(2).copy(bookUrl = "local-2"),
                book(3),
                book(4).copy(bookUrl = "shelf-3"),
            )
        )

        val total = dao.countRandomBookCandidates(
            sourceIds = listOf("s1"),
            excludeBookUrl = null,
            excludedBookUrls = listOf(NO_EXCLUDED_BOOK_URL),
            directorySourceId = null,
            directoryPath = null,
            directoryRecursive = true,
            directoryPrefix = null,
        )
        val excluded = dao.countRandomBookCandidatesByBookUrls(
            sourceIds = listOf("s1"),
            excludeBookUrl = null,
            bookUrls = listOf("shelf-1", "shelf-3"),
            directorySourceId = null,
            directoryPath = null,
            directoryRecursive = true,
            directoryPrefix = null,
        )

        assertEquals(4, total)
        assertEquals(2, excluded)
        assertEquals(2, total - excluded)
    }
}
