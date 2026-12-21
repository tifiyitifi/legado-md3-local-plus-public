package io.legado.app.localplus.localshelf

import android.app.Application
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.legado.app.R
import io.legado.app.data.entities.Book
import io.legado.app.help.book.BookLocation
import io.legado.app.localplus.localshelf.data.LocalShelfEntry
import io.legado.app.localplus.localshelf.data.LocalShelfRepository
import io.legado.app.localplus.localshelf.data.LocalShelfSaf
import io.legado.app.localplus.localshelf.data.LocalShelfScanner
import io.legado.app.localplus.localshelf.domain.LocalEntryKind
import io.legado.app.localplus.localshelf.domain.LocalShelfErrorText
import io.legado.app.localplus.localshelf.domain.LocalShelfItem
import io.legado.app.localplus.localshelf.domain.LocalShelfMode
import io.legado.app.localplus.localshelf.domain.LocalShelfPath
import io.legado.app.localplus.localshelf.domain.LocalShelfPathHints
import io.legado.app.localplus.localshelf.domain.LocalShelfQuerySpec
import io.legado.app.localplus.localshelf.domain.LocalShelfRefreshPolicy
import io.legado.app.localplus.localshelf.domain.LocalShelfSort
import io.legado.app.localplus.localshelf.domain.LocalShelfSource
import io.legado.app.localplus.localshelf.domain.LocalShelfSourceUi
import io.legado.app.localplus.localshelf.domain.LocalSourceKind
import io.legado.app.localplus.localshelf.settings.LocalShelfSourceRepository
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(FlowPreview::class)
class LocalShelfViewModel(
    private val application: Application,
    private val repository: LocalShelfRepository,
    private val sourceRepository: LocalShelfSourceRepository,
    private val scanner: LocalShelfScanner,
) : ViewModel() {

    private val _state = MutableStateFlow(LocalShelfUiState())
    val uiState: StateFlow<LocalShelfUiState> = _state.asStateFlow()

    private val _effects = MutableSharedFlow<LocalShelfEffect>(extraBufferCapacity = 16)
    val effects: SharedFlow<LocalShelfEffect> = _effects.asSharedFlow()

    private var reloadJob: Job? = null
    private var reloadJobSpec: LocalShelfQuerySpec? = null
    private var reloadGeneration = 0
    /** 同一规格的刷新在飞行中时只记一次，结束后补跑；null 表示没有待刷新。 */
    private var pendingPreserve: Boolean? = null
    private var lastLoadedSpec: LocalShelfQuerySpec? = null
    private var loadMoreJob: Job? = null
    private var searchJob: Job? = null
    private var lastScanError: String? = null
    private var initialized = false
    private val actionGate = LocalShelfActionGate()

    /** 压缩包加入书架时，门闩要一直持有到条目选择弹层被选择或取消。 */
    private var pendingArchiveAddKey: String? = null

    init {
        viewModelScope.launch {
            sourceRepository.settings.collect { settings ->
                val sourceUi = withContext(Dispatchers.IO) {
                    settings.sources.map { source ->
                        val (books, dirs) = repository.sourceCounts(source.id)
                        source.toUi(books, dirs)
                    }.toImmutableList()
                }
                _state.update {
                    it.copy(
                        sources = sourceUi,
                        mode = settings.mode,
                        includeSubdirs = settings.includeSubdirs,
                        showFolders = settings.showFolders,
                        includeMissing = settings.includeMissing,
                        sort = settings.sort,
                        sortDescending = settings.sortDescending,
                    )
                }
                reload(preserveFromState())
            }
        }
        viewModelScope.launch {
            scanner.state.collect { scan ->
                _state.update { it.copy(scan = scan.takeIf { s -> s.running || s.error != null }) }
                if (scan.running) {
                    lastScanError = null
                } else if (!scan.error.isNullOrBlank() && scan.error != lastScanError) {
                    lastScanError = scan.error
                    _effects.tryEmit(LocalShelfEffect.Toast(localizedError(scan.error)))
                }
            }
        }
        viewModelScope.launch {
            scanner.state
                .map { it.version }
                .distinctUntilChanged()
                .debounce(300)
                .collect { reload(preserveFromState()) }
        }
    }

    fun onIntent(intent: LocalShelfIntent) {
        when (intent) {
            LocalShelfIntent.Initialize -> initialize()
            LocalShelfIntent.Reload -> reload()
            LocalShelfIntent.LoadMore -> loadMore()
            is LocalShelfIntent.SetMode -> setMode(intent.mode)
            is LocalShelfIntent.SetIncludeSubdirs -> {
                sourceRepository.setIncludeSubdirs(intent.value)
                _state.update { it.copy(includeSubdirs = intent.value) }
                reload()
            }

            is LocalShelfIntent.SetShowFolders -> {
                sourceRepository.setShowFolders(intent.value)
                _state.update { it.copy(showFolders = intent.value) }
                reload()
            }

            is LocalShelfIntent.SetIncludeMissing -> {
                sourceRepository.setIncludeMissing(intent.value)
                _state.update { it.copy(includeMissing = intent.value) }
                reload()
            }

            is LocalShelfIntent.SetSort -> {
                sourceRepository.setSort(intent.sort, intent.descending)
                _state.update { it.copy(sort = intent.sort, sortDescending = intent.descending) }
                reload()
            }

            is LocalShelfIntent.SetSearchKey -> {
                _state.update { it.copy(searchKey = intent.value) }
                searchJob?.cancel()
                searchJob = viewModelScope.launch {
                    delay(250)
                    reload()
                }
            }

            is LocalShelfIntent.SetSearchActive -> {
                _state.update { it.copy(isSearch = intent.active, searchKey = if (intent.active) it.searchKey else "") }
                reload()
            }

            is LocalShelfIntent.AddSource -> addSource(intent)
            is LocalShelfIntent.RelinkSource -> relinkSource(intent)
            is LocalShelfIntent.OpenEntry -> openEntry(intent.item)
            is LocalShelfIntent.OpenAsManga -> openAsManga(intent.item)
            LocalShelfIntent.AcknowledgeOpenBook -> _state.update { it.acknowledgeOpenBook() }
            is LocalShelfIntent.AddToShelf -> addToShelf(intent.item)
            is LocalShelfIntent.OpenArchiveEntry -> openArchiveEntry(intent.item, intent.name)
            is LocalShelfIntent.AddArchiveEntryToShelf ->
                addArchiveEntryToShelf(intent.item, intent.name)

            LocalShelfIntent.DismissArchiveChoice -> {
                pendingArchiveAddKey?.let { actionGate.finish(it) }
                pendingArchiveAddKey = null
                _state.update { it.copy(archiveChoice = null) }
            }
            is LocalShelfIntent.RescanSource -> rescan(intent.sourceId)
            is LocalShelfIntent.ToggleSourceEnabled -> toggleSourceEnabled(intent.sourceId, intent.enabled)
            is LocalShelfIntent.ToggleSourceRecursive -> toggleSourceRecursive(intent.sourceId, intent.recursive)
            is LocalShelfIntent.RemoveSource -> removeSource(intent.sourceId)
            LocalShelfIntent.NavigateUp -> navigateUp()
            LocalShelfIntent.NavigateToRoot -> navigateToRoot()
            is LocalShelfIntent.NavigateToCrumb -> navigateTo(intent.crumb.sourceId, intent.crumb.path)
            LocalShelfIntent.CancelScan -> scanner.cancel()
            LocalShelfIntent.PauseScan -> scanner.pause()
            LocalShelfIntent.ResumeScan -> scanner.resume()
            LocalShelfIntent.ScanAllSources -> scanAllSources()
            is LocalShelfIntent.ShowAddDialog -> _state.update { it.copy(showAddDialog = intent.show) }
            is LocalShelfIntent.ShowSourcesSheet -> _state.update { it.copy(showSourcesSheet = intent.show) }
            is LocalShelfIntent.ShowHelp -> _state.update { it.copy(showHelp = intent.show) }
            is LocalShelfIntent.ShowItemActions -> _state.update { it.copy(actionItem = intent.item) }
            LocalShelfIntent.DismissItemActions -> _state.update { it.copy(actionItem = null) }
            is LocalShelfIntent.RelinkEntry -> requestRelink(intent.item)
            is LocalShelfIntent.RelinkEntryTo -> relinkEntryTo(intent.item, intent.uri)
            is LocalShelfIntent.RemoveFromShelf -> removeFromShelf(intent.item)
            is LocalShelfIntent.RemoveEntry -> requestRemoveEntry(intent.item)
            LocalShelfIntent.ConfirmRemoveEntry -> confirmRemoveEntry()
            LocalShelfIntent.DismissRemoveEntry -> _state.update { it.copy(removeTarget = null) }
            LocalShelfIntent.RequestCleanupMissing -> requestCleanup()
            LocalShelfIntent.ConfirmCleanupMissing -> confirmCleanup()
            LocalShelfIntent.DismissCleanupDialog -> _state.update { it.copy(showCleanupDialog = false) }
            is LocalShelfIntent.OpenWith -> openWith(intent.item)
            is LocalShelfIntent.RequestDeleteFile -> requestDeleteFile(intent.item)
            LocalShelfIntent.ConfirmDeleteFile -> confirmDeleteFile()
            LocalShelfIntent.DismissDeleteFile -> _state.update { it.copy(deleteFileTarget = null) }
        }
    }

    private fun initialize() {
        if (initialized) {
            // 从阅读页返回书架时宿主会重新组合；保留当前分页刷新，才能看到
            // 阅读页里删掉的本地书库条目已经消失或退回未打开。
            viewModelScope.launch {
                refreshSourceUi()
                reload(preserveFromState())
            }
            return
        }
        initialized = true
        val settings = sourceRepository.currentSettings
        val sourceIds = settings.sources.map { it.id }.toSet()
        val restoredSource = settings.lastSourceId?.takeIf { it in sourceIds }
        _state.update {
            it.copy(
                mode = settings.mode,
                includeSubdirs = settings.includeSubdirs,
                showFolders = settings.showFolders,
                includeMissing = settings.includeMissing,
                sort = settings.sort,
                sortDescending = settings.sortDescending,
                currentSourceId = if (settings.mode == LocalShelfMode.PATH) restoredSource else null,
                currentPath = if (settings.mode == LocalShelfMode.PATH && restoredSource != null) {
                    LocalShelfPath.normalize(settings.lastPath)
                } else {
                    ""
                },
            )
        }
        reload()
        // 进程被杀时源会停在 SCANNING；重新进入本地书库时恢复一次。
        settings.sources
            .firstOrNull { it.enabled && it.lastScanStatus == io.legado.app.localplus.localshelf.domain.LocalScanStatus.SCANNING }
            ?.let { scanner.scanSource(it) }
        // 上次扫描把索引标成失效后，启动时不会重列 DONE 源，界面会一直空着。
        // 进入时补一次单层列表：成功即可复活旧行，失败则由扫描器给出明确错误。
        if (settings.mode == LocalShelfMode.PATH) {
            settings.sources
                .firstOrNull { it.id == restoredSource && it.enabled }
                ?.let { scanner.syncDirectory(it, LocalShelfPath.normalize(settings.lastPath)) }
        }
    }

    /** 重新统计源 tile 的书/目录数量；删除或退回未打开后空状态提示也依赖它。 */
    private suspend fun refreshSourceUi() {
        val settings = sourceRepository.currentSettings
        val sourceUi = withContext(Dispatchers.IO) {
            settings.sources.map { source ->
                val (books, dirs) = repository.sourceCounts(source.id)
                source.toUi(books, dirs)
            }.toImmutableList()
        }
        _state.update { it.copy(sources = sourceUi) }
    }

    private fun reload(preservePage: Boolean = false) {
        val spec = baseSpec()
        val active = reloadJob
        if (active != null && active.isActive && reloadJobSpec == spec) {
            // 扫描进度会连续触发刷新；同规格查询在跑时只记一次，不再反复取消重启。
            pendingPreserve = (pendingPreserve ?: true) && preservePage
            return
        }
        active?.cancel()
        pendingPreserve = null
        val generation = ++reloadGeneration
        reloadJobSpec = spec
        loadMoreJob?.cancel()
        reloadJob = viewModelScope.launch {
            _state.update { it.copy(isLoading = true, isLoadingMore = false) }
            try {
                reloadNow(spec, preservePage)
            } catch (e: CancellationException) {
                // 用户切目录或规格变化时取消旧查询是正常流程，不是错误。
                throw e
            } catch (e: Throwable) {
                _state.update { it.copy(isLoading = false, isLoadingMore = false) }
                _effects.tryEmit(
                    LocalShelfEffect.Toast(
                        failureMessage(e, R.string.localplus_local_shelf_load_failed),
                    ),
                )
            } finally {
                if (generation == reloadGeneration) {
                    reloadJob = null
                    reloadJobSpec = null
                    val pending = pendingPreserve
                    pendingPreserve = null
                    if (pending != null) reload(pending)
                }
            }
        }
    }

    private fun baseSpec(): LocalShelfQuerySpec =
        _state.value.toSpec(sourceRepository.currentSettings.sources.filter { it.enabled })
            .copy(page = 0, pageSize = 0)

    private fun preserveFromState(): Boolean =
        LocalShelfRefreshPolicy.shouldPreservePage(lastLoadedSpec, baseSpec())

    private suspend fun reloadNow(spec: LocalShelfQuerySpec, preservePage: Boolean) {
        val state = _state.value
        val allSources = sourceRepository.currentSettings.sources
        val currentSource = state.currentSourceId?.let { id -> allSources.firstOrNull { it.id == id } }
        if (state.mode == LocalShelfMode.PATH &&
            (state.currentSourceId == null || currentSource == null || !currentSource.enabled)
        ) {
            if (state.currentSourceId != null) {
                _state.update { it.copy(currentSourceId = null, currentPath = "") }
            }
            val items = state.sources.filter { it.enabled }.map { it.toItem() }
            _state.update {
                it.copy(
                    items = items.toImmutableList().withPathHints(),
                    total = items.size,
                    page = 0,
                    pageSize = items.size.coerceAtLeast(1),
                    isLoading = false,
                    isLoadingMore = false,
                    breadcrumbs = persistentListOf(),
                )
            }
            lastLoadedSpec = spec
            return
        }

        val count = repository.count(spec)
        val pageSize = if (count <= EAGER_LIMIT) count.coerceAtLeast(1) else PAGE_SIZE
        val pages = LocalShelfRefreshPolicy.pagesToLoad(state.page, preservePage)
        val page = repository.page(spec.copy(page = 0, pageSize = pageSize * pages), allSources)
        val contextPath = if (state.mode == LocalShelfMode.PATH) state.currentPath else ""
        _state.update {
            it.copy(
                items = page.items.toImmutableList().withPathHints(contextPath),
                // 与 items 使用同一次事务查询得到的 total，避免扫描写入落在 count 与
                // page 之间导致 hasMore / 分页判断互相矛盾。
                total = page.total,
                page = pages - 1,
                pageSize = pageSize,
                isLoading = false,
                isLoadingMore = false,
                breadcrumbs = breadcrumbs(allSources, it.currentSourceId, it.currentPath),
            )
        }
        lastLoadedSpec = spec
    }

    private fun loadMore() {
        val state = _state.value
        if (!state.hasMore || state.isLoading || state.isLoadingMore) return
        val nextPage = state.page + 1
        val pageSize = state.pageSize
        _state.update { it.copy(isLoadingMore = true) }
        loadMoreJob?.cancel()
        loadMoreJob = viewModelScope.launch {
            try {
                val allSources = sourceRepository.currentSettings.sources
                val spec = _state.value.toSpec(allSources.filter { it.enabled })
                    .copy(page = nextPage, pageSize = pageSize)
                val page = repository.page(spec, allSources)
                val contextPath =
                    if (_state.value.mode == LocalShelfMode.PATH) _state.value.currentPath else ""
                _state.update {
                    val merged = (it.items + page.items).toImmutableList().withPathHints(contextPath)
                    it.copy(
                        items = merged,
                        page = nextPage,
                        isLoadingMore = false,
                        // 扫描可能在翻页期间改变总数；沿用旧 total 会让 hasMore 判断
                        // 永远基于过期快照，新增项无法继续加载或删除后重复加载。
                        total = page.total,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.update { it.copy(isLoadingMore = false) }
                _effects.tryEmit(
                    LocalShelfEffect.Toast(
                        failureMessage(e, R.string.localplus_local_shelf_load_more_failed),
                    ),
                )
            }
        }
    }

    private fun setMode(mode: LocalShelfMode) {
        sourceRepository.setMode(mode)
        val settings = sourceRepository.currentSettings
        val restoredSource = settings.lastSourceId?.takeIf { id -> settings.sources.any { it.id == id } }
        _state.update {
            it.copy(
                mode = mode,
                currentSourceId = if (mode == LocalShelfMode.PATH) restoredSource else null,
                currentPath = if (mode == LocalShelfMode.PATH && restoredSource != null) {
                    LocalShelfPath.normalize(settings.lastPath)
                } else {
                    ""
                },
            )
        }
        reload()
    }

    private fun addSource(intent: LocalShelfIntent.AddSource) {
        val location = intent.location.trim()
        if (location.isEmpty()) {
            _effects.tryEmit(
                LocalShelfEffect.Toast(
                    application.getString(R.string.localplus_local_shelf_path_empty),
                ),
            )
            return
        }
        viewModelScope.launch {
            val source = LocalShelfSource(
                displayName = intent.displayName.orEmpty(),
                location = location,
                kind = intent.kind,
                scanRecursive = intent.scanRecursive,
            )
            val root = withContext(Dispatchers.IO) { LocalShelfSaf.root(source) }
            if (root == null) {
                _effects.emit(
                    LocalShelfEffect.Toast(
                        application.getString(R.string.localplus_local_shelf_folder_unreadable),
                    ),
                )
                return@launch
            }
            val existing = sourceRepository.currentSettings.sources.firstOrNull {
                it.kind == source.kind && it.location == location
            }
            if (existing != null) {
                _state.update {
                    it.copy(
                        showAddDialog = false,
                        currentSourceId = if (it.mode == LocalShelfMode.PATH) existing.id else it.currentSourceId,
                        currentPath = if (it.mode == LocalShelfMode.PATH) "" else it.currentPath,
                    )
                }
                _effects.emit(
                    LocalShelfEffect.Toast(
                        application.getString(R.string.localplus_local_shelf_source_duplicate),
                    ),
                )
                reload()
                return@launch
            }
            val finalSource = source.copy(displayName = source.displayName.ifBlank { root.name })
            sourceRepository.addSource(finalSource)
            _state.update {
                it.copy(
                    showAddDialog = false,
                    currentSourceId = if (it.mode == LocalShelfMode.PATH) finalSource.id else it.currentSourceId,
                    currentPath = if (it.mode == LocalShelfMode.PATH) "" else it.currentPath,
                )
            }
            if (_state.value.mode == LocalShelfMode.PATH) {
                sourceRepository.setLastLocation(finalSource.id, "")
            }
            // 先懒列根目录，再排队整源扫描：添加后立刻可用。
            scanner.syncDirectory(finalSource, "")
            scanner.scanSource(finalSource)
            reload()
        }
    }

    private fun relinkSource(intent: LocalShelfIntent.RelinkSource) {
        viewModelScope.launch {
            val source = sourceRepository.currentSettings.sources
                .firstOrNull { it.id == intent.sourceId } ?: return@launch
            val updated = source.copy(
                location = intent.location.trim(),
                kind = intent.kind,
                lastScanStatus = io.legado.app.localplus.localshelf.domain.LocalScanStatus.IDLE,
                lastError = null,
            )
            if (withContext(Dispatchers.IO) { LocalShelfSaf.root(updated) } == null) {
                _effects.emit(
                    LocalShelfEffect.Toast(
                        application.getString(R.string.localplus_local_shelf_new_folder_unreadable),
                    ),
                )
                return@launch
            }
            sourceRepository.updateSource(intent.sourceId) { updated }
            scanner.cancel()
            scanner.scanSource(updated, restart = true)
            reload()
        }
    }

    private fun openEntry(item: LocalShelfItem) {
        _state.update { it.copy(actionItem = null) }
        when (item.kind) {
            LocalEntryKind.SOURCE -> navigateTo(item.sourceId, "")
            LocalEntryKind.DIR -> navigateTo(item.sourceId, item.path)
            LocalEntryKind.MANGA_DIR -> openBook(item, asManga = true)
            LocalEntryKind.BOOK, LocalEntryKind.ARCHIVE -> openBook(item, asManga = false)
        }
    }

    private fun openAsManga(item: LocalShelfItem) {
        if (item.kind != LocalEntryKind.DIR && item.kind != LocalEntryKind.MANGA_DIR) return
        _state.update { it.copy(actionItem = null) }
        openBook(item, asManga = true)
    }

    private fun openBook(item: LocalShelfItem, asManga: Boolean) {
        val sourceId = item.sourceId ?: return
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }
            val source = sourceRepository.currentSettings.sources.firstOrNull { it.id == sourceId }
            if (source == null) {
                _state.update { it.copy(isLoading = false) }
                _effects.emit(LocalShelfEffect.Toast(
                    application.getString(R.string.localplus_local_shelf_source_missing),
                ))
                return@launch
            }
            val entry = repository.findEntry(sourceId, item.path)
            if (entry == null) {
                _state.update { it.copy(isLoading = false) }
                _effects.emit(LocalShelfEffect.Toast(
                    application.getString(R.string.localplus_local_shelf_index_stale),
                ))
                return@launch
            }
            if (!asManga && item.kind == LocalEntryKind.ARCHIVE) {
                presentArchiveChoice(item, source, entry, LocalShelfArchivePurpose.OPEN)
                return@launch
            }
            val result = if (asManga) {
                repository.openMangaDirectory(source, entry)
            } else {
                repository.openEntry(source, entry)
            }
            _state.update { it.copy(isLoading = false) }
            result.onSuccess { opened ->
                requestOpenBook(opened.book, opened.bookCount)
                if (opened.bookCount > 1) {
                    _effects.emit(
                        LocalShelfEffect.Toast(
                            application.getString(R.string.localplus_local_shelf_archive_multiple_opened_first),
                        ),
                    )
                }
                reload()
            }.onFailure {
                _effects.emit(
                    LocalShelfEffect.Toast(
                        failureMessage(it, R.string.localplus_local_shelf_open_failed),
                    ),
                )
                reload()
            }
        }
    }

    /** 打开阅读器由稳定宿主消费状态并回执，避免 pager 页面先被移出组合。 */
    private fun requestOpenBook(book: Book, count: Int) {
        _state.update { it.withPendingOpenBook(book, count) }
    }

    /** 加入书架只物化 Book，不写 [LocalShelfUiState.pendingOpenBook]，也不改变当前视图。 */
    private fun addToShelf(item: LocalShelfItem) {
        val sourceId = item.sourceId ?: return
        if (item.book != null) return
        // 导入会读文件并刷新列表，用户很容易连点；同一路径只允许一个动作在飞行中。
        val key = "$sourceId:${item.path}"
        if (!actionGate.tryStart(key)) return
        viewModelScope.launch {
            var holdGate = false
            try {
                holdGate = performAddToShelf(item, sourceId, key)
            } finally {
                if (!holdGate) actionGate.finish(key)
            }
        }
    }

    private suspend fun performAddToShelf(
        item: LocalShelfItem,
        sourceId: String,
        key: String,
    ): Boolean {
        _state.update { it.copy(actionItem = null, isLoading = true) }
        val source = sourceRepository.currentSettings.sources.firstOrNull { it.id == sourceId }
        if (source == null) {
            _state.update { it.copy(isLoading = false) }
            _effects.emit(
                LocalShelfEffect.Toast(
                    application.getString(R.string.localplus_local_shelf_source_missing),
                ),
            )
            return false
        }
        val entry = repository.findEntry(sourceId, item.path)
        if (entry == null) {
            _state.update { it.copy(isLoading = false) }
            _effects.emit(
                LocalShelfEffect.Toast(
                    application.getString(R.string.localplus_local_shelf_index_stale),
                ),
            )
            return false
        }
        if (item.kind == LocalEntryKind.ARCHIVE) {
            presentArchiveChoice(item, source, entry, LocalShelfArchivePurpose.ADD)
            // 选择弹层已经出队时继续持有门闩，直到用户选择条目或取消。
            if (_state.value.archiveChoice?.purpose == LocalShelfArchivePurpose.ADD) {
                pendingArchiveAddKey = key
                return true
            }
            return false
        }
        repository.ensureBook(source, entry)
            .onSuccess { book ->
                _effects.emit(
                    LocalShelfEffect.Toast(
                        application.getString(
                            R.string.localplus_local_shelf_added_to_shelf,
                            book.name,
                        ),
                    ),
                )
            }
            .onFailure {
                _effects.emit(
                    LocalShelfEffect.Toast(
                        failureMessage(it, R.string.localplus_local_shelf_add_to_shelf_failed),
                    ),
                )
            }
        _state.update { it.copy(isLoading = false) }
        reload()
        return false
    }

    /** 多书压缩包先列出候选；图片型漫画压缩包沿用直接导入，不再“打开第一本”。 */
    private suspend fun presentArchiveChoice(
        item: LocalShelfItem,
        source: LocalShelfSource,
        entry: LocalShelfEntry,
        purpose: LocalShelfArchivePurpose,
    ) {
        repository.listArchiveBookNames(source, entry)
            .onSuccess { names ->
                _state.update { it.copy(isLoading = false, archiveChoice = null) }
                if (names.isEmpty()) {
                    if (repository.isMangaArchive(source, entry)) {
                        // cbz/图片 zip 没有“书文件”候选，仍按原来的漫画压缩包路径处理。
                        when (purpose) {
                            LocalShelfArchivePurpose.OPEN ->
                                repository.openEntry(source, entry)
                                    .onSuccess { opened ->
                                        requestOpenBook(opened.book, opened.bookCount)
                                    }
                                    .onFailure {
                                        _effects.emit(
                                            LocalShelfEffect.Toast(
                                                failureMessage(
                                                    it,
                                                    R.string.localplus_local_shelf_open_failed,
                                                ),
                                            ),
                                        )
                                    }

                            LocalShelfArchivePurpose.ADD ->
                                repository.ensureBook(source, entry)
                                    .onSuccess { book ->
                                        _effects.emit(
                                            LocalShelfEffect.Toast(
                                                application.getString(
                                                    R.string.localplus_local_shelf_added_to_shelf,
                                                    book.name,
                                                ),
                                            ),
                                        )
                                    }
                                    .onFailure {
                                        _effects.emit(
                                            LocalShelfEffect.Toast(
                                                failureMessage(
                                                    it,
                                                    R.string.localplus_local_shelf_add_to_shelf_failed,
                                                ),
                                            ),
                                        )
                                    }
                        }
                        reload()
                    } else {
                        _effects.emit(
                            LocalShelfEffect.Toast(
                                application.getString(R.string.localplus_local_shelf_err_archive_no_books),
                            ),
                        )
                    }
                } else {
                    _state.update {
                        it.copy(
                            archiveChoice = LocalShelfArchiveChoice(
                                item = item,
                                names = names.toImmutableList(),
                                purpose = purpose,
                            ),
                        )
                    }
                }
            }
            .onFailure { error ->
                _state.update { it.copy(isLoading = false) }
                _effects.emit(
                    LocalShelfEffect.Toast(
                        failureMessage(
                            error,
                            R.string.localplus_local_shelf_err_archive_read_failed,
                        ),
                    ),
                )
            }
    }

    private fun openArchiveEntry(item: LocalShelfItem, name: String) {
        val sourceId = item.sourceId ?: return
        viewModelScope.launch {
            _state.update { it.copy(archiveChoice = null, isLoading = true) }
            val source = sourceRepository.currentSettings.sources.firstOrNull { it.id == sourceId }
            if (source == null) {
                _state.update { it.copy(isLoading = false) }
                _effects.emit(
                    LocalShelfEffect.Toast(
                        application.getString(R.string.localplus_local_shelf_source_missing),
                    ),
                )
                return@launch
            }
            val entry = repository.findEntry(sourceId, item.path)
            if (entry == null) {
                _state.update { it.copy(isLoading = false) }
                _effects.emit(
                    LocalShelfEffect.Toast(
                        application.getString(R.string.localplus_local_shelf_index_stale),
                    ),
                )
                return@launch
            }
            repository.openArchiveEntry(source, entry, name)
                .onSuccess { opened ->
                    requestOpenBook(opened.book, opened.bookCount)
                }
                .onFailure {
                    _effects.emit(
                        LocalShelfEffect.Toast(
                            failureMessage(it, R.string.localplus_local_shelf_open_failed),
                        ),
                    )
                }
            _state.update { it.copy(isLoading = false) }
            reload()
        }
    }

    private fun addArchiveEntryToShelf(item: LocalShelfItem, name: String) {
        val sourceId = item.sourceId ?: return
        val key = "$sourceId:${item.path}"
        // addToShelf 已经把门闩持有到选择弹层；若弹层是从状态恢复的，则在这里重新加锁。
        if (pendingArchiveAddKey != key && !actionGate.tryStart(key)) return
        viewModelScope.launch {
            try {
                _state.update { it.copy(archiveChoice = null, isLoading = true) }
                val source = sourceRepository.currentSettings.sources
                    .firstOrNull { it.id == sourceId }
                if (source == null) {
                    _state.update { it.copy(isLoading = false) }
                    _effects.emit(
                        LocalShelfEffect.Toast(
                            application.getString(R.string.localplus_local_shelf_source_missing),
                        ),
                    )
                    return@launch
                }
                val entry = repository.findEntry(sourceId, item.path)
                if (entry == null) {
                    _state.update { it.copy(isLoading = false) }
                    _effects.emit(
                        LocalShelfEffect.Toast(
                            application.getString(R.string.localplus_local_shelf_index_stale),
                        ),
                    )
                    return@launch
                }
                repository.ensureArchiveBook(source, entry, name)
                    .onSuccess { book ->
                        _effects.emit(
                            LocalShelfEffect.Toast(
                                application.getString(
                                    R.string.localplus_local_shelf_added_to_shelf,
                                    book.name,
                                ),
                            ),
                        )
                    }
                    .onFailure {
                        _effects.emit(
                            LocalShelfEffect.Toast(
                                failureMessage(
                                    it,
                                    R.string.localplus_local_shelf_add_to_shelf_failed,
                                ),
                            ),
                        )
                    }
                _state.update { it.copy(isLoading = false) }
                reload()
            } finally {
                if (pendingArchiveAddKey == key) pendingArchiveAddKey = null
                actionGate.finish(key)
            }
        }
    }

    private fun navigateTo(sourceId: String?, path: String) {
        val normalized = LocalShelfPath.normalize(path)
        val current = _state.value
        if (current.mode == LocalShelfMode.PATH &&
            current.currentSourceId == sourceId && current.currentPath == normalized
        ) {
            return
        }
        _state.update {
            it.copy(
                mode = LocalShelfMode.PATH,
                currentSourceId = sourceId,
                currentPath = normalized,
            )
        }
        if (sourceId != null) {
            sourceRepository.setMode(LocalShelfMode.PATH)
            sourceRepository.setLastLocation(sourceId, normalized)
            sourceRepository.currentSettings.sources
                .firstOrNull { it.id == sourceId }
                ?.let { scanner.syncDirectory(it, normalized) }
        }
        reload()
    }

    private fun navigateUp() {
        val state = _state.value
        if (state.currentPath.isNotEmpty()) {
            val parent = LocalShelfPath.parent(state.currentPath).orEmpty()
            navigateTo(state.currentSourceId, parent)
        } else {
            navigateToRoot()
        }
    }

    private fun navigateToRoot() {
        val current = _state.value
        if (current.mode == LocalShelfMode.PATH && current.currentSourceId == null && current.currentPath.isEmpty()) {
            return
        }
        _state.update { it.copy(mode = LocalShelfMode.PATH, currentSourceId = null, currentPath = "") }
        sourceRepository.setMode(LocalShelfMode.PATH)
        sourceRepository.setLastLocation(null, "")
        reload()
    }

    private fun rescan(sourceId: String) {
        val source = sourceRepository.currentSettings.sources.firstOrNull { it.id == sourceId } ?: return
        // 用户主动重扫从源根开始，避免沿用上次中断留下的断点队列。
        scanner.cancel()
        scanner.scanSource(source, restart = true)
    }

    private fun scanAllSources() {
        sourceRepository.currentSettings.sources
            .filter { it.enabled }
            .forEach { scanner.scanSource(it) }
    }

    private fun toggleSourceEnabled(sourceId: String, enabled: Boolean) {
        sourceRepository.updateSource(sourceId) { it.copy(enabled = enabled) }
        reload()
    }

    private fun toggleSourceRecursive(sourceId: String, recursive: Boolean) {
        sourceRepository.updateSource(sourceId) { it.copy(scanRecursive = recursive) }
        if (!recursive) {
            // 非递归源只保留直接子项；深层索引删除后由 rescan 重新建立直接子项。
            viewModelScope.launch(Dispatchers.IO) {
                repository.deleteDeeperThan(sourceId, depth = 1)
                rescan(sourceId)
                reload()
            }
        } else {
            rescan(sourceId)
            reload()
        }
    }

    private fun removeSource(sourceId: String) {
        viewModelScope.launch {
            scanner.cancel()
            repository.deleteSource(sourceId)
            scanner.forgetSource(sourceId)
            sourceRepository.removeSource(sourceId)
            if (_state.value.currentSourceId == sourceId) {
                _state.update { it.copy(currentSourceId = null, currentPath = "") }
                sourceRepository.setLastLocation(null, "")
            }
            reload()
        }
    }

    private fun requestRelink(item: LocalShelfItem) {
        val sourceId = item.sourceId ?: return
        val source = sourceRepository.currentSettings.sources.firstOrNull { it.id == sourceId }
        if (source == null) {
            _effects.tryEmit(LocalShelfEffect.Toast(
                    application.getString(R.string.localplus_local_shelf_source_missing),
                ))
            return
        }
        if (source.kind != LocalSourceKind.TREE_URI) {
            _effects.tryEmit(
                LocalShelfEffect.Toast(
                    application.getString(R.string.localplus_local_shelf_relink_unsupported),
                ),
            )
            return
        }
        if (item.kind == LocalEntryKind.DIR) {
            _effects.tryEmit(
                LocalShelfEffect.Toast(
                    application.getString(R.string.localplus_local_shelf_relink_folder_in_source),
                ),
            )
            return
        }
        _effects.tryEmit(LocalShelfEffect.PickRelinkTarget(item))
    }

    private fun relinkEntryTo(item: LocalShelfItem, uri: String) {
        val sourceId = item.sourceId ?: return
        viewModelScope.launch {
            _state.update { it.copy(actionItem = null, isLoading = true) }
            val source = sourceRepository.currentSettings.sources.firstOrNull { it.id == sourceId }
            if (source == null) {
                _state.update { it.copy(isLoading = false) }
                _effects.emit(LocalShelfEffect.Toast(
                    application.getString(R.string.localplus_local_shelf_source_missing),
                ))
                return@launch
            }
            val entry = repository.findEntry(sourceId, item.path)
            if (entry == null) {
                _state.update { it.copy(isLoading = false) }
                _effects.emit(LocalShelfEffect.Toast(
                    application.getString(R.string.localplus_local_shelf_index_stale),
                ))
                return@launch
            }
            val relative = withContext(Dispatchers.IO) {
                try {
                    LocalShelfSaf.relativePathOf(source, Uri.parse(uri))
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    null
                }
            }
            if (relative == null) {
                _state.update { it.copy(isLoading = false) }
                _effects.emit(
                    LocalShelfEffect.Toast(
                        application.getString(R.string.localplus_local_shelf_relink_outside_source),
                    ),
                )
                return@launch
            }
            val result = repository.relinkEntry(source, entry, relative)
            _state.update { it.copy(isLoading = false) }
            result.onSuccess {
                _effects.emit(
                    LocalShelfEffect.Toast(
                        application.getString(R.string.localplus_local_shelf_relinked),
                    ),
                )
            }.onFailure {
                _effects.emit(
                    LocalShelfEffect.Toast(
                        failureMessage(it, R.string.localplus_local_shelf_relink_failed),
                    ),
                )
            }
            reload()
        }
    }

    private fun removeFromShelf(item: LocalShelfItem) {
        val sourceId = item.sourceId ?: return
        viewModelScope.launch {
            _state.update { it.copy(actionItem = null) }
            val removed = repository.removeFromShelf(sourceId, item.path)
            _effects.emit(
                LocalShelfEffect.Toast(
                    application.getString(
                        if (removed) {
                            R.string.localplus_local_shelf_removed_from_shelf
                        } else {
                            R.string.localplus_local_shelf_index_missing
                        }
                    )
                )
            )
            reload()
        }
    }

    private fun requestRemoveEntry(item: LocalShelfItem) {
        _state.update { it.copy(actionItem = null) }
        if (item.book == null) {
            confirmRemove(item)
        } else {
            _state.update { it.copy(removeTarget = item) }
        }
    }

    private fun confirmRemoveEntry() {
        val target = _state.value.removeTarget ?: return
        _state.update { it.copy(removeTarget = null) }
        confirmRemove(target)
    }

    private fun confirmRemove(item: LocalShelfItem) {
        val sourceId = item.sourceId ?: return
        viewModelScope.launch {
            val removed = repository.removeEntry(
                sourceId = sourceId,
                path = item.path,
                removeBookFromShelf = true,
            )
            _effects.emit(
                LocalShelfEffect.Toast(
                    application.getString(
                        if (removed) {
                            R.string.localplus_local_shelf_removed
                        } else {
                            R.string.localplus_local_shelf_index_missing
                        }
                    )
                )
            )
            reload()
        }
    }

    private fun openWith(item: LocalShelfItem) {
        val sourceId = item.sourceId ?: return
        viewModelScope.launch {
            _state.update { it.copy(actionItem = null) }
            val source = sourceRepository.currentSettings.sources.firstOrNull { it.id == sourceId }
            if (source == null) {
                _effects.emit(LocalShelfEffect.Toast(
                    application.getString(R.string.localplus_local_shelf_source_missing),
                ))
                return@launch
            }
            val entry = repository.findEntry(sourceId, item.path)
            if (entry == null) {
                _effects.emit(LocalShelfEffect.Toast(
                    application.getString(R.string.localplus_local_shelf_index_stale),
                ))
                return@launch
            }
            repository.openableInfo(source, entry)
                .onSuccess { info ->
                    _effects.emit(LocalShelfEffect.OpenFile(info.uri, info.mimeType))
                }
                .onFailure {
                    _effects.emit(
                        LocalShelfEffect.Toast(
                            failureMessage(it, R.string.localplus_local_shelf_open_file_failed),
                        ),
                    )
                }
        }
    }

    private fun requestDeleteFile(item: LocalShelfItem) {
        _state.update { it.copy(actionItem = null, deleteFileTarget = item) }
    }

    private fun confirmDeleteFile() {
        val target = _state.value.deleteFileTarget ?: return
        val sourceId = target.sourceId ?: return
        _state.update { it.copy(deleteFileTarget = null, isLoading = true) }
        viewModelScope.launch {
            val source = sourceRepository.currentSettings.sources.firstOrNull { it.id == sourceId }
            if (source == null) {
                _state.update { it.copy(isLoading = false) }
                _effects.emit(LocalShelfEffect.Toast(
                    application.getString(R.string.localplus_local_shelf_source_missing),
                ))
                return@launch
            }
            val entry = repository.findEntry(sourceId, target.path)
            if (entry == null) {
                _state.update { it.copy(isLoading = false) }
                _effects.emit(LocalShelfEffect.Toast(
                    application.getString(R.string.localplus_local_shelf_index_stale),
                ))
                return@launch
            }
            repository.deleteFile(source, entry)
                .onSuccess {
                    _effects.emit(
                        LocalShelfEffect.Toast(
                            application.getString(R.string.localplus_local_shelf_file_deleted),
                        ),
                    )
                }
                .onFailure {
                    _effects.emit(
                        LocalShelfEffect.Toast(
                            failureMessage(it, R.string.localplus_local_shelf_delete_failed),
                        ),
                    )
                }
            _state.update { it.copy(isLoading = false) }
            reload()
        }
    }

    private fun requestCleanup() {
        viewModelScope.launch {
            val count = repository.countAbsent()
            if (count <= 0) {
                _effects.emit(
                    LocalShelfEffect.Toast(
                        application.getString(R.string.localplus_local_shelf_no_missing_entries),
                    ),
                )
                return@launch
            }
            _state.update { it.copy(showCleanupDialog = true, missingCount = count) }
        }
    }

    private fun confirmCleanup() {
        viewModelScope.launch {
            val count = repository.cleanupAbsent()
            _state.update { it.copy(showCleanupDialog = false, missingCount = 0) }
            _effects.emit(
                LocalShelfEffect.Toast(
                    application.getString(R.string.localplus_local_shelf_missing_cleaned, count),
                ),
            )
            reload()
        }
    }

    private fun LocalShelfUiState.toSpec(sources: List<LocalShelfSource>) = LocalShelfQuerySpec(
        mode = mode,
        sourceIds = sources.map { it.id },
        sourceId = currentSourceId,
        path = currentPath,
        includeSubdirs = includeSubdirs,
        showFolders = showFolders,
        includeMissing = includeMissing,
        searchKey = searchKey,
        sort = sort,
        sortDescending = sortDescending,
        page = page,
        pageSize = pageSize,
    )

    /**
     * 给本地条目补上位置提示。
     *
     * 位置用「源根 + 相对路径」而不是 bookUrl：未物化条目没有 bookUrl，而已物化条目的
     * content URI 反而拿不到源根，两者混用会让同一目录的两条记录算出不同的路径形态。
     *
     * 浏览单个目录时（PATH 模式）位置相对当前目录：面包屑已经表达了当前目录，每条再重复
     * 一遍只是噪音；只有进入子目录的条目才有提示。总是显示基线，同名冲突时自动加深。
     *
     * @param contextPath 当前浏览目录（源内相对路径）；空串表示不按目录收敛。
     */
    private fun ImmutableList<LocalShelfItem>.withPathHints(
        contextPath: String = "",
    ): ImmutableList<LocalShelfItem> {
        if (isEmpty()) return this
        val candidates = mapNotNull { item ->
            if (item.kind != LocalEntryKind.BOOK &&
                item.kind != LocalEntryKind.ARCHIVE &&
                item.kind != LocalEntryKind.MANGA_DIR
            ) {
                null
            } else {
                BookLocation.Candidate(
                    key = item.key,
                    title = item.displayName,
                    author = item.book?.author.orEmpty(),
                    bookUrl = if (contextPath.isBlank()) {
                        LocalShelfSaf.readablePath(item.sourceRoot, item.path)
                    } else {
                        relativeToContext(item.path, contextPath)
                    },
                    fallback = item.sourceName.takeIf { it.isNotBlank() },
                )
            }
        }
        if (candidates.isEmpty()) return this
        val hints = BookLocation.hintsDetailed(candidates, BookLocation.LocationHintMode.Always)
        if (hints.isEmpty()) return this
        return map { item ->
            val hint = hints[item.key] ?: return@map item
            // 目录行的名字本身就是位置：没有冲突时再补一行父目录只是重复。
            val isDirectory = item.kind == LocalEntryKind.DIR ||
                item.kind == LocalEntryKind.SOURCE ||
                (item.kind == LocalEntryKind.MANGA_DIR && item.book == null)
            if (isDirectory && !hint.distinguishes) return@map item
            // 按目录浏览时面包屑已经显示当前目录，直接子项不再重复一行源名。
            val relativePath = if (contextPath.isBlank()) {
                ""
            } else {
                relativeToContext(item.path, contextPath)
            }
            if (!LocalShelfPathHints.shouldShow(
                    inPathMode = contextPath.isNotBlank(),
                    relativePath = relativePath,
                    distinguishes = hint.distinguishes,
                )
            ) {
                return@map item
            }
            item.copy(pathHint = hint.text)
        }.toImmutableList()
    }

    /** 相对当前浏览目录的路径；不在其下时保留原路径。 */
    private fun relativeToContext(path: String, context: String): String {
        if (context.isBlank()) return path
        return when {
            path == context -> ""
            path.startsWith("$context/") -> path.substring(context.length + 1)
            else -> path
        }
    }

    private fun breadcrumbs(
        sources: List<LocalShelfSource>,
        sourceId: String?,
        path: String,
    ): kotlinx.collections.immutable.ImmutableList<LocalShelfCrumb> {
        val source = sources.firstOrNull { it.id == sourceId } ?: return persistentListOf()
        val segments = LocalShelfPath.segments(path)
        val list = ArrayList<LocalShelfCrumb>(segments.size + 1)
        list.add(LocalShelfCrumb(source.displayName, source.id, ""))
        var current = ""
        for (segment in segments) {
            current = LocalShelfPath.join(current, segment)
            list.add(LocalShelfCrumb(segment, source.id, current))
        }
        return list.toImmutableList()
    }

    private fun LocalShelfSource.toUi(bookCount: Int, dirCount: Int) = LocalShelfSourceUi(
        id = id,
        displayName = displayName,
        location = location,
        kind = kind,
        scanRecursive = scanRecursive,
        enabled = enabled,
        lastScanAt = lastScanAt,
        status = lastScanStatus,
        error = lastError,
        bookCount = bookCount,
        dirCount = dirCount,
    )

    private fun LocalShelfSourceUi.toItem() = LocalShelfItem(
        key = "source:$id",
        sourceId = id,
        sourceName = displayName,
        path = "",
        name = displayName,
        displayName = displayName,
        kind = LocalEntryKind.SOURCE,
        format = null,
        size = 0,
        modifiedAt = 0,
        isPresent = true,
        bookCount = bookCount,
        dirCount = dirCount,
        sourceRoot = LocalShelfSaf.readableRoot(location, kind, displayName),
    )

    /** 扫描器只存稳定错误码；这里负责映射成当前语言的提示。未知码仍显示原文。 */
    private fun localizedError(codeOrRaw: String?): String =
        LocalShelfErrorText.resourceOf(codeOrRaw)?.let(application::getString)
            ?: codeOrRaw?.takeIf { it.isNotBlank() }
            ?: application.getString(R.string.localplus_local_shelf_unknown_error)

    /** 数据层失败先用错误码映射；没有码时才回退到异常自带的消息。 */
    private fun failureMessage(error: Throwable?, fallbackRes: Int): String =
        error?.let { LocalShelfErrorText.resourceOf(it) }?.let(application::getString)
            ?: error?.localizedMessage?.takeIf { it.isNotBlank() }
            ?: application.getString(fallbackRes)

    private companion object {
        const val PAGE_SIZE = 100
        const val EAGER_LIMIT = 300
    }
}
