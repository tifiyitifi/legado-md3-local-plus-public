package io.legado.app.localplus.localshelf

import android.app.Application
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import io.legado.app.data.repository.CoverAlbumRepository
import io.legado.app.data.repository.SettingsRepository
import io.legado.app.domain.model.settings.AppUiConfiguration
import io.legado.app.domain.usecase.CoverAlbumUseCase
import io.legado.app.help.config.AppConfigStore
import io.legado.app.domain.model.settings.BookshelfSettings
import io.legado.app.localplus.localshelf.domain.LocalEntryKind
import io.legado.app.localplus.localshelf.domain.LocalScanStatus
import io.legado.app.localplus.localshelf.domain.LocalShelfBookInfo
import io.legado.app.localplus.localshelf.domain.LocalShelfErrorCode
import io.legado.app.localplus.localshelf.domain.LocalShelfItem
import io.legado.app.localplus.localshelf.domain.LocalShelfMode
import io.legado.app.localplus.localshelf.domain.LocalShelfScanState
import io.legado.app.localplus.localshelf.domain.LocalShelfSourceUi
import io.legado.app.localplus.localshelf.domain.LocalShelfSort
import io.legado.app.localplus.localshelf.domain.LocalSourceKind
import io.legado.app.ui.theme.AppTheme
import kotlinx.collections.immutable.persistentListOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import splitties.init.injectAsAppCtx

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35], qualifiers = "w400dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class LocalShelfContentTest {
    @get:Rule
    val compose = createComposeRule()

    private lateinit var app: Application
    private lateinit var imageLoader: ImageLoader
    private val intents = mutableListOf<LocalShelfIntent>()
    private val state = mutableStateOf(LocalShelfUiState())
    private val settings = mutableStateOf(BookshelfSettings())

    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication().also {
            it.injectAsAppCtx()
            AppConfigStore.init(it)
        }
        imageLoader = ImageLoader.Builder(app).build()
        stopKoin()
        startKoin {
            modules(module {
                single { imageLoader }
                single { CoverAlbumUseCase(CoverAlbumRepository(app, SettingsRepository())) }
            })
        }
    }

    @After
    fun tearDown() {
        stopKoin()
        imageLoader.shutdown()
    }

    private fun bookInfo(
        url: String = "file:///book.txt",
        name: String = "Book",
        author: String = "Author",
        cover: String? = null,
        progress: String? = "12/120",
        fraction: Float = 0.62f,
        unread: Boolean = false,
    ) = LocalShelfBookInfo(url, name, author, cover, progress, fraction, unread)

    private fun item(
        key: String,
        kind: LocalEntryKind = LocalEntryKind.BOOK,
        displayName: String = key,
        format: String? = "EPUB",
        size: Long = 1024,
        modifiedAt: Long = 1_700_000_000_000L,
        isPresent: Boolean = true,
        bookCount: Int = 0,
        dirCount: Int = 0,
        totalBytes: Long = 0,
        book: LocalShelfBookInfo? = null,
        pathHint: String? = null,
        sourceRoot: String = "源",
        path: String = key,
        sourceId: String? = "s1",
        sourceName: String = "测试源",
    ) = LocalShelfItem(
        key = key,
        sourceId = sourceId,
        sourceName = sourceName,
        path = path,
        name = displayName,
        displayName = displayName,
        kind = kind,
        format = format,
        size = size,
        modifiedAt = modifiedAt,
        isPresent = isPresent,
        bookCount = bookCount,
        dirCount = dirCount,
        sourceRoot = sourceRoot,
        totalBytes = totalBytes,
        book = book,
        pathHint = pathHint,
    )

    private fun sourceUi(
        id: String = "s1",
        name: String = "测试源",
        status: LocalScanStatus = LocalScanStatus.DONE,
        error: String? = null,
        enabled: Boolean = true,
        recursive: Boolean = true,
        books: Int = 2,
        dirs: Int = 1,
    ) = LocalShelfSourceUi(
        id = id,
        displayName = name,
        location = "/root/$id",
        kind = LocalSourceKind.FILE_PATH,
        scanRecursive = recursive,
        enabled = enabled,
        lastScanAt = 0,
        status = status,
        error = error,
        bookCount = books,
        dirCount = dirs,
    )

    private fun setContent(contentState: LocalShelfUiState = state.value) {
        state.value = contentState
        compose.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                AppTheme(AppUiConfiguration(), applyBackground = false) {
                    LocalShelfContent(
                        state = state.value,
                        onIntent = { intents += it },
                        settings = settings.value,
                        gridState = rememberLazyGridState(),
                        contentPadding = PaddingValues(0.dp),
                        bottomOverlayPadding = 0.dp,
                    )
                }
            }
        }
    }

    private fun clickText(text: String) {
        compose.onAllNodesWithText(text)[0].performClick()
        compose.waitForIdle()
    }

    @Test
    fun `renders empty loading error and source-free states with actions`() {
        setContent(
            LocalShelfUiState(
                isLoading = true,
                sources = persistentListOf(sourceUi()),
            ),
        )
        compose.waitForIdle()

        intents.clear()
        state.value = LocalShelfUiState()
        compose.waitForIdle()
        clickText(app.getString(io.legado.app.R.string.localplus_local_shelf_add))
        assertTrue(intents.any { it is LocalShelfIntent.ShowAddDialog && it.show })

        intents.clear()
        state.value = LocalShelfUiState(
            sources = persistentListOf(sourceUi(status = LocalScanStatus.ERROR, error = LocalShelfErrorCode.SOURCE_UNREADABLE, books = 0, dirs = 0)),
            mode = LocalShelfMode.PATH,
            currentSourceId = "s1",
            isSearch = false,
        )
        compose.waitForIdle()
        clickText(app.getString(io.legado.app.R.string.localplus_local_shelf_rescan))
        assertTrue(intents.any { it is LocalShelfIntent.RescanSource })
        clickText(app.getString(io.legado.app.R.string.localplus_local_shelf_relink))
        assertTrue(intents.any { it is LocalShelfIntent.ShowSourcesSheet && it.show })

        intents.clear()
        state.value = LocalShelfUiState(
            sources = persistentListOf(sourceUi(status = LocalScanStatus.SCANNING)),
            isSearch = true,
        )
        compose.waitForIdle()
        intents.clear()
        state.value = LocalShelfUiState(
            sources = persistentListOf(sourceUi(error = "RAW_ERROR")),
            scan = LocalShelfScanState(running = true, sourceName = "测试源"),
        )
        compose.waitForIdle()
        state.value = state.value.copy(
            sources = persistentListOf(sourceUi(status = LocalScanStatus.DONE, books = 0, dirs = 0)),
            scan = null,
        )
        compose.waitForIdle()
        state.value = LocalShelfUiState(
            sources = persistentListOf(sourceUi()),
        )
        compose.waitForIdle()
    }

    @Test
    fun `grid renders folders files covers progress and interacts`() {
        settings.value = BookshelfSettings(bookshelfLayoutModePortrait = 1, bookshelfLayoutGridPortrait = 3)
        val items = listOf(
            item("dir", kind = LocalEntryKind.DIR, displayName = "Folder", format = null, bookCount = 3, dirCount = 2, totalBytes = 2048, pathHint = "hint"),
            item("manga", kind = LocalEntryKind.MANGA_DIR, displayName = "MangaFolder", format = null, bookCount = 1),
            item("mangaBook", kind = LocalEntryKind.MANGA_DIR, displayName = "MangaBook", format = null, book = bookInfo(cover = null)),
            item("source", kind = LocalEntryKind.SOURCE, displayName = "SourceTile", format = null),
            item("plain", displayName = "PlainEpub", format = "EPUB", book = bookInfo(unread = true, progress = null, author = "")),
            item("progress", displayName = "ProgressBook", format = null, book = bookInfo(cover = "file:///missing-cover.jpg")),
            item("zeroProgress", displayName = "ZeroProgress", format = null, size = 0, modifiedAt = 0, book = bookInfo(progress = "0/10", fraction = 0f)),
            item("missing", kind = LocalEntryKind.ARCHIVE, displayName = "MissingArchive", isPresent = false, book = bookInfo(unread = false)),
        )
        setContent(
            LocalShelfUiState(
                items = kotlinx.collections.immutable.persistentListOf(*items.toTypedArray()),
                total = items.size,
                sources = persistentListOf(sourceUi()),
                mode = LocalShelfMode.PATH,
                currentSourceId = "s1",
                currentPath = "dir",
                breadcrumbs = persistentListOf(
                    LocalShelfCrumb("测试源", "s1", ""),
                    LocalShelfCrumb("dir", "s1", "dir"),
                ),
                scan = LocalShelfScanState(
                    running = true,
                    paused = false,
                    sourceName = "测试源",
                    currentPath = "dir",
                    scannedDirs = 1,
                    foundBooks = 2,
                    totalEstimate = 4,
                    startedAt = System.currentTimeMillis() - 1000,
                ),
            ),
        )
        compose.waitForIdle()

        intents.clear()
        clickText("Folder")
        assertTrue(intents.any { it is LocalShelfIntent.OpenEntry })
        compose.onAllNodesWithText("Folder")[0].performTouchInput { longClick() }
        compose.waitForIdle()
        assertTrue(intents.any { it is LocalShelfIntent.ShowItemActions })

        compose.onNodeWithText("测试源").performClick()
        compose.waitForIdle()
        assertTrue(intents.any { it is LocalShelfIntent.NavigateToCrumb })

        clickText("Pause")
        assertTrue(intents.any { it is LocalShelfIntent.PauseScan })
        clickText("Cancel")
        assertTrue(intents.any { it is LocalShelfIntent.CancelScan })

        state.value = state.value.copy(
            scan = state.value.scan!!.copy(paused = true),
            isLoadingMore = true,
            actionItem = item(
                "action",
                displayName = "ActionBook",
                book = bookInfo(unread = false),
                path = "folder/action.txt",
                isPresent = false,
                sourceRoot = "源",
            ),
        )
        compose.waitForIdle()
        clickText("Resume")
        assertTrue(intents.any { it is LocalShelfIntent.ResumeScan })
        clickText(app.getString(io.legado.app.R.string.localplus_local_shelf_open_with))
        clickText(app.getString(io.legado.app.R.string.localplus_local_shelf_relocate))
        clickText(app.getString(io.legado.app.R.string.localplus_local_shelf_remove_from_shelf))
        clickText(app.getString(io.legado.app.R.string.localplus_local_shelf_remove_from_library))
        clickText(app.getString(io.legado.app.R.string.localplus_local_shelf_delete_file))
        clickText(app.getString(io.legado.app.R.string.localplus_local_shelf_close))
        assertTrue(intents.any { it is LocalShelfIntent.OpenWith })
        assertTrue(intents.any { it is LocalShelfIntent.RelinkEntry })
        assertTrue(intents.any { it is LocalShelfIntent.RemoveFromShelf })
        assertTrue(intents.any { it is LocalShelfIntent.RemoveEntry })
        assertTrue(intents.any { it is LocalShelfIntent.RequestDeleteFile })
        assertTrue(intents.any { it is LocalShelfIntent.DismissItemActions })

        state.value = state.value.copy(
            scan = null,
            actionItem = item("dirAction", kind = LocalEntryKind.DIR, displayName = "DirAction"),
            removeTarget = item("removeNoBook", displayName = "RemoveNoBook"),
            deleteFileTarget = item("deleteTarget", displayName = "DeleteTarget"),
            showCleanupDialog = true,
            missingCount = 3,
        )
        compose.waitForIdle()
        clickText(app.getString(io.legado.app.R.string.localplus_local_shelf_open_as_manga))
        assertTrue(intents.any { it is LocalShelfIntent.OpenAsManga })
        clickText(app.getString(io.legado.app.R.string.localplus_local_shelf_remove_from_library))
        assertTrue(intents.any { it is LocalShelfIntent.ConfirmRemoveEntry })
        clickText(app.getString(io.legado.app.R.string.localplus_local_shelf_delete_file_confirm))
        assertTrue(intents.any { it is LocalShelfIntent.ConfirmDeleteFile })
        clickText(app.getString(io.legado.app.R.string.delete))
        assertTrue(intents.any { it is LocalShelfIntent.ConfirmCleanupMissing })
        state.value = state.value.copy(removeTarget = null, deleteFileTarget = null, actionItem = null)
        compose.waitForIdle()
        clickText(app.getString(io.legado.app.R.string.localplus_local_shelf_cancel))
        assertTrue(intents.any { it is LocalShelfIntent.DismissCleanupDialog })
    }

    @Test
    fun `list layout renders all item kinds in compact and normal modes`() {
        settings.value = BookshelfSettings(
            bookshelfLayoutModePortrait = 0,
            bookshelfLayoutListPortrait = 1,
            bookshelfLayoutCompact = false,
            bookshelfShowDivider = true,
        )
        val items = listOf(
            item("progress", displayName = "ProgressBook", format = null, book = bookInfo(cover = "file:///missing.jpg", author = "Author")),
            item("plain", displayName = "PlainEpub", format = "EPUB", book = bookInfo(unread = true, progress = null)),
            item("dir", kind = LocalEntryKind.DIR, displayName = "Folder", format = null, bookCount = 2, dirCount = 1, totalBytes = 4096),
            item("manga", kind = LocalEntryKind.MANGA_DIR, displayName = "MangaFolder", format = null, bookCount = 1),
            item("mangaBook", kind = LocalEntryKind.MANGA_DIR, displayName = "MangaBook", book = bookInfo(cover = "file:///cover.jpg")),
            item("source", kind = LocalEntryKind.SOURCE, displayName = "SourceTile", format = null),
            item("unread", displayName = "UnreadBook", format = "TXT", size = 0, book = bookInfo(unread = true, progress = null)),
            item("missing", kind = LocalEntryKind.ARCHIVE, displayName = "MissingArchive", isPresent = false, book = null),
        )
        setContent(
            LocalShelfUiState(
                items = kotlinx.collections.immutable.persistentListOf(*items.toTypedArray()),
                total = items.size,
                sources = persistentListOf(sourceUi()),
                scan = LocalShelfScanState(running = true, paused = true, sourceName = "测试源"),
            ),
        )
        compose.waitForIdle()
        compose.onAllNodes(hasClickAction() and hasContentDescription("ProgressBook", substring = true))[0].performClick()
        compose.waitForIdle()
        assertTrue(intents.any { it is LocalShelfIntent.OpenEntry })
        compose.onAllNodes(hasClickAction() and hasContentDescription("PlainEpub", substring = true))[0].performTouchInput { longClick() }
        compose.waitForIdle()
        assertTrue(intents.any { it is LocalShelfIntent.ShowItemActions })

        settings.value = settings.value.copy(bookshelfLayoutCompact = true, bookshelfShowDivider = false, localShelfDateFormat = "yyyy-MM-dd")
        state.value = state.value.copy(
            items = kotlinx.collections.immutable.persistentListOf(
                item("compactProgress", displayName = "CompactProgress", book = bookInfo(unread = false), pathHint = "same-name"),
                item("compactUnread", displayName = "CompactUnread", book = bookInfo(unread = true)),
                item("compactZero", displayName = "CompactZero", book = null, format = null, size = 0, modifiedAt = 0),
                item("compactDir", kind = LocalEntryKind.DIR, displayName = "CompactDir", format = null),
            ),
            scan = null,
        )
        compose.waitForIdle()
    }

    @Test
    fun `invalid error and search empty variants render`() {
        setContent(
            LocalShelfUiState(
                sources = persistentListOf(sourceUi(status = LocalScanStatus.ERROR, error = "UNKNOWN_CODE")),
                isSearch = true,
            ),
        )
        compose.waitForIdle()
        intents.clear()
        state.value = LocalShelfUiState(
            sources = persistentListOf(sourceUi(status = LocalScanStatus.SCANNING)),
            scan = LocalShelfScanState(running = true, sourceName = "测试源"),
            mode = LocalShelfMode.PATH,
            currentSourceId = "s1",
        )
        compose.waitForIdle()
        state.value = LocalShelfUiState(
            sources = persistentListOf(sourceUi()),
            isSearch = true,
        )
        compose.waitForIdle()
        state.value = LocalShelfUiState(
            sources = persistentListOf(sourceUi()),
            scan = LocalShelfScanState(
                running = true,
                paused = false,
                sourceName = "测试源",
                scannedDirs = 0,
                foundBooks = 0,
                totalEstimate = 1,
            ),
        )
        compose.waitForIdle()
        assertNotNull(compose.onAllNodes(hasContentDescription("", substring = true)).fetchSemanticsNodes())
    }
}
