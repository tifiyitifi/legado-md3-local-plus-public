package io.legado.app.localplus.localshelf

import androidx.compose.runtime.Stable
import io.legado.app.data.entities.Book
import io.legado.app.localplus.localshelf.domain.LocalShelfItem
import io.legado.app.localplus.localshelf.domain.LocalShelfMode
import io.legado.app.localplus.localshelf.domain.LocalShelfScanState
import io.legado.app.localplus.localshelf.domain.LocalShelfSort
import io.legado.app.localplus.localshelf.domain.LocalShelfSourceUi
import io.legado.app.localplus.localshelf.domain.LocalSourceKind
import io.legado.app.ui.widget.components.list.ListUiState
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf

@Stable
data class LocalShelfCrumb(
    val label: String,
    val sourceId: String?,
    val path: String,
)

/** 多书压缩包的选择用途：打开还是仅加入书架。 */
enum class LocalShelfArchivePurpose {
    OPEN,
    ADD,
}

/** 由状态字段驱动的选择弹层，避免 effect 反向写回状态。 */
@Stable
data class LocalShelfArchiveChoice(
    val item: LocalShelfItem,
    val names: ImmutableList<String>,
    val purpose: LocalShelfArchivePurpose,
)

/**
 * 待打开的书籍。
 *
 * 放在 UiState 而不是 SharedFlow：打开动作会立刻把 pager 页面移出组合，一次性 effect
 * 可能没有收集者；状态由稳定宿主消费并回执，重建后也不会丢。
 */
@Stable
data class LocalShelfPendingOpenBook(
    val book: Book,
    val count: Int = 1,
)

@Stable
data class LocalShelfUiState(
    override val items: ImmutableList<LocalShelfItem> = persistentListOf(),
    override val selectedIds: ImmutableSet<Any> = persistentSetOf(),
    override val searchKey: String = "",
    override val isSearch: Boolean = false,
    override val isLoading: Boolean = false,
    val mode: LocalShelfMode = LocalShelfMode.BOOKS,
    val sources: ImmutableList<LocalShelfSourceUi> = persistentListOf(),
    val currentSourceId: String? = null,
    val currentPath: String = "",
    val breadcrumbs: ImmutableList<LocalShelfCrumb> = persistentListOf(),
    val includeSubdirs: Boolean = false,
    val showFolders: Boolean = true,
    val includeMissing: Boolean = false,
    val sort: LocalShelfSort = LocalShelfSort.NAME,
    val sortDescending: Boolean = false,
    val total: Int = 0,
    val page: Int = 0,
    val pageSize: Int = 100,
    val isLoadingMore: Boolean = false,
    val scan: LocalShelfScanState? = null,
    val showAddDialog: Boolean = false,
    val showSourcesSheet: Boolean = false,
    /** 长按打开的条目操作面板；null 表示关闭。 */
    val actionItem: LocalShelfItem? = null,
    /** 等待确认的移除目标；只对已物化的条目弹确认。 */
    val removeTarget: LocalShelfItem? = null,
    /** 等待确认的彻底删除目标；只可能是单个文件。 */
    val deleteFileTarget: LocalShelfItem? = null,
    /** 多书压缩包的待选择状态；null 表示没有弹层。 */
    val archiveChoice: LocalShelfArchiveChoice? = null,
    /** 等待稳定宿主启动阅读器的书；宿主处理后发 [LocalShelfIntent.AcknowledgeOpenBook]。 */
    val pendingOpenBook: LocalShelfPendingOpenBook? = null,
    val showHelp: Boolean = false,
    val showCleanupDialog: Boolean = false,
    val missingCount: Int = 0,
) : ListUiState<LocalShelfItem> {
    val hasMore: Boolean get() = items.size < total
    val atSourcesRoot: Boolean get() = mode == LocalShelfMode.PATH && currentSourceId == null
    val enabledSourceCount: Int get() = sources.count { it.enabled }
}

/** 记录待打开书籍；状态本身可跨组合重建存活，不依赖是否有收集者。 */
fun LocalShelfUiState.withPendingOpenBook(book: Book, count: Int): LocalShelfUiState =
    copy(pendingOpenBook = LocalShelfPendingOpenBook(book = book, count = count))

/** 稳定宿主启动阅读器后的回执；没有挂起项时保持原实例，避免无意义重组。 */
fun LocalShelfUiState.acknowledgeOpenBook(): LocalShelfUiState =
    if (pendingOpenBook == null) this else copy(pendingOpenBook = null)

sealed interface LocalShelfIntent {
    data object Initialize : LocalShelfIntent
    data object Reload : LocalShelfIntent
    data object LoadMore : LocalShelfIntent

    data class SetMode(val mode: LocalShelfMode) : LocalShelfIntent
    data class SetIncludeSubdirs(val value: Boolean) : LocalShelfIntent
    data class SetShowFolders(val value: Boolean) : LocalShelfIntent
    data class SetIncludeMissing(val value: Boolean) : LocalShelfIntent
    data class SetSort(val sort: LocalShelfSort, val descending: Boolean) : LocalShelfIntent
    data class SetSearchKey(val value: String) : LocalShelfIntent
    data class SetSearchActive(val active: Boolean) : LocalShelfIntent

    data class AddSource(
        val location: String,
        val kind: LocalSourceKind,
        val scanRecursive: Boolean,
        val displayName: String? = null,
    ) : LocalShelfIntent

    data class RelinkSource(
        val sourceId: String,
        val location: String,
        val kind: LocalSourceKind,
    ) : LocalShelfIntent

    data class OpenEntry(val item: LocalShelfItem) : LocalShelfIntent
    data class OpenAsManga(val item: LocalShelfItem) : LocalShelfIntent

    /** 稳定宿主已启动阅读器，清空 [LocalShelfUiState.pendingOpenBook]。 */
    data object AcknowledgeOpenBook : LocalShelfIntent

    /** 只物化 Book 并留在本地书库，不跳转阅读器。 */
    data class AddToShelf(val item: LocalShelfItem) : LocalShelfIntent

    data class OpenArchiveEntry(val item: LocalShelfItem, val name: String) : LocalShelfIntent
    data class AddArchiveEntryToShelf(val item: LocalShelfItem, val name: String) : LocalShelfIntent
    data object DismissArchiveChoice : LocalShelfIntent
    data class RescanSource(val sourceId: String) : LocalShelfIntent
    data class ToggleSourceEnabled(val sourceId: String, val enabled: Boolean) : LocalShelfIntent
    data class ToggleSourceRecursive(val sourceId: String, val recursive: Boolean) : LocalShelfIntent
    data class RemoveSource(val sourceId: String) : LocalShelfIntent

    data object NavigateUp : LocalShelfIntent
    data object NavigateToRoot : LocalShelfIntent
    data class NavigateToCrumb(val crumb: LocalShelfCrumb) : LocalShelfIntent

    data object CancelScan : LocalShelfIntent
    data object PauseScan : LocalShelfIntent
    data object ResumeScan : LocalShelfIntent
    data object ScanAllSources : LocalShelfIntent
    data class ShowAddDialog(val show: Boolean) : LocalShelfIntent
    data class ShowSourcesSheet(val show: Boolean) : LocalShelfIntent
    data class ShowHelp(val show: Boolean) : LocalShelfIntent

    /** 长按条目：打开操作面板。 */
    data class ShowItemActions(val item: LocalShelfItem) : LocalShelfIntent
    data object DismissItemActions : LocalShelfIntent

    /** 请求系统选择器为失效条目挑一个新位置。 */
    data class RelinkEntry(val item: LocalShelfItem) : LocalShelfIntent
    data class RelinkEntryTo(val item: LocalShelfItem, val uri: String) : LocalShelfIntent

    /** 从书架移除，只删 Book/阅读进度；索引保留，条目回到未打开状态。 */
    data class RemoveFromShelf(val item: LocalShelfItem) : LocalShelfIntent

    /** 从本地书库移除；已物化的条目会二次确认，随后连同书架记录一起删。 */
    data class RemoveEntry(val item: LocalShelfItem) : LocalShelfIntent
    data object ConfirmRemoveEntry : LocalShelfIntent
    data object DismissRemoveEntry : LocalShelfIntent

    /** 用系统里其它应用打开单个文件。 */
    data class OpenWith(val item: LocalShelfItem) : LocalShelfIntent

    /** 彻底删除单个源文件；必须先二次确认。 */
    data class RequestDeleteFile(val item: LocalShelfItem) : LocalShelfIntent
    data object ConfirmDeleteFile : LocalShelfIntent
    data object DismissDeleteFile : LocalShelfIntent

    data object RequestCleanupMissing : LocalShelfIntent
    data object ConfirmCleanupMissing : LocalShelfIntent
    data object DismissCleanupDialog : LocalShelfIntent
}

sealed interface LocalShelfEffect {
    data class Toast(val message: String) : LocalShelfEffect

    /** 由 Route 启动系统选择器，选中后回传 [LocalShelfIntent.RelinkEntryTo]。 */
    data class PickRelinkTarget(val item: LocalShelfItem) : LocalShelfEffect

    /** 由 Route 用 ACTION_VIEW 打开，避免 ViewModel 直接依赖 Activity。 */
    data class OpenFile(val uri: String, val mimeType: String?) : LocalShelfEffect
}
