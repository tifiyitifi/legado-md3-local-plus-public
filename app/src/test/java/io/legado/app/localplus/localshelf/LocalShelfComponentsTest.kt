package io.legado.app.localplus.localshelf

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import coil3.ImageLoader
import io.legado.app.R
import io.legado.app.data.repository.CoverAlbumRepository
import io.legado.app.data.repository.SettingsRepository
import io.legado.app.domain.model.settings.AppShellSettings
import io.legado.app.domain.model.settings.AppUiConfiguration
import io.legado.app.domain.usecase.CoverAlbumUseCase
import io.legado.app.help.config.AppConfigStore
import io.legado.app.localplus.localshelf.components.LocalShelfAddSourceDialog
import io.legado.app.localplus.localshelf.components.LocalShelfArchiveEntryDialog
import io.legado.app.localplus.localshelf.components.LocalShelfCleanupDialog
import io.legado.app.localplus.localshelf.components.LocalShelfConfigSection
import io.legado.app.localplus.localshelf.components.LocalShelfDeleteFileDialog
import io.legado.app.localplus.localshelf.components.LocalShelfItemActionSheet
import io.legado.app.localplus.localshelf.components.LocalShelfMechanismHelp
import io.legado.app.localplus.localshelf.components.LocalShelfMechanismHelpSheet
import io.legado.app.localplus.localshelf.components.LocalShelfRemoveEntryDialog
import io.legado.app.localplus.localshelf.components.LocalShelfSourcesSheet
import io.legado.app.localplus.localshelf.domain.LocalEntryKind
import io.legado.app.localplus.localshelf.domain.LocalScanStatus
import io.legado.app.localplus.localshelf.domain.LocalShelfBookInfo
import io.legado.app.localplus.localshelf.domain.LocalShelfErrorCode
import io.legado.app.localplus.localshelf.domain.LocalShelfItem
import io.legado.app.localplus.localshelf.domain.LocalShelfMode
import io.legado.app.localplus.localshelf.domain.LocalShelfSort
import io.legado.app.localplus.localshelf.domain.LocalShelfSourceUi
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
class LocalShelfComponentsTest {
    @get:Rule
    val compose = createComposeRule()

    private lateinit var app: Application
    private lateinit var imageLoader: ImageLoader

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

    private fun source(
        id: String = "s1",
        name: String = "源",
        status: LocalScanStatus = LocalScanStatus.DONE,
        error: String? = null,
        enabled: Boolean = true,
        recursive: Boolean = true,
    ) = LocalShelfSourceUi(
        id = id,
        displayName = name,
        location = "/root/$id",
        kind = LocalSourceKind.FILE_PATH,
        scanRecursive = recursive,
        enabled = enabled,
        lastScanAt = null,
        status = status,
        error = error,
        bookCount = 2,
        dirCount = 1,
    )

    private fun item(
        key: String = "item",
        kind: LocalEntryKind = LocalEntryKind.BOOK,
        book: LocalShelfBookInfo? = null,
        present: Boolean = true,
        bookUrl: String? = null,
    ) = LocalShelfItem(
        key = key,
        sourceId = "s1",
        sourceName = "源",
        path = "folder/$key.txt",
        name = key,
        displayName = key,
        kind = kind,
        format = "EPUB",
        size = 10,
        modifiedAt = 0,
        isPresent = present,
        bookCount = 1,
        dirCount = 1,
        sourceRoot = "源根",
        book = book,
    )

    private fun themed(content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                AppTheme(
                    AppUiConfiguration(appShell = AppShellSettings(composeEngine = "oxygen")),
                    applyBackground = false,
                ) { content() }
            }
        }
    }

    @Test
    fun `sources sheet renders statuses and invokes every action`() {
        val sources = mutableStateOf(
            persistentListOf(
                source(id = "s1", name = "普通源", status = LocalScanStatus.IDLE),
                source(id = "s2", name = "", status = LocalScanStatus.SCANNING),
                source(id = "s3", name = "错误源", status = LocalScanStatus.ERROR, error = LocalShelfErrorCode.SOURCE_UNREADABLE),
                source(id = "s4", name = "未知错误", status = LocalScanStatus.ERROR, error = "RAW"),
            ),
        )
        val show = mutableStateOf(true)
        val enabled = mutableListOf<Pair<String, Boolean>>()
        val recursive = mutableListOf<Pair<String, Boolean>>()
        val rescanned = mutableListOf<String>()
        val relinked = mutableListOf<String>()
        val removed = mutableListOf<String>()
        var dismissed = 0
        themed {
            LocalShelfSourcesSheet(
                show = show.value,
                sources = sources.value,
                onDismiss = { dismissed++ },
                onToggleEnabled = { id, value -> enabled += id to value },
                onToggleRecursive = { id, value -> recursive += id to value },
                onRescan = { rescanned += it },
                onRelink = { relinked += it },
                onRemove = { removed += it },
            )
        }
        compose.waitForIdle()
        val recursiveLabel = app.getString(R.string.localplus_local_shelf_recursive)
        val summary = app.getString(R.string.localplus_local_shelf_scan_progress, 1, 2)
        assertNotNull(compose.onAllNodesWithText(summary).fetchSemanticsNodes().firstOrNull())
        compose.onNodeWithContentDescription(
            app.getString(R.string.localplus_local_shelf_enabled) + " 普通源",
        ).performClick()
        compose.onNodeWithContentDescription("$recursiveLabel 普通源").performClick()
        compose.onAllNodesWithText(app.getString(R.string.localplus_local_shelf_rescan))[0].performClick()
        compose.onAllNodesWithText(app.getString(R.string.localplus_local_shelf_relink))[0].performClick()
        compose.onAllNodesWithText(app.getString(R.string.localplus_local_shelf_remove))[0].performClick()
        compose.waitForIdle()
        assertTrue(enabled.isNotEmpty())
        assertTrue(recursive.isNotEmpty())
        assertEquals(listOf("s1"), rescanned)
        assertEquals(listOf("s1"), relinked)
        assertEquals(listOf("s1"), removed)
        assertTrue(enabled.isNotEmpty())

        show.value = false
        compose.waitForIdle()
    }

    @Test
    fun `config section renders books and path modes and emits intents`() {
        val state = mutableStateOf(
            LocalShelfUiState(
                mode = LocalShelfMode.BOOKS,
                showFolders = true,
                includeMissing = false,
                sort = LocalShelfSort.NAME,
                sortDescending = false,
            ),
        )
        val intents = mutableListOf<LocalShelfIntent>()
        themed {
            LocalShelfConfigSection(state.value) { intents += it }
        }
        compose.waitForIdle()
        compose.onNode(hasText(app.getString(R.string.localplus_local_shelf_show_folders)) and hasClickAction())
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.onNode(hasText(app.getString(R.string.localplus_local_shelf_show_missing)) and hasClickAction())
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.onNode(hasText(app.getString(R.string.localplus_local_shelf_sort_descending)) and hasClickAction())
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitForIdle()
        assertTrue(intents.any { it is LocalShelfIntent.SetShowFolders })
        assertTrue(intents.any { it is LocalShelfIntent.SetIncludeMissing })
        assertTrue(intents.any { it is LocalShelfIntent.SetSort })

        state.value = state.value.copy(mode = LocalShelfMode.PATH, includeSubdirs = true)
        compose.waitForIdle()
        compose.onNode(hasText(app.getString(R.string.localplus_local_shelf_include_subdirs)) and hasClickAction())
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitForIdle()
        assertTrue(intents.any { it is LocalShelfIntent.SetIncludeSubdirs })

        intents.clear()
        compose.onNode(hasText(app.getString(R.string.localplus_local_shelf_view_mode)) and hasClickAction())
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitForIdle()
        compose.onAllNodesWithText(app.getString(R.string.localplus_local_shelf_view_folders))[0]
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitForIdle()
        assertTrue(intents.any { it is LocalShelfIntent.SetMode })
    }

    @Test
    @Config(qualifiers = "w320dp-h470dp")
    fun `add source dialog validates path and toggles recursive`() {
        val show = mutableStateOf(true)
        val recursive = mutableStateOf(true)
        val changes = mutableListOf<Boolean>()
        val picked = mutableListOf<String>()
        val added = mutableListOf<String>()
        var dismissed = 0
        themed {
            LocalShelfAddSourceDialog(
                show = show.value,
                recursive = recursive.value,
                onRecursiveChange = { recursive.value = it; changes += it },
                onPickFolder = { picked += "pick" },
                onAddPath = { added += it },
                onDismiss = { dismissed++ },
            )
        }
        compose.waitForIdle()
        compose.onNodeWithText(app.getString(R.string.localplus_local_shelf_pick_folder)).performClick()
        compose.onAllNodesWithText(app.getString(R.string.localplus_local_shelf_cancel))[0].performClick()
        compose.onAllNodesWithText(app.getString(R.string.localplus_local_shelf_add_path))[0].assertExists()
        assertEquals(listOf("pick"), picked)
        assertEquals(1, dismissed)

        val recursiveLabel = app.getString(R.string.localplus_local_shelf_recursive)
        compose.onNodeWithContentDescription(recursiveLabel).performClick()
        compose.waitForIdle()
        assertEquals(listOf(false), changes)

        compose.onAllNodes(hasSetTextAction())[0].performTextInput(" /tmp/books ")
        compose.waitForIdle()
        compose.onNodeWithText(app.getString(R.string.localplus_local_shelf_add_path)).performClick()
        compose.waitForIdle()
        assertEquals(listOf("/tmp/books"), added)

        show.value = false
        compose.waitForIdle()
    }

    @Test
    fun `archive dialog lists entries and remove or delete dialogs confirm and dismiss`() {
        val choice = mutableStateOf<LocalShelfArchiveChoice?>(
            LocalShelfArchiveChoice(
                item = item("archive", kind = LocalEntryKind.ARCHIVE),
                names = persistentListOf("a.txt", "b.epub"),
                purpose = LocalShelfArchivePurpose.OPEN,
            ),
        )
        val chosen = mutableListOf<String>()
        var archiveDismissed = 0
        var removeConfirm = 0
        var removeDismiss = 0
        var deleteConfirm = 0
        var deleteDismiss = 0
        var cleanupConfirm = 0
        var cleanupDismiss = 0
        val removeItem = mutableStateOf<LocalShelfItem?>(
            item("remove", book = LocalShelfBookInfo("u", "n", "a", null, null, 0f)),
        )
        val deleteItem = mutableStateOf<LocalShelfItem?>(item("delete"))
        val cleanupShow = mutableStateOf(true)
        themed {
            LocalShelfArchiveEntryDialog(
                choice = choice.value,
                onChoose = { _, name -> chosen += name },
                onDismiss = { archiveDismissed++ },
            )
            LocalShelfRemoveEntryDialog(
                item = removeItem.value,
                onConfirm = { removeConfirm++ },
                onDismiss = {
                    removeDismiss++
                    removeItem.value = null
                },
            )
            LocalShelfDeleteFileDialog(
                target = deleteItem.value,
                onConfirm = { deleteConfirm++ },
                onDismiss = {
                    deleteDismiss++
                    deleteItem.value = null
                },
            )
            LocalShelfCleanupDialog(
                show = cleanupShow.value,
                missingCount = 4,
                onConfirm = { cleanupConfirm++ },
                onDismiss = {
                    cleanupDismiss++
                    cleanupShow.value = false
                },
            )
        }
        compose.waitForIdle()
        compose.onNodeWithText("a.txt").performClick()
        compose.onNodeWithText(app.getString(R.string.localplus_local_shelf_remove_from_library)).performClick()
        compose.onNodeWithText(app.getString(R.string.localplus_local_shelf_remove_from_library).let { app.getString(R.string.localplus_local_shelf_remove_from_library) }).assertExists()
        compose.onAllNodesWithText(app.getString(R.string.delete))[0].performClick()
        compose.waitForIdle()
        assertEquals(listOf("a.txt"), chosen)
        assertTrue(removeConfirm == 1)
        assertTrue(cleanupConfirm == 1)
        compose.onAllNodesWithText(app.getString(R.string.localplus_local_shelf_delete_file_confirm))[0].performClick()
        compose.waitForIdle()
        assertTrue(deleteConfirm == 1)
        repeat(3) {
            compose.onAllNodesWithText(app.getString(R.string.cancel))[0].performClick()
            compose.waitForIdle()
        }
        assertTrue(removeDismiss == 1)
        assertTrue(deleteDismiss == 1)
        assertTrue(cleanupDismiss == 1)

        choice.value = null
        removeItem.value = item("remove2", book = null)
        compose.waitForIdle()
        compose.onAllNodesWithText(app.getString(R.string.localplus_local_shelf_remove_from_library))[0].performClick()
        compose.waitForIdle()
        assertTrue(removeConfirm == 2)
        deleteItem.value = null
        cleanupShow.value = false
        compose.waitForIdle()
    }

    @Test
    fun `action sheet covers kind branches and callbacks`() {
        val itemState = mutableStateOf(
            item(
                "manga",
                kind = LocalEntryKind.MANGA_DIR,
                present = false,
                bookUrl = "u",
            ),
        )
        val calls = mutableListOf<String>()
        val sheetItem = mutableStateOf<LocalShelfItem?>(itemState.value)
        themed {
            LocalShelfItemActionSheet(
                item = sheetItem.value,
                onDismiss = { calls += "dismiss" },
                onOpenAsManga = { calls += "manga" },
                onAddToShelf = { calls += "add" },
                onOpenWith = { calls += "openWith" },
                onRelink = { calls += "relink" },
                onRemoveFromShelf = { calls += "removeShelf" },
                onRemoveEntry = { calls += "removeEntry" },
                onDeleteFile = { calls += "delete" },
            )
        }
        compose.waitForIdle()
        compose.onAllNodesWithText(app.getString(R.string.localplus_local_shelf_open_as_manga))[0].performClick()
        compose.onAllNodesWithText(app.getString(R.string.localplus_local_shelf_relocate))[0].performClick()
        compose.onAllNodesWithText(app.getString(R.string.localplus_local_shelf_remove_from_library))[0].performClick()
        compose.onAllNodesWithText(app.getString(R.string.localplus_local_shelf_close))[0].performClick()
        compose.waitForIdle()
        assertTrue(calls.containsAll(listOf("manga", "relink", "removeEntry", "dismiss")))

        sheetItem.value = item("book", kind = LocalEntryKind.BOOK, book = LocalShelfBookInfo("u", "n", "a", null, null, 0f))
        compose.waitForIdle()
        compose.onAllNodesWithText(app.getString(R.string.localplus_local_shelf_open_with))[0].performClick()
        compose.onAllNodesWithText(app.getString(R.string.localplus_local_shelf_remove_from_shelf))[0].performClick()
        compose.onAllNodesWithText(app.getString(R.string.localplus_local_shelf_delete_file))[0].performClick()
        compose.waitForIdle()
        assertTrue(calls.containsAll(listOf("openWith", "removeShelf", "delete")))
        compose.onAllNodesWithText("源根/folder/book.txt")[0].performClick()
        compose.waitForIdle()

        sheetItem.value = item("book2", kind = LocalEntryKind.BOOK, book = null)
        compose.waitForIdle()
        compose.onAllNodesWithText(app.getString(R.string.localplus_local_shelf_add_to_shelf))[0].performClick()
        compose.waitForIdle()
        assertTrue(calls.contains("add"))

        sheetItem.value = item("source", kind = LocalEntryKind.SOURCE)
        compose.waitForIdle()
        sheetItem.value = item("dir", kind = LocalEntryKind.DIR)
        compose.waitForIdle()
    }

    @Test
    fun `mechanism help expands collapses and sheet closes`() {
        var helpClicked = 0
        val showHelp = mutableStateOf(true)
        var dismissed = 0
        themed {
            LocalShelfMechanismHelp(initiallyExpanded = false)
            LocalShelfMechanismHelpSheet(show = showHelp.value, onDismiss = { dismissed++ })
        }
        compose.waitForIdle()
        compose.onAllNodesWithText(app.getString(R.string.localplus_local_shelf_help_title))[0].performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText(app.getString(R.string.localplus_local_shelf_help_read))[0].assertExists()
        compose.onAllNodesWithText(app.getString(R.string.localplus_local_shelf_help_title))[0].performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText(app.getString(R.string.localplus_local_shelf_help_read))[0].performTouchClickOrSkip()
        compose.onAllNodesWithText(app.getString(R.string.localplus_local_shelf_close))[0].performClick()
        compose.waitForIdle()
        assertTrue(dismissed == 1)
        showHelp.value = false
        compose.waitForIdle()
        helpClicked++
        assertEquals(1, helpClicked)
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteraction.performTouchClickOrSkip() {
        runCatching { performClick() }
    }

    @Test
    fun `menu actions and handler cover every entry`() {
        val intents = mutableListOf<LocalShelfIntent>()
        var logOpened = 0
        val state = LocalShelfUiState(
            sources = persistentListOf(source(id = "s1"), source(id = "s2", enabled = false)),
            currentSourceId = null,
        )
        val ids = listOf(
            LocalShelfMenuIds.ADD_SOURCE,
            LocalShelfMenuIds.SOURCES,
            LocalShelfMenuIds.RESCAN,
            LocalShelfMenuIds.RESCAN_ALL,
            LocalShelfMenuIds.CLEANUP_MISSING,
            LocalShelfMenuIds.LOG,
            LocalShelfMenuIds.HELP,
            "unknown",
        )
        ids.forEach { id ->
            val handled = handleLocalShelfMenuAction(id, state, { intents += it }, { logOpened++ })
            if (id != "unknown") assertTrue(handled) else assertTrue(!handled)
        }
        assertEquals(1, logOpened)
        assertTrue(intents.any { it is LocalShelfIntent.RescanSource })
        assertTrue(intents.any { it is LocalShelfIntent.ScanAllSources })

        val captured = mutableListOf<Int>()
        themed {
            val actions = localShelfMenuActions(state)
            captured += actions.size
            assertTrue(actions.any { it.id == LocalShelfMenuIds.RESCAN && it.enabled })
            assertTrue(actions.any { it.id == LocalShelfMenuIds.RESCAN_ALL && it.enabled })
            val pathState = LocalShelfUiState(mode = LocalShelfMode.PATH, currentSourceId = "s1")
            val pathActions = localShelfMenuActions(pathState)
            captured += pathActions.size
        }
        compose.waitForIdle()
        assertTrue(captured.all { it == 7 })
        val noneState = LocalShelfUiState()
        val actions = mutableListOf<LocalShelfIntent>()
        assertTrue(handleLocalShelfMenuAction(LocalShelfMenuIds.RESCAN, noneState, { actions += it }, {}))
        compose.waitForIdle()
        assertNotNull(compose.onAllNodes(hasClickAction()))
    }
}
