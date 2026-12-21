package io.legado.app.localplus.localshelf.data

import android.app.Application
import android.net.Uri
import androidx.room.Room
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookChapter
import io.legado.app.data.repository.BookRepository
import io.legado.app.domain.gateway.BookSourceCallbackGateway
import io.legado.app.domain.gateway.ImportBookSettingsGateway
import io.legado.app.domain.gateway.LocalBookGateway
import io.legado.app.domain.gateway.LocalShelfBookIndexGateway
import io.legado.app.domain.gateway.OtherSettingsGateway
import io.legado.app.domain.gateway.ReadSettingsGateway
import io.legado.app.domain.model.settings.ImportBookSettings
import io.legado.app.domain.model.settings.OtherSettings
import io.legado.app.domain.model.settings.ReadSettings
import io.legado.app.domain.model.BookGroupAssignment
import io.legado.app.domain.model.CacheableBook
import io.legado.app.domain.model.DeletableBook
import io.legado.app.domain.repository.BookDomainRepository
import io.legado.app.domain.usecase.DeleteBooksUseCase
import io.legado.app.feature.reader.core.random.RandomRoamScope
import io.legado.app.help.config.AppConfigStore
import io.legado.app.localplus.localshelf.domain.LocalEntryKind
import io.legado.app.localplus.localshelf.domain.LocalShelfErrorCode
import io.legado.app.localplus.localshelf.domain.LocalShelfFailure
import io.legado.app.localplus.localshelf.domain.LocalShelfMode
import io.legado.app.localplus.localshelf.domain.LocalShelfQuerySpec
import io.legado.app.localplus.localshelf.domain.LocalShelfSettings
import io.legado.app.localplus.localshelf.domain.LocalShelfSource
import io.legado.app.localplus.localshelf.domain.LocalSourceKind
import io.legado.app.localplus.localshelf.domain.LocalSortKey
import io.legado.app.localplus.localshelf.settings.LocalShelfSourceRepository
import io.legado.app.support.InMemoryAppDatabaseFixture
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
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
import splitties.init.injectAsAppCtx
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class LocalShelfRepositoryOperationsTest {

    private class FakeBookDomainRepository : BookDomainRepository {
        val deletedBooks = mutableSetOf<String>()
        var failChapterDelete = false
        override fun flowSeriesCovers(): Flow<Map<String, String>> = emptyFlow()
        override suspend fun getCacheableBooks(bookUrls: Set<String>): List<CacheableBook> = emptyList()
        override suspend fun getDeletableBooks(bookUrls: Set<String>): List<DeletableBook> =
            bookUrls.map { DeletableBook(it, "local", isLocal = true) }
        override suspend fun getBookGroupAssignments(bookUrls: Set<String>): List<BookGroupAssignment> = emptyList()
        override suspend fun updateBookGroups(assignments: List<BookGroupAssignment>) = Unit
        override suspend fun removeGroupFromBooks(groupId: Long) = Unit
        override suspend fun deleteBooks(bookUrls: Set<String>) {
            deletedBooks += bookUrls
        }
        override suspend fun deleteChaptersByBook(bookUrl: String) {
            if (failChapterDelete) throw IllegalStateException("chapter delete failed")
        }
        override suspend fun getSeriesNames(): List<String> = emptyList()
        override suspend fun getMaxSeriesOrder(seriesName: String): Int = 0
        override suspend fun assignSeries(bookUrls: List<String>, seriesName: String, startOrder: Int) = Unit
        override suspend fun ensureSeries(seriesName: String) = Unit
        override suspend fun setSeriesCover(seriesName: String, cover: String?) = Unit
        override suspend fun renameSeries(oldName: String, newName: String) = Unit
        override suspend fun dissolveSeries(seriesName: String) = Unit
        override suspend fun removeBooksFromSeries(bookUrls: Set<String>) = Unit
    }

    private class FakeLocalBookGateway : LocalBookGateway {
        val calls = mutableListOf<Pair<String, Boolean>>()
        override suspend fun deleteBook(bookUrl: String, deleteOriginal: Boolean): Boolean {
            calls += bookUrl to deleteOriginal
            return true
        }
    }

    private class FakeBookSourceCallback : BookSourceCallbackGateway {
        override suspend fun onDeleteFromShelf(bookUrl: String) = Unit
    }

    private class FakeIndexGateway : LocalShelfBookIndexGateway {
        override suspend fun isIndexedBook(bookUrl: String): Boolean = false
        override suspend fun onBookRemoved(bookUrl: String, deleteOriginal: Boolean, sourceIsBookUrl: Boolean) = Unit
    }

    private lateinit var app: Application
    private lateinit var indexDb: LocalShelfDatabase
    private lateinit var appFixture: InMemoryAppDatabaseFixture
    private lateinit var dao: LocalShelfEntryDao
    private lateinit var bookRepository: BookRepository
    private lateinit var repository: LocalShelfRepository
    private lateinit var sourceRepository: LocalShelfSourceRepository
    private lateinit var gateway: LocalShelfRandomRoamGateway
    private lateinit var root: File
    private lateinit var source: LocalShelfSource
    private val domainRepository = FakeBookDomainRepository()
    private val localBookGateway = FakeLocalBookGateway()

    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication().also {
            it.injectAsAppCtx()
            AppConfigStore.init(it)
        }
        indexDb = Room.inMemoryDatabaseBuilder(app, LocalShelfDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        appFixture = InMemoryAppDatabaseFixture(app)
        dao = indexDb.entryDao()
        bookRepository = BookRepository(
            appFixture.database.bookDao,
            appFixture.database.bookChapterDao,
            appFixture.database,
        )
        sourceRepository = LocalShelfSourceRepository()
        sourceRepository.update { LocalShelfSettings() }
        val useCase = DeleteBooksUseCase(
            domainRepository,
            localBookGateway,
            FakeBookSourceCallback(),
            FakeIndexGateway(),
        )
        repository = LocalShelfRepository(
            db = indexDb,
            dao = dao,
            bookRepository = bookRepository,
            binder = LocalShelfBookBinder(appFixture.database),
            aggregates = LocalShelfAggregates(dao),
            deleteBooksUseCase = useCase,
            invalidation = LocalShelfIndexInvalidation(),
        )
        root = File(app.cacheDir, "shelf-repo-${System.nanoTime()}").apply { mkdirs() }
        root.resolve("book.txt").writeText("第1章 开始\n正文内容")
        root.resolve("cover.jpg").writeBytes(byteArrayOf(1, 2, 3))
        source = LocalShelfSource(
            id = "s1",
            displayName = "测试源",
            location = root.absolutePath,
            kind = LocalSourceKind.FILE_PATH,
        )
        gateway = LocalShelfRandomRoamGateway(sourceRepository, repository, dao, bookRepository)
        stopKoin()
        startKoin {
            modules(module {
                single<OtherSettingsGateway> {
                    object : OtherSettingsGateway {
                        override val settings = MutableStateFlow(OtherSettings())
                        override val currentSettings get() = settings.value
                        override suspend fun update(transform: (OtherSettings) -> OtherSettings) {
                            settings.value = transform(settings.value)
                        }
                    }
                }
                single<ReadSettingsGateway> {
                    object : ReadSettingsGateway {
                        override val settings = MutableStateFlow(ReadSettings())
                        override val currentSettings get() = settings.value
                        override suspend fun update(transform: (ReadSettings) -> ReadSettings) {
                            settings.value = transform(settings.value)
                        }
                    }
                }
                single<ImportBookSettingsGateway> {
                    object : ImportBookSettingsGateway {
                        override val settings = MutableStateFlow(ImportBookSettings())
                        override val currentSettings get() = settings.value
                        override suspend fun update(transform: (ImportBookSettings) -> ImportBookSettings) {
                            settings.value = transform(settings.value)
                        }
                    }
                }
            })
        }
    }

    @After
    fun tearDown() {
        stopKoin()
        appFixture.close()
        indexDb.close()
        root.deleteRecursively()
    }

    private fun entry(
        path: String,
        kind: LocalEntryKind = LocalEntryKind.BOOK,
        parentPath: String? = null,
        depth: Int = 1,
        isPresent: Boolean = true,
        bookUrl: String? = null,
        hidden: Boolean = false,
        scanState: String = "done",
        size: Long = 10,
        modifiedAt: Long = 1_700_000_000_000L,
    ): LocalShelfEntry = LocalShelfEntry(
        sourceId = source.id,
        path = path,
        parentPath = parentPath,
        depth = depth,
        name = path.substringAfterLast('/'),
        sortKey = LocalSortKey.of(path.substringAfterLast('/'), isDir = kind == LocalEntryKind.DIR),
        kind = kind.name,
        format = if (kind == LocalEntryKind.BOOK) "TXT" else null,
        size = size,
        modifiedAt = modifiedAt,
        isPresent = isPresent,
        lastSeenAt = 0,
        hidden = hidden,
        bookUrl = bookUrl,
        scanState = scanState,
    )

    private fun zipWith(vararg entries: Pair<String, ByteArray>): File {
        val file = File(root, "archive-${System.nanoTime()}.zip")
        ZipOutputStream(FileOutputStream(file)).use { zip ->
            entries.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return file
    }

    @Test
    fun `count and page map entries and book progress variants`() = runBlocking {
        val unreadUrl = "file:///unread.txt"
        val progressUrl = "file:///progress.txt"
        val titleUrl = "file:///title.txt"
        appFixture.database.bookDao.insert(
            Book(bookUrl = unreadUrl, name = "unread", author = "a"),
            Book(bookUrl = progressUrl, name = "progress", author = "b").apply {
                totalChapterNum = 10
                durChapterIndex = 3
                durChapterPos = 5
                customCoverUrl = "cover"
            },
            Book(bookUrl = titleUrl, name = "title", author = "c").apply {
                durChapterIndex = 0
                durChapterPos = 2
                durChapterTitle = "第一章"
            },
        )
        dao.upsertAll(
            listOf(
                entry("sub", kind = LocalEntryKind.DIR, scanState = "done"),
                entry("unread.txt", bookUrl = unreadUrl),
                entry("progress.txt", bookUrl = progressUrl, parentPath = "sub", depth = 2),
                entry("title.txt", bookUrl = titleUrl),
                entry("missing.txt", isPresent = false),
                entry("hidden.txt", hidden = true),
            ),
        )

        val spec = LocalShelfQuerySpec(
            mode = LocalShelfMode.BOOKS,
            sourceIds = listOf(source.id),
            pageSize = 20,
        )
        assertEquals(4, repository.count(spec))
        val page = repository.page(spec, listOf(source))
        assertEquals(4, page.total)
        val byName = page.items.associateBy { it.name }
        assertTrue(byName.getValue("unread.txt").book!!.isUnread)
        assertNull(byName.getValue("unread.txt").book!!.progressText)
        assertEquals("4/10", byName.getValue("progress.txt").book!!.progressText)
        assertEquals("第一章", byName.getValue("title.txt").book!!.progressText)
        assertEquals("测试源", byName.getValue("sub").sourceName)
        assertEquals(root.absolutePath, byName.getValue("sub").sourceRoot)
        assertNotNull(repository.findEntry(source.id, "sub"))
        repository.setHidden(source.id, "hidden.txt", false)
        assertEquals(5, repository.count(spec))
        assertEquals(6, repository.count(spec.copy(includeMissing = true)))
        assertEquals(4 to 1, repository.sourceCounts(source.id))
    }

    @Test
    fun `openEntry and ensureBook handle missing reuse and materialize`() = runBlocking {
        val missing = entry("missing.txt")
        dao.upsertAll(listOf(missing))
        val missingResult = repository.openEntry(source, missing)
        assertTrue(missingResult.isFailure)
        assertEquals(LocalShelfErrorCode.ENTRY_MISSING, (missingResult.exceptionOrNull() as LocalShelfFailure).code)
        assertFalse(dao.findByPath(source.id, "missing.txt")!!.isPresent)

        val existingUrl = "file:///existing.txt"
        appFixture.database.bookDao.insert(Book(bookUrl = existingUrl, name = "existing"))
        val reusable = entry("book.txt", bookUrl = existingUrl)
        dao.upsertAll(listOf(reusable))
        val reused = repository.openEntry(source, reusable).getOrThrow()
        assertEquals(existingUrl, reused.book.bookUrl)
        val ensuredExisting = repository.ensureBook(source, reusable).getOrThrow()
        assertEquals(existingUrl, ensuredExisting.bookUrl)

        val imported = entry("book.txt")
        dao.upsertAll(listOf(imported))
        val ensured = repository.ensureBook(source, imported).getOrThrow()
        assertEquals("book.txt", ensured.originName)
        assertNotNull(dao.findByPath(source.id, "book.txt")!!.bookUrl)

        File(root, "manga").mkdirs()
        val dir = entry("manga", kind = LocalEntryKind.MANGA_DIR, scanState = "done")
        dao.upsertAll(listOf(dir))
        val manga = repository.openEntry(source, dir).getOrThrow()
        assertEquals("manga", manga.book.name)
        val mangaEnsure = repository.ensureBook(source, dir).getOrThrow()
        assertEquals("manga", mangaEnsure.name)

        File(root, "plain").mkdirs()
        val plainDir = entry("plain", kind = LocalEntryKind.DIR, scanState = "done")
        dao.upsertAll(listOf(plainDir))
        val invalid = repository.ensureBook(source, plainDir)
        assertTrue(invalid.isFailure)
        assertEquals(LocalShelfErrorCode.NO_OPENABLE_BOOK, (invalid.exceptionOrNull() as LocalShelfFailure).code)
    }

    @Test
    fun `archive and manga helpers cover missing success and failure paths`() = runBlocking {
        val missing = entry("archive.zip", kind = LocalEntryKind.ARCHIVE)
        dao.upsertAll(listOf(missing))
        assertFalse(repository.isMangaArchive(source, missing))
        assertTrue(repository.listArchiveBookNames(source, missing).isFailure)
        assertTrue(repository.openArchiveEntry(source, missing, "a.txt").isFailure)
        assertTrue(repository.ensureArchiveBook(source, missing, "a.txt").isFailure)

        val archiveFile = zipWith("a.txt" to "第1章 内容\n正文".toByteArray(), "b.txt" to "第1章 二\n正文".toByteArray())
        val archiveEntry = entry(archiveFile.name, kind = LocalEntryKind.ARCHIVE)
        dao.upsertAll(listOf(archiveEntry))
        // Native libarchive is not available in JVM unit tests; exercise the
        // archive entry points through their failure paths.
        assertTrue(repository.listArchiveBookNames(source, archiveEntry).isFailure)
        assertTrue(repository.openArchiveEntry(source, archiveEntry, "a.txt").isFailure)
        assertTrue(repository.ensureArchiveBook(source, archiveEntry, "b.txt").isFailure)
        assertFalse(repository.isMangaArchive(source, archiveEntry))

        val mangaArchive = zipWith("page1.jpg" to byteArrayOf(1, 2, 3))
        val mangaArchiveEntry = entry(mangaArchive.name, kind = LocalEntryKind.ARCHIVE)
        dao.upsertAll(listOf(mangaArchiveEntry))
        assertFalse(repository.isMangaArchive(source, mangaArchiveEntry))

        val txt = entry("book.txt")
        dao.upsertAll(listOf(txt))
        assertFalse(repository.isMangaArchive(source, txt))
    }

    @Test
    fun `openMangaDirectory openableInfo and deleteFile cover branches`() = runBlocking {
        val missingDir = entry("gone", kind = LocalEntryKind.MANGA_DIR)
        dao.upsertAll(listOf(missingDir))
        val missingResult = repository.openMangaDirectory(source, missingDir)
        assertTrue(missingResult.isFailure)
        assertEquals(LocalShelfErrorCode.DIR_MISSING, (missingResult.exceptionOrNull() as LocalShelfFailure).code)

        File(root, "manga").mkdirs()
        val dir = entry("manga", kind = LocalEntryKind.MANGA_DIR)
        dao.upsertAll(listOf(dir))
        val opened = repository.openMangaDirectory(source, dir).getOrThrow()
        assertEquals("manga", opened.book.name)
        val reused = repository.openMangaDirectory(source, dao.findByPath(source.id, "manga")!!).getOrThrow()
        assertEquals(opened.book.bookUrl, reused.book.bookUrl)

        val txt = entry("book.txt")
        val info = repository.openableInfo(source, txt).getOrThrow()
        assertEquals("book.txt", info.displayName)
        assertNotNull(info.mimeType)
        assertTrue(repository.openableInfo(source, missingDir).isFailure)

        val deleteMissing = repository.deleteFile(source, missingDir)
        assertTrue(deleteMissing.isFailure)
        assertEquals(LocalShelfErrorCode.DELETE_FILE_FAILED, (deleteMissing.exceptionOrNull() as LocalShelfFailure).code)

        val bookUrl = "file:///delete-book.txt"
        val deletableFile = entry("book.txt", bookUrl = bookUrl)
        dao.upsertAll(listOf(deletableFile))
        val deleted = repository.deleteFile(source, deletableFile).getOrThrow()
        assertEquals(Unit, deleted)
        assertFalse(root.resolve("book.txt").exists())
        assertNull(dao.findByPath(source.id, "book.txt"))
        assertTrue(bookUrl in domainRepository.deletedBooks)
        assertEquals(1, localBookGateway.calls.size)
    }

    @Test
    fun `maintenance remove and relink operations cover result branches`() = runBlocking {
        File(root, "dir").mkdirs()
        dao.upsertAll(
            listOf(
                entry("dir", kind = LocalEntryKind.DIR),
                entry("dir/a.txt", parentPath = "dir", depth = 2),
                entry("dir/b.txt", parentPath = "dir", depth = 2, isPresent = false),
                entry("dir/deep/c.txt", parentPath = "dir/deep", depth = 3, isPresent = false),
            ),
        )
        assertEquals(1, repository.sourceCounts(source.id).first)
        repository.deleteDeeperThan(source.id, 2)
        assertNull(dao.findByPath(source.id, "dir/deep/c.txt"))
        assertNotNull(dao.findByPath(source.id, "dir/b.txt"))
        repository.deleteSource(source.id)
        assertEquals(0, repository.count(LocalShelfQuerySpec(LocalShelfMode.BOOKS, listOf(source.id))))
        dao.upsertAll(listOf(entry("missing1.txt", isPresent = false), entry("missing2.txt", isPresent = false)))
        assertEquals(2, repository.countAbsent())
        assertEquals(2, repository.cleanupAbsent())
        assertEquals(0, repository.countAbsent())

        val bookUrl = "file:///shelf-book.txt"
        appFixture.database.bookDao.insert(Book(bookUrl = bookUrl, name = "shelf"))
        val bookEntry = entry("shelf.txt", bookUrl = bookUrl)
        dao.upsertAll(listOf(bookEntry))
        assertFalse(repository.removeFromShelf(source.id, "no-entry"))
        assertTrue(repository.removeEntry(source.id, "no-entry", removeBookFromShelf = false).not())
        assertTrue(repository.removeEntry(source.id, "shelf.txt", removeBookFromShelf = true))
        assertNull(dao.findByPath(source.id, "shelf.txt"))

        appFixture.database.bookDao.insert(Book(bookUrl = "file:///shelf-book2.txt", name = "shelf2"))
        val shelf2Entry = entry("shelf2.txt", bookUrl = "file:///shelf-book2.txt")
        dao.upsertAll(listOf(shelf2Entry))
        assertTrue(repository.removeFromShelf(source.id, "shelf2.txt"))
        assertNull(dao.findByPath(source.id, "shelf2.txt")!!.bookUrl)

        val plain = entry("book.txt")
        dao.upsertAll(listOf(plain))
        val dirRelink = repository.relinkEntry(source, entry("dir", kind = LocalEntryKind.DIR), "x")
        assertTrue(dirRelink.isFailure)
        assertEquals(LocalShelfErrorCode.DIR_ENTRY_RELINK, (dirRelink.exceptionOrNull() as LocalShelfFailure).code)
        val outside = repository.relinkEntry(source, plain, "")
        assertTrue(outside.isFailure)
        assertEquals(LocalShelfErrorCode.RELINK_OUTSIDE_SOURCE, (outside.exceptionOrNull() as LocalShelfFailure).code)
        val same = repository.relinkEntry(source, plain, "book.txt").getOrThrow()
        assertEquals("book.txt", same.path)
        val targetMissing = repository.relinkEntry(source, plain, "nope.txt")
        assertTrue(targetMissing.isFailure)
        assertEquals(LocalShelfErrorCode.RELINK_TARGET_MISSING, (targetMissing.exceptionOrNull() as LocalShelfFailure).code)
        val pickFile = repository.relinkEntry(source, entry("dir", kind = LocalEntryKind.MANGA_DIR), "book.txt")
        assertTrue(pickFile.isFailure)
        assertEquals(LocalShelfErrorCode.RELINK_PICK_MANGA_DIR, (pickFile.exceptionOrNull() as LocalShelfFailure).code)
        val pickDir = repository.relinkEntry(source, plain, "dir")
        assertTrue(pickDir.isFailure)
        assertEquals(LocalShelfErrorCode.RELINK_PICK_FILE, (pickDir.exceptionOrNull() as LocalShelfFailure).code)

        val targetFile = File(root, "target.txt").apply { writeText("第1章 目标\n正文") }
        File(root, "occupied.txt").writeText("第1章 占位\n正文")
        val occupied = entry("occupied.txt", bookUrl = "file:///occupied-book.txt")
        dao.upsertAll(listOf(occupied))
        val occupiedResult = repository.relinkEntry(source, plain, occupied.path)
        assertTrue(occupiedResult.isFailure)
        assertEquals(LocalShelfErrorCode.RELINK_TARGET_OCCUPIED, (occupiedResult.exceptionOrNull() as LocalShelfFailure).code)
        val relinked = repository.relinkEntry(source, plain, targetFile.name).getOrThrow()
        assertEquals(targetFile.name, relinked.path)
        assertNotNull(dao.findByPath(source.id, targetFile.name))
    }

    @Test
    fun `random roam gateway resolves scopes and counts candidates`() = runBlocking {
        assertNull(gateway.randomBook(RandomRoamScope.LocalShelf, null, emptySet()))
        assertEquals(0, gateway.countCandidates(RandomRoamScope.Bookshelf, null, emptySet()))
        assertNull(gateway.resolveDirectoryScope(Book(bookUrl = "x"), true))

        sourceRepository.addSource(source)
        val bookUrl1 = "file:///roam1.txt"
        val bookUrl2 = "file:///roam2.txt"
        val bookUrl3 = "file:///roam3.txt"
        File(root, "sub").mkdirs()
        File(root, "sub/roam1.txt").writeText("第1章 内容")
        File(root, "roam2.txt").writeText("第1章 内容")
        File(root, "roam3.txt").writeText("第1章 内容")
        appFixture.database.bookDao.insert(
            Book(bookUrl = bookUrl1, name = "roam1").apply { totalChapterNum = 2; type = io.legado.app.constant.BookType.local or io.legado.app.constant.BookType.text },
            Book(bookUrl = bookUrl2, name = "roam2").apply { totalChapterNum = 2; type = io.legado.app.constant.BookType.local or io.legado.app.constant.BookType.text },
            Book(bookUrl = bookUrl3, name = "roam3").apply { totalChapterNum = 2; type = io.legado.app.constant.BookType.local or io.legado.app.constant.BookType.text },
        )
        appFixture.database.bookChapterDao.insert(
            BookChapter(bookUrl = bookUrl1, title = "第一章", url = "u1", index = 0),
            BookChapter(bookUrl = bookUrl2, title = "第一章", url = "u2", index = 0),
            BookChapter(bookUrl = bookUrl3, title = "第一章", url = "u3", index = 0),
        )
        dao.upsertAll(
            listOf(
                entry("sub", kind = LocalEntryKind.DIR),
                entry("sub/roam1.txt", bookUrl = bookUrl1, parentPath = "sub", depth = 2),
                entry("roam2.txt", bookUrl = bookUrl2, parentPath = null, depth = 1),
                entry("roam3.txt", bookUrl = bookUrl3, parentPath = null, depth = 1),
                entry("image.jpg", kind = LocalEntryKind.BOOK, bookUrl = "file:///image.jpg"),
            ),
        )
        val directoryScope = RandomRoamScope.LocalDirectory(
            sourceId = source.id,
            path = "sub",
            recursive = true,
            displayPath = "sub",
        )
        assertEquals(1, gateway.countCandidates(directoryScope, null, emptySet()))
        val rootDirectory = directoryScope.copy(path = "", displayPath = "root")
        assertEquals(4, gateway.countCandidates(rootDirectory, null, emptySet()))
        assertEquals(4, gateway.countCandidates(RandomRoamScope.LocalShelf, null, emptySet()))
        assertEquals(3, gateway.countCandidates(RandomRoamScope.LocalShelf, bookUrl1, emptySet()))
        assertNull(gateway.randomBook(RandomRoamScope.Bookshelf, null, emptySet()))
        assertEquals(4, gateway.countCandidates(RandomRoamScope.LocalAndBookshelf, null, emptySet()))
        assertNotNull(gateway.randomBook(RandomRoamScope.LocalShelf, null, emptySet()))
        assertNotNull(gateway.randomBook(directoryScope, null, emptySet()))
        val invalidDirectory = directoryScope.copy(sourceId = "missing")
        assertNull(gateway.randomBook(invalidDirectory, null, emptySet()))
        assertNull(gateway.resolveDirectoryScope(Book(bookUrl = "unknown"), true))
        assertEquals(
            "sub",
            gateway.resolveDirectoryScope(Book(bookUrl = bookUrl1), true)!!.path,
        )

        val exclusions = (1..501).map { "file:///excluded-$it" }.toSet() + bookUrl1 + bookUrl2
        val sampled = gateway.randomBook(RandomRoamScope.LocalShelf, null, exclusions)
        assertNotNull(sampled)
        assertEquals(bookUrl3, sampled!!.bookUrl)
    }

    @Test
    fun `gateway skips unsupported books and missing chapters`() = runBlocking {
        sourceRepository.addSource(source)
        val imageBook = "file:///image.jpg"
        val localManga = "file:///manga"
        val noChapter = "file:///plain.bin"
        appFixture.database.bookDao.insert(
            Book(bookUrl = imageBook, name = "image").apply { type = io.legado.app.constant.BookType.local or io.legado.app.constant.BookType.image },
            Book(bookUrl = localManga, name = "manga").apply { type = io.legado.app.constant.BookType.local or io.legado.app.constant.BookType.image },
            Book(bookUrl = noChapter, name = "plain").apply { type = io.legado.app.constant.BookType.local or io.legado.app.constant.BookType.text },
        )
        File(root, "plain.bin").writeText("")
        dao.upsertAll(
            listOf(
                entry("image.jpg", bookUrl = imageBook),
                entry("manga", kind = LocalEntryKind.MANGA_DIR, bookUrl = localManga),
                entry("plain.bin", bookUrl = noChapter),
            ),
        )
        assertNull(gateway.randomBook(RandomRoamScope.LocalShelf, null, emptySet()))
        assertTrue(gateway.ensureChapters(Book(bookUrl = noChapter).apply { type = io.legado.app.constant.BookType.local }).isEmpty())
        assertEquals(0, gateway.countCandidates(RandomRoamScope.LocalDirectory(source.id, "sub", true, "sub"), noChapter, setOf("a", " ")).let { it })
    }
}
