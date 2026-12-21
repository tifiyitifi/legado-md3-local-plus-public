package io.legado.app.localplus.localshelf

import android.app.Application
import android.net.Uri
import androidx.room.Room
import io.legado.app.data.entities.Book
import io.legado.app.data.repository.BookRepository
import io.legado.app.domain.gateway.BookSourceCallbackGateway
import io.legado.app.domain.gateway.ImportBookSettingsGateway
import io.legado.app.domain.gateway.LocalBookGateway
import io.legado.app.domain.gateway.LocalShelfBookIndexGateway
import io.legado.app.domain.gateway.OtherSettingsGateway
import io.legado.app.domain.gateway.ReadSettingsGateway
import io.legado.app.domain.model.BookGroupAssignment
import io.legado.app.domain.model.CacheableBook
import io.legado.app.domain.model.DeletableBook
import io.legado.app.domain.model.settings.ImportBookSettings
import io.legado.app.domain.model.settings.OtherSettings
import io.legado.app.domain.model.settings.ReadSettings
import io.legado.app.domain.repository.BookDomainRepository
import io.legado.app.domain.usecase.DeleteBooksUseCase
import io.legado.app.help.config.AppConfigStore
import io.legado.app.localplus.localshelf.data.LocalShelfAggregates
import io.legado.app.localplus.localshelf.data.LocalShelfBookBinder
import io.legado.app.localplus.localshelf.data.LocalShelfDatabase
import io.legado.app.localplus.localshelf.data.LocalShelfEntry
import io.legado.app.localplus.localshelf.data.LocalShelfEntryDao
import io.legado.app.localplus.localshelf.data.LocalShelfIndexInvalidation
import io.legado.app.localplus.localshelf.data.LocalShelfRepository
import io.legado.app.localplus.localshelf.data.LocalShelfScanner
import io.legado.app.localplus.localshelf.domain.LocalEntryKind
import io.legado.app.localplus.localshelf.domain.LocalScanStatus
import io.legado.app.localplus.localshelf.domain.LocalShelfBookInfo
import io.legado.app.localplus.localshelf.domain.LocalShelfItem
import io.legado.app.localplus.localshelf.domain.LocalShelfMode
import io.legado.app.localplus.localshelf.domain.LocalShelfSettings
import io.legado.app.localplus.localshelf.domain.LocalShelfSort
import io.legado.app.localplus.localshelf.domain.LocalShelfSource
import io.legado.app.localplus.localshelf.domain.LocalShelfSourceUi
import io.legado.app.localplus.localshelf.domain.LocalSourceKind
import io.legado.app.localplus.localshelf.domain.LocalSortKey
import io.legado.app.localplus.localshelf.settings.LocalShelfSourceRepository
import io.legado.app.support.InMemoryAppDatabaseFixture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import splitties.init.injectAsAppCtx
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class LocalShelfViewModelTest {

    private class FakeBookDomainRepository : BookDomainRepository {
        override fun flowSeriesCovers(): Flow<Map<String, String>> = emptyFlow()
        override suspend fun getCacheableBooks(bookUrls: Set<String>): List<CacheableBook> = emptyList()
        override suspend fun getDeletableBooks(bookUrls: Set<String>): List<DeletableBook> =
            bookUrls.map { DeletableBook(it, "local", isLocal = true) }
        override suspend fun getBookGroupAssignments(bookUrls: Set<String>): List<BookGroupAssignment> = emptyList()
        override suspend fun updateBookGroups(assignments: List<BookGroupAssignment>) = Unit
        override suspend fun removeGroupFromBooks(groupId: Long) = Unit
        override suspend fun deleteBooks(bookUrls: Set<String>) = Unit
        override suspend fun deleteChaptersByBook(bookUrl: String) = Unit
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
        override suspend fun deleteBook(bookUrl: String, deleteOriginal: Boolean): Boolean = true
    }

    private class FakeBookSourceCallback : BookSourceCallbackGateway {
        override suspend fun onDeleteFromShelf(bookUrl: String) = Unit
    }

    private class FakeIndexGateway : LocalShelfBookIndexGateway {
        override suspend fun isIndexedBook(bookUrl: String): Boolean = false
        override suspend fun onBookRemoved(bookUrl: String, deleteOriginal: Boolean, sourceIsBookUrl: Boolean) = Unit
    }

    private lateinit var app: Application
    private lateinit var db: LocalShelfDatabase
    private lateinit var appFixture: InMemoryAppDatabaseFixture
    private lateinit var dao: LocalShelfEntryDao
    private lateinit var repository: LocalShelfRepository
    private lateinit var sourceRepository: LocalShelfSourceRepository
    private lateinit var scanner: LocalShelfScanner
    private lateinit var viewModel: LocalShelfViewModel
    private lateinit var root: File
    private lateinit var source: LocalShelfSource

    @Before
    fun setUp() = runBlocking {
        Dispatchers.setMain(Dispatchers.Unconfined)
        app = RuntimeEnvironment.getApplication().also {
            it.injectAsAppCtx()
            AppConfigStore.init(it)
        }
        db = Room.inMemoryDatabaseBuilder(app, LocalShelfDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        appFixture = InMemoryAppDatabaseFixture(app)
        dao = db.entryDao()
        val bookRepository = BookRepository(
            appFixture.database.bookDao,
            appFixture.database.bookChapterDao,
            appFixture.database,
        )
        sourceRepository = LocalShelfSourceRepository()
        sourceRepository.update { LocalShelfSettings() }
        repository = LocalShelfRepository(
            db = db,
            dao = dao,
            bookRepository = bookRepository,
            binder = LocalShelfBookBinder(appFixture.database),
            aggregates = LocalShelfAggregates(dao),
            deleteBooksUseCase = DeleteBooksUseCase(
                FakeBookDomainRepository(),
                FakeLocalBookGateway(),
                FakeBookSourceCallback(),
                FakeIndexGateway(),
            ),
            invalidation = LocalShelfIndexInvalidation(),
        )
        scanner = LocalShelfScanner(
            db = db,
            dao = dao,
            queueDao = db.scanQueueDao(),
            sourceRepository = sourceRepository,
            aggregates = LocalShelfAggregates(dao),
            binder = LocalShelfBookBinder(appFixture.database),
            invalidation = LocalShelfIndexInvalidation(),
        )
        root = File(app.cacheDir, "vm-${System.nanoTime()}").apply { mkdirs() }
        root.resolve("book.txt").writeText("第1章 内容\n正文")
        source = LocalShelfSource(
            id = "s1",
            displayName = "测试源",
            location = root.absolutePath,
            kind = LocalSourceKind.FILE_PATH,
        )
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
        viewModel = LocalShelfViewModel(app, repository, sourceRepository, scanner)
    }

    @After
    fun tearDown() {
        stopKoin()
        appFixture.close()
        db.close()
        root.deleteRecursively()
        Dispatchers.resetMain()
    }

    private fun entry(
        path: String,
        kind: LocalEntryKind = LocalEntryKind.BOOK,
        parentPath: String? = null,
        depth: Int = 1,
        isPresent: Boolean = true,
        bookUrl: String? = null,
        hidden: Boolean = false,
    ): LocalShelfEntry = LocalShelfEntry(
        sourceId = source.id,
        path = path,
        parentPath = parentPath,
        depth = depth,
        name = path.substringAfterLast('/'),
        sortKey = LocalSortKey.of(path.substringAfterLast('/'), isDir = kind == LocalEntryKind.DIR),
        kind = kind.name,
        format = if (kind == LocalEntryKind.BOOK) "TXT" else null,
        size = 10,
        modifiedAt = 0,
        isPresent = isPresent,
        lastSeenAt = 0,
        hidden = hidden,
        bookUrl = bookUrl,
        scanState = "done",
    )

    private fun item(
        path: String,
        kind: LocalEntryKind = LocalEntryKind.BOOK,
        sourceId: String? = source.id,
        book: LocalShelfBookInfo? = null,
        sourceName: String = "测试源",
    ): LocalShelfItem {
        val name = path.substringAfterLast('/').ifBlank { "source" }
        return LocalShelfItem(
            key = "${sourceId ?: "none"}:$path",
            sourceId = sourceId,
            sourceName = sourceName,
            path = path,
            name = name,
            displayName = name,
            kind = kind,
            format = if (kind == LocalEntryKind.BOOK) "TXT" else null,
            size = 10,
            modifiedAt = 0,
            isPresent = true,
            bookCount = 0,
            dirCount = 0,
            sourceRoot = root.absolutePath,
            book = book,
        )
    }

    private suspend fun awaitState(predicate: (LocalShelfUiState) -> Boolean) {
        withTimeout(5_000) { viewModel.uiState.first(predicate) }
    }

    private suspend fun awaitEffect(
        effects: MutableList<LocalShelfEffect>,
        predicate: (LocalShelfEffect) -> Boolean = { true },
    ) {
        withTimeout(5_000) {
            while (!effects.any(predicate)) delay(10)
        }
    }

    private fun collectEffects(): Pair<MutableList<LocalShelfEffect>, kotlinx.coroutines.Job> {
        val effects = mutableListOf<LocalShelfEffect>()
        val job = kotlinx.coroutines.CoroutineScope(Dispatchers.Unconfined).launch {
            viewModel.effects.collect { effects += it }
        }
        return effects to job
    }

    @Test
    fun `initialize loads seeded shelf and refreshes`() = runBlocking {
        val conflicting = "file:///shared.txt"
        appFixture.database.bookDao.insert(
            Book(bookUrl = conflicting, name = "shared", author = "作者").apply {
                totalChapterNum = 2
                durChapterIndex = 1
                durChapterPos = 2
            },
        )
        dao.upsertAll(
            listOf(
                entry("dir", kind = LocalEntryKind.DIR, parentPath = null, depth = 1),
                entry("a/book.txt", parentPath = "a", depth = 2, bookUrl = conflicting),
                entry("book.txt"),
                entry("missing.txt", isPresent = false),
            ),
        )
        sourceRepository.addSource(source)
        viewModel.onIntent(LocalShelfIntent.Initialize)
        awaitState { it.sources.isNotEmpty() && !it.isLoading && it.items.isNotEmpty() }
        val state = viewModel.uiState.value
        assertEquals(LocalShelfMode.BOOKS, state.mode)
        assertEquals(1, state.sources.size)
        assertTrue(state.items.any { it.name == "book.txt" })
        assertNotNull(state.items.firstOrNull { it.name == "book.txt" }?.pathHint)
        viewModel.onIntent(LocalShelfIntent.Initialize)
        delay(100)
        viewModel.onIntent(LocalShelfIntent.Reload)
        delay(50)
        assertEquals(1, viewModel.uiState.value.enabledSourceCount)
    }

    @Test
    fun `settings and query intents update state and reload`() = runBlocking {
        sourceRepository.addSource(source)
        sourceRepository.update { it.copy(includeSubdirs = true, showFolders = true) }
        dao.upsertAll(
            listOf(
                entry("b.txt"),
                entry("a.txt", parentPath = "a", depth = 2),
                entry("dir", kind = LocalEntryKind.DIR),
                entry("missing.txt", isPresent = false),
            ),
        )
        viewModel.onIntent(LocalShelfIntent.Initialize)
        awaitState { it.sources.isNotEmpty() && it.items.isNotEmpty() }
        viewModel.onIntent(LocalShelfIntent.SetIncludeSubdirs(false))
        viewModel.onIntent(LocalShelfIntent.SetShowFolders(false))
        viewModel.onIntent(LocalShelfIntent.SetIncludeMissing(true))
        viewModel.onIntent(LocalShelfIntent.SetSort(LocalShelfSort.SIZE, true))
        delay(150)
        assertFalse(viewModel.uiState.value.includeSubdirs)
        assertFalse(viewModel.uiState.value.showFolders)
        assertTrue(viewModel.uiState.value.includeMissing)
        assertEquals(LocalShelfSort.SIZE, viewModel.uiState.value.sort)
        assertTrue(viewModel.uiState.value.sortDescending)

        viewModel.onIntent(LocalShelfIntent.SetSearchActive(true))
        viewModel.onIntent(LocalShelfIntent.SetSearchKey("b.txt"))
        delay(450)
        assertEquals(LocalShelfMode.BOOKS, viewModel.uiState.value.mode)
        viewModel.onIntent(LocalShelfIntent.SetSearchActive(false))
        viewModel.onIntent(LocalShelfIntent.SetMode(LocalShelfMode.BOOKS))
        viewModel.onIntent(LocalShelfIntent.SetMode(LocalShelfMode.PATH))
        awaitState { it.mode == LocalShelfMode.PATH }
    }

    @Test
    fun `paging load more handles pages beyond eager limit`() = runBlocking {
        sourceRepository.addSource(source)
        val entries = (1..310).map { entry("book-$it.txt") }
        dao.upsertAll(entries)
        viewModel.onIntent(LocalShelfIntent.Initialize)
        delay(400)
        awaitState { it.sources.isNotEmpty() && it.total == 310 && !it.isLoading && it.items.size == 100 }
        assertEquals(100, viewModel.uiState.value.items.size)
        assertTrue(viewModel.uiState.value.hasMore)
        viewModel.onIntent(LocalShelfIntent.LoadMore)
        awaitState { it.items.size > 100 && !it.isLoadingMore }
        viewModel.onIntent(LocalShelfIntent.LoadMore)
        awaitState { it.items.size > 200 && !it.isLoadingMore }
        if (viewModel.uiState.value.items.size < 310) {
            viewModel.onIntent(LocalShelfIntent.LoadMore)
        }
        awaitState { it.items.size == 310 && !it.isLoadingMore }
        assertFalse(viewModel.uiState.value.hasMore)
    }

    @Test
    fun `navigation intents build breadcrumbs and source root tiles`() = runBlocking {
        File(root, "sub/child").mkdirs()
        sourceRepository.update { LocalShelfSettings(sources = listOf(source), mode = LocalShelfMode.PATH, lastSourceId = source.id, lastPath = "sub") }
        dao.upsertAll(
            listOf(
                entry("sub", kind = LocalEntryKind.DIR),
                entry("sub/child", kind = LocalEntryKind.DIR, parentPath = "sub", depth = 2),
                entry("sub/child/book.txt", parentPath = "sub/child", depth = 3),
            ),
        )
        viewModel.onIntent(LocalShelfIntent.Initialize)
        awaitState { it.sources.isNotEmpty() && !it.isLoading }
        assertEquals("sub", viewModel.uiState.value.currentPath)
        assertTrue(viewModel.uiState.value.breadcrumbs.isNotEmpty())
        viewModel.onIntent(LocalShelfIntent.OpenEntry(item("sub/child", LocalEntryKind.DIR)))
        awaitState { it.currentPath == "sub/child" }
        assertEquals("sub/child", viewModel.uiState.value.currentPath)
        assertTrue(viewModel.uiState.value.breadcrumbs.any { it.label == "sub" })
        viewModel.onIntent(LocalShelfIntent.NavigateToCrumb(LocalShelfCrumb("测试源", source.id, "")))
        awaitState { it.currentPath == "" }
        viewModel.onIntent(LocalShelfIntent.OpenEntry(item("sub", LocalEntryKind.DIR)))
        awaitState { it.currentPath == "sub" }
        viewModel.onIntent(LocalShelfIntent.NavigateUp)
        awaitState { it.currentPath == "" }
        viewModel.onIntent(LocalShelfIntent.NavigateToRoot)
        awaitState { it.currentSourceId == null && it.mode == LocalShelfMode.PATH }
        viewModel.onIntent(LocalShelfIntent.NavigateToRoot)
        delay(50)
        viewModel.onIntent(LocalShelfIntent.OpenEntry(item("", LocalEntryKind.SOURCE)))
        awaitState { it.currentSourceId == source.id }
    }

    @Test
    fun `source management dialogs and toggles`() = runBlocking {
        val effects = collectEffects()
        viewModel.onIntent(LocalShelfIntent.ShowAddDialog(true))
        viewModel.onIntent(LocalShelfIntent.ShowSourcesSheet(true))
        viewModel.onIntent(LocalShelfIntent.ShowHelp(true))
        viewModel.onIntent(LocalShelfIntent.ShowItemActions(item("book.txt")))
        assertEquals(true, viewModel.uiState.value.showAddDialog)
        assertEquals(true, viewModel.uiState.value.showSourcesSheet)
        assertEquals(true, viewModel.uiState.value.showHelp)
        assertNotNull(viewModel.uiState.value.actionItem)
        viewModel.onIntent(LocalShelfIntent.DismissItemActions)
        assertNull(viewModel.uiState.value.actionItem)

        viewModel.onIntent(LocalShelfIntent.AddSource("", LocalSourceKind.FILE_PATH, true))
        awaitEffect(effects.first)
        viewModel.onIntent(LocalShelfIntent.AddSource("missing-path", LocalSourceKind.FILE_PATH, true))
        awaitEffect(effects.first) { it is LocalShelfEffect.Toast && effects.first.size > 1 }
        val otherRoot = File(root, "other").apply { mkdirs() }
        viewModel.onIntent(LocalShelfIntent.AddSource(otherRoot.absolutePath, LocalSourceKind.FILE_PATH, true, "新源"))
        awaitState { it.sources.isNotEmpty() }
        sourceRepository.addSource(source)
        viewModel.onIntent(LocalShelfIntent.AddSource(root.absolutePath, LocalSourceKind.FILE_PATH, true))
        delay(200)
        assertTrue(effects.first.size >= 2)

        viewModel.onIntent(LocalShelfIntent.SetMode(LocalShelfMode.PATH))
        delay(50)
        viewModel.onIntent(LocalShelfIntent.ToggleSourceEnabled(source.id, false))
        delay(50)
        assertFalse(sourceRepository.currentSettings.sources.first { it.id == source.id }.enabled)
        viewModel.onIntent(LocalShelfIntent.ToggleSourceEnabled(source.id, true))
        viewModel.onIntent(LocalShelfIntent.ToggleSourceRecursive(source.id, false))
        awaitEffect(effects.first) { it is LocalShelfEffect.Toast && effects.first.size >= 3 }
        viewModel.onIntent(LocalShelfIntent.ToggleSourceRecursive(source.id, true))
        viewModel.onIntent(LocalShelfIntent.RescanSource(source.id))
        viewModel.onIntent(LocalShelfIntent.RescanSource("missing"))
        viewModel.onIntent(LocalShelfIntent.ScanAllSources)
        viewModel.onIntent(LocalShelfIntent.PauseScan)
        viewModel.onIntent(LocalShelfIntent.ResumeScan)
        viewModel.onIntent(LocalShelfIntent.CancelScan)
        viewModel.onIntent(LocalShelfIntent.RelinkSource("missing", root.absolutePath, LocalSourceKind.FILE_PATH))
        viewModel.onIntent(LocalShelfIntent.RelinkSource(source.id, "missing-path", LocalSourceKind.FILE_PATH))
        awaitState { !it.isLoading }
        viewModel.onIntent(LocalShelfIntent.RelinkSource(source.id, root.absolutePath, LocalSourceKind.FILE_PATH))
        delay(150)
        viewModel.onIntent(LocalShelfIntent.RemoveSource(source.id))
        awaitState { it.sources.none { s -> s.id == source.id } }
        effects.second.cancel()
    }

    @Test
    fun `open entry add to shelf and archive intents`() = runBlocking {
        sourceRepository.addSource(source)
        dao.upsertAll(
            listOf(
                entry("book.txt"),
                entry("dir", kind = LocalEntryKind.DIR),
                entry("manga", kind = LocalEntryKind.MANGA_DIR),
            ),
        )
        File(root, "manga").mkdirs()
        val effects = collectEffects()
        viewModel.onIntent(LocalShelfIntent.Initialize)
        awaitState { it.items.isNotEmpty() && !it.isLoading }
        viewModel.onIntent(LocalShelfIntent.OpenEntry(item("book.txt")))
        awaitState { it.pendingOpenBook != null }
        assertTrue(viewModel.uiState.value.pendingOpenBook?.book?.name?.startsWith("book") == true)
        viewModel.onIntent(LocalShelfIntent.AcknowledgeOpenBook)
        assertNull(viewModel.uiState.value.pendingOpenBook)

        viewModel.onIntent(LocalShelfIntent.OpenEntry(item("missing.txt")))
        awaitEffect(effects.first) { it is LocalShelfEffect.Toast }
        viewModel.onIntent(LocalShelfIntent.OpenEntry(item("book.txt", sourceId = null)))
        viewModel.onIntent(LocalShelfIntent.OpenEntry(item("manga", LocalEntryKind.MANGA_DIR)))
        awaitState { it.pendingOpenBook != null }
        viewModel.onIntent(LocalShelfIntent.AcknowledgeOpenBook)
        viewModel.onIntent(LocalShelfIntent.OpenAsManga(item("book.txt")))
        viewModel.onIntent(LocalShelfIntent.OpenAsManga(item("dir", LocalEntryKind.DIR)))
        delay(150)
        viewModel.onIntent(LocalShelfIntent.OpenAsManga(item("missing-dir", LocalEntryKind.MANGA_DIR)))
        awaitState { !it.isLoading }

        viewModel.onIntent(LocalShelfIntent.AddToShelf(item("book.txt")))
        awaitState { !it.isLoading }
        viewModel.onIntent(LocalShelfIntent.AddToShelf(item("book.txt")))
        delay(100)
        viewModel.onIntent(LocalShelfIntent.AddToShelf(item("missing.txt")))
        awaitState { !it.isLoading }
        viewModel.onIntent(LocalShelfIntent.AddToShelf(item("book.txt", sourceId = null)))
        viewModel.onIntent(LocalShelfIntent.ShowItemActions(item("book.txt")))
        viewModel.onIntent(LocalShelfIntent.AddToShelf(viewModel.uiState.value.actionItem!!.copy(book = LocalShelfBookInfo("u", "n", "a", null, null, 0f))))
        effects.second.cancel()
    }

    @Test
    fun `archive actions and open with intents`() = runBlocking {
        val zip = File(root, "archive.zip")
        java.util.zip.ZipOutputStream(zip.outputStream()).use { z ->
            z.putNextEntry(java.util.zip.ZipEntry("a.txt"))
            z.write("第1章 内容\n正文".toByteArray())
            z.closeEntry()
        }
        File(root, "book.txt").writeText("第1章 内容\n正文")
        sourceRepository.addSource(source)
        dao.upsertAll(
            listOf(
                entry("archive.zip", kind = LocalEntryKind.ARCHIVE),
                entry("book.txt"),
            ),
        )
        val effects = collectEffects()
        viewModel.onIntent(LocalShelfIntent.Initialize)
        awaitState { it.items.isNotEmpty() && !it.isLoading }
        viewModel.onIntent(LocalShelfIntent.OpenEntry(item("archive.zip", LocalEntryKind.ARCHIVE)))
        awaitEffect(effects.first) { it is LocalShelfEffect.Toast }
        viewModel.onIntent(LocalShelfIntent.AddToShelf(item("archive.zip", LocalEntryKind.ARCHIVE)))
        delay(100)
        viewModel.onIntent(LocalShelfIntent.DismissArchiveChoice)
        viewModel.onIntent(LocalShelfIntent.OpenArchiveEntry(item("archive.zip", LocalEntryKind.ARCHIVE), "a.txt"))
        awaitState { !it.isLoading }
        viewModel.onIntent(LocalShelfIntent.AddArchiveEntryToShelf(item("archive.zip", LocalEntryKind.ARCHIVE), "a.txt"))
        awaitState { !it.isLoading }
        viewModel.onIntent(LocalShelfIntent.AddArchiveEntryToShelf(item("archive.zip", LocalEntryKind.ARCHIVE), "a.txt"))
        delay(100)

        viewModel.onIntent(LocalShelfIntent.OpenWith(item("book.txt")))
        awaitEffect(effects.first) { it is LocalShelfEffect.OpenFile }
        viewModel.onIntent(LocalShelfIntent.OpenWith(item("missing.txt")))
        awaitState { !it.isLoading }
        effects.second.cancel()
    }

    @Test
    fun `remove delete relink cleanup and relink picker intents`() = runBlocking {
        File(root, "book.txt").writeText("第1章 内容\n正文")
        val bookUrl = "file:///removed.txt"
        appFixture.database.bookDao.insert(Book(bookUrl = bookUrl, name = "removed"))
        sourceRepository.addSource(source)
        dao.upsertAll(
            listOf(
                entry("book.txt"),
                entry("missing.txt", isPresent = false),
                entry("target.txt", bookUrl = bookUrl),
            ),
        )
        File(root, "target.txt").writeText("第1章 目标\n正文")
        val effects = collectEffects()
        viewModel.onIntent(LocalShelfIntent.Initialize)
        awaitState { it.items.isNotEmpty() && !it.isLoading }

        val bookItem = item("book.txt", book = LocalShelfBookInfo("u", "n", "a", null, null, 0f))
        viewModel.onIntent(LocalShelfIntent.RemoveFromShelf(bookItem))
        awaitState { !it.isLoading }
        viewModel.onIntent(LocalShelfIntent.RemoveEntry(bookItem))
        assertNotNull(viewModel.uiState.value.removeTarget)
        viewModel.onIntent(LocalShelfIntent.ConfirmRemoveEntry)
        awaitState { it.removeTarget == null }
        viewModel.onIntent(LocalShelfIntent.RemoveEntry(item("book.txt")))
        awaitEffect(effects.first) { it is LocalShelfEffect.Toast }
        viewModel.onIntent(LocalShelfIntent.RemoveEntry(bookItem))
        viewModel.onIntent(LocalShelfIntent.DismissRemoveEntry)
        assertNull(viewModel.uiState.value.removeTarget)

        viewModel.onIntent(LocalShelfIntent.RequestDeleteFile(bookItem))
        assertNotNull(viewModel.uiState.value.deleteFileTarget)
        viewModel.onIntent(LocalShelfIntent.DismissDeleteFile)
        assertNull(viewModel.uiState.value.deleteFileTarget)
        viewModel.onIntent(LocalShelfIntent.RequestDeleteFile(bookItem))
        viewModel.onIntent(LocalShelfIntent.ConfirmDeleteFile)
        awaitState { !it.isLoading }
        viewModel.onIntent(LocalShelfIntent.RequestDeleteFile(item("missing.txt")))
        viewModel.onIntent(LocalShelfIntent.ConfirmDeleteFile)
        awaitState { !it.isLoading }
        viewModel.onIntent(LocalShelfIntent.RequestDeleteFile(item("book.txt", sourceId = null)))
        viewModel.onIntent(LocalShelfIntent.ConfirmDeleteFile)

        viewModel.onIntent(LocalShelfIntent.RequestCleanupMissing)
        awaitState { it.showCleanupDialog }
        assertTrue(viewModel.uiState.value.missingCount > 0)
        viewModel.onIntent(LocalShelfIntent.DismissCleanupDialog)
        assertFalse(viewModel.uiState.value.showCleanupDialog)
        viewModel.onIntent(LocalShelfIntent.RequestCleanupMissing)
        awaitState { it.showCleanupDialog }
        viewModel.onIntent(LocalShelfIntent.ConfirmCleanupMissing)
        awaitState { !it.showCleanupDialog && it.missingCount == 0 }
        viewModel.onIntent(LocalShelfIntent.RequestCleanupMissing)
        awaitEffect(effects.first) { it is LocalShelfEffect.Toast && effects.first.size >= 3 }

        viewModel.onIntent(LocalShelfIntent.RelinkEntry(item("book.txt")))
        awaitEffect(effects.first) { it is LocalShelfEffect.Toast }
        viewModel.onIntent(LocalShelfIntent.RelinkEntry(item("book.txt", sourceId = null)))
        viewModel.onIntent(LocalShelfIntent.RelinkEntry(item("book.txt", LocalEntryKind.DIR)))
        viewModel.onIntent(LocalShelfIntent.RelinkEntryTo(item("book.txt"), "content://missing"))
        awaitState { !it.isLoading }
        viewModel.onIntent(LocalShelfIntent.RelinkEntryTo(item("missing.txt"), "content://missing"))
        awaitState { !it.isLoading }
        viewModel.onIntent(LocalShelfIntent.RelinkEntryTo(item("book.txt", sourceId = null), "content://missing"))

        sourceRepository.updateSource(source.id) { it.copy(kind = LocalSourceKind.TREE_URI) }
        viewModel.onIntent(LocalShelfIntent.RelinkEntry(item("book.txt")))
        awaitEffect(effects.first) { it is LocalShelfEffect.PickRelinkTarget }
        viewModel.onIntent(LocalShelfIntent.RelinkEntryTo(item("book.txt"), "content://missing"))
        awaitState { !it.isLoading }
        effects.second.cancel()
    }

    @Test
    fun `scanner errors surface as toast and pause resume affect state`() = runBlocking {
        val badSource = LocalShelfSource(
            id = "bad",
            displayName = "坏源",
            location = File(root, "does-not-exist").absolutePath,
            kind = LocalSourceKind.FILE_PATH,
        )
        sourceRepository.update {
            LocalShelfSettings(
                sources = listOf(badSource),
                mode = LocalShelfMode.PATH,
                lastSourceId = badSource.id,
                lastPath = "dir",
            )
        }
        val effects = collectEffects()
        viewModel.onIntent(LocalShelfIntent.Initialize)
        awaitState { it.sources.isNotEmpty() && !it.isLoading }
        scanner.scanSource(badSource, restart = true)
        awaitState { it.scan?.error != null }
        awaitEffect(effects.first) { it is LocalShelfEffect.Toast }
        viewModel.onIntent(LocalShelfIntent.PauseScan)
        viewModel.onIntent(LocalShelfIntent.ResumeScan)
        viewModel.onIntent(LocalShelfIntent.CancelScan)
        effects.second.cancel()
    }
}
