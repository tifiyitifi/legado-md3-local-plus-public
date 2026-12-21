package io.legado.app.ui.book.read

import androidx.compose.runtime.Stable
import io.legado.app.data.entities.Book
import io.legado.app.data.repository.ReadSettingsRepository
import io.legado.app.feature.reader.core.random.RandomRoamHistory
import io.legado.app.feature.reader.core.random.RandomRoamHistoryState
import io.legado.app.feature.reader.core.random.RandomRoamPadAppearance
import io.legado.app.feature.reader.core.random.RandomRoamPadLayout
import io.legado.app.feature.reader.core.random.RandomRoamScope
import io.legado.app.feature.reader.core.random.RandomRoamStop
import io.legado.app.feature.reader.core.random.resolveEntryRoamScope
import io.legado.app.feature.reader.core.random.sameTarget
import io.legado.app.help.book.isAudio
import io.legado.app.help.book.isImage
import io.legado.app.help.book.isLocalManga
import io.legado.app.help.book.isPdf
import io.legado.app.help.book.isVideo
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch

@Stable
data class RandomRoamBookDirectory(
    val sourceId: String,
    val path: String,
    val displayPath: String = "",
)

@Stable
data class RandomRoamUiState(
    val open: Boolean = false,
    /** 随机历史 Sheet 是否展开；面板本身仍然保持打开。 */
    val historyOpen: Boolean = false,
    /** 浮窗设置 Sheet 是否展开；浮窗暂时隐藏，关闭后回到原位。 */
    val settingsOpen: Boolean = false,
    /** 随机范围选择弹窗是否展开。 */
    val scopePickerOpen: Boolean = false,
    /** 正在取数/跳转，按钮置灰并显示进度，防止连点叠加。 */
    val busy: Boolean = false,
    /**
     * 跨书随机时旧阅读页会被销毁，面板要在新页面继续显示。
     * 跳转前置 true，新页面挂载时消费；见 [RandomRoamSession.closeIfGeneration]。
     */
    val pendingOpen: Boolean = false,
    /** 浮窗左上角在安全区可用空间里的归一化位置；负值表示还没放过。 */
    val padX: Float = -1f,
    val padY: Float = -1f,
    /** 旧 → 新，只包含随机落点。 */
    val entries: ImmutableList<RandomRoamStop> = persistentListOf(),
    val cursor: Int = -1,
    /** 当前「书架随机」的取数范围；随阅读页来源初始化，遍历历史时跟随目标落点。 */
    val scope: RandomRoamScope = RandomRoamScope.Bookshelf,
    /** 浮窗 3×3 动作格布局；持久化在阅读设置里，跨重启保留。 */
    val padLayout: RandomRoamPadLayout = RandomRoamPadLayout.Default,
    /** 浮窗防遮挡外观；与布局一样持久化，跨重启保留。 */
    val padAppearance: RandomRoamPadAppearance = RandomRoamPadAppearance.Default,
    /** 当前书在本地书库索引里的目录；为 null 时目录范围不可用。 */
    val bookDirectory: RandomRoamBookDirectory? = null,
    /** 是否已经异步解析过当前书的目录；区分“解析中”和“确认不可用”。 */
    val bookDirectoryResolved: Boolean = false,
) {
    val current: RandomRoamStop?
        get() = entries.getOrNull(cursor)

    val previous: RandomRoamStop?
        get() = entries.getOrNull(previousIndex)

    val next: RandomRoamStop?
        get() = entries.getOrNull(nextIndex)

    val previousIndex: Int
        get() = RandomRoamHistory.previousIndex(entries.size, cursor)

    val nextIndex: Int
        get() = RandomRoamHistory.nextIndex(entries.size, cursor)

    /** 只有一条记录时「上一个/下一个」都会回到自己，没有遍历意义。 */
    val canTraverse: Boolean
        get() = entries.size > 1
}

/**
 * 随机漫游会话需要的设置读写。
 *
 * 单独抽出来是为了让 [RandomRoamSession] 的入口/手动范围状态机可以脱离 DataStore 做单元测试；
 * 生产实现见 [ReadSettingsRandomRoamSettingsSource]。
 */
interface RandomRoamSettingsSource {
    val initialPadSlots: String
    val historyLimit: Int
    /** 外部设置（导入/恢复）变化时也要更新浮窗布局。 */
    val padSlotsFlow: Flow<String>
    suspend fun savePadSlots(slots: String)
    val initialPadAppearance: String
    /** 外部设置（导入/恢复）变化时也要更新随机后的外观。 */
    val padAppearanceFlow: Flow<String>
    suspend fun savePadAppearance(appearance: String)
}

class ReadSettingsRandomRoamSettingsSource(
    private val repository: ReadSettingsRepository,
) : RandomRoamSettingsSource {

    override val initialPadSlots: String
        get() = repository.currentSettings.randomRoamPadSlots

    override val historyLimit: Int
        get() = repository.currentSettings.randomRoamHistoryLimit

    override val padSlotsFlow: Flow<String> = repository.settings
        .map { it.randomRoamPadSlots }
        .distinctUntilChanged()

    override suspend fun savePadSlots(slots: String) {
        repository.update { it.copy(randomRoamPadSlots = slots) }
    }

    override val initialPadAppearance: String
        get() = repository.currentSettings.randomRoamPadAppearance

    override val padAppearanceFlow: Flow<String> = repository.settings
        .map { it.randomRoamPadAppearance }
        .distinctUntilChanged()

    override suspend fun savePadAppearance(appearance: String) {
        repository.update { it.copy(randomRoamPadAppearance = appearance) }
    }
}

/**
 * 随机漫游的会话状态。**进程级单例**，不挂在阅读页 ViewModel 上。
 *
 * 书架随机走 `backStack.clear() → Home → 新阅读页`，旧页 ViewModel 会被销毁；
 * 面板、队列和浮窗位置只有放在这里才能在跨书之后继续存在。队列按设置里的条数上限保留，
 * 只在内存中，进程结束即清空。
 */
class RandomRoamSession(
    private val settings: RandomRoamSettingsSource,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000L },
) {

    private val _state = MutableStateFlow(
        RandomRoamUiState(
            padLayout = RandomRoamPadLayout.fromStorage(settings.initialPadSlots),
            padAppearance = RandomRoamPadAppearance.fromStorage(settings.initialPadAppearance),
        ),
    )
    val state: StateFlow<RandomRoamUiState> = _state.asStateFlow()

    /** 布局持久化是低频写；进程级作用域足够，失败只记状态不阻塞交互。 */
    private val persistenceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * 落盘请求合并成“最后值胜出”。
     *
     * 直接为每次变更 launch 一个 IO 写，多个协程完成顺序不定，旧值可能后写覆盖新值；
     * 滑杆连续拖动时尤其明显。CONFLATED 只保留最新请求，由单个消费者串行写入。
     */
    private val padLayoutWrites = Channel<String>(Channel.CONFLATED)
    private val padAppearanceWrites = Channel<String>(Channel.CONFLATED)

    init {
        persistenceScope.launch {
            for (raw in padLayoutWrites) {
                runCatching { settings.savePadSlots(raw) }
            }
        }
        persistenceScope.launch {
            for (raw in padAppearanceWrites) {
                runCatching { settings.savePadAppearance(raw) }
            }
        }
        // 设置导入/恢复可能绕过本会话直接写设置；跟随持久化布局，但只在与当前内存
        // 布局不同（解码后）时更新，避免编辑器保存回写造成无意义重组。
        persistenceScope.launch {
            settings.padSlotsFlow.collect { slots ->
                val layout = RandomRoamPadLayout.fromStorage(slots)
                _state.update { current ->
                    if (current.padLayout == layout) current else current.copy(padLayout = layout)
                }
            }
        }
        persistenceScope.launch {
            settings.padAppearanceFlow.collect { raw ->
                val appearance = RandomRoamPadAppearance.fromStorage(raw)
                _state.update { current ->
                    if (current.padAppearance == appearance) {
                        current
                    } else {
                        current.copy(padAppearance = appearance)
                    }
                }
            }
        }
    }

    /**
     * 阅读页挂载代际。跨书随机时旧页与新页会同时存在一段时间，
     * 旧页销毁时只看代际是否还是自己挂载时那份，避免把新页刚接上的面板关掉。
     */
    private var generation = 0L

    /**
     * 跨书漫游交接时要保留的目标范围。
     *
     * 不能依赖 `pendingOpen`：新阅读页的 `consumeRoamNavigation` 可能先于 `initData` 执行。
     * 这里在发起交接时记下目标范围，由新页第一次 `setScopeFromEntry` 消费后清除。
     */
    private var pendingHandoffScope: RandomRoamScope? = null

    /** 交接置位时间；OpenBookAt 丢失后不能让下一次打开阅读页消费旧交接。 */
    private var pendingOpenAt = 0L

    /** 当前入口对应的书；用于区分“同一本书的配置变更”和“新开一本书”。 */
    private var entryBookUrl: String? = null

    /** 当前入口范围；同一本书从另一个入口重开时，即使书 URL 相同也要接受新范围。 */
    private var entryScope: RandomRoamScope? = null

    /**
     * 用户手动选过范围后，同一本书的配置变更不再被入口范围覆盖。
     *
     * 随机会话在 IO 协程里更新历史并写这个标记，入口初始化在主线程读；用 @Volatile
     * 避免配置变更重新初始化时读到旧值。
     */
    @Volatile
    private var manualScope = false

    fun currentGeneration(): Long = generation

    fun open() {
        pendingHandoffScope = null
        pendingOpenAt = 0L
        _state.update {
            it.copy(
                open = true,
                historyOpen = false,
                settingsOpen = false,
                scopePickerOpen = false,
                pendingOpen = false,
            )
        }
    }

    fun close() {
        pendingHandoffScope = null
        pendingOpenAt = 0L
        _state.update {
            it.copy(
                open = false,
                historyOpen = false,
                settingsOpen = false,
                scopePickerOpen = false,
                pendingOpen = false,
            )
        }
    }

    /** 阅读页销毁时的兜底关闭：只有代际未被后续交接改过才关。 */
    fun closeIfGeneration(expected: Long) {
        if (generation == expected) {
            // 退出阅读页后下一次打开必须重新按入口来源初始化；配置变更不会销毁阅读页，
            // 因此这里不会清掉同一会话里的手动范围。
            manualScope = false
            entryBookUrl = null
            entryScope = null
            _state.update {
                it.copy(
                    bookDirectory = null,
                    bookDirectoryResolved = false,
                )
            }
            close()
        }
    }

    /**
     * 更新当前书在本地书库里的目录信息。
     *
     * 调用方仍负责按当前书丢弃跨书后迟到的异步结果；目录只影响范围弹窗的可用性和
     * 选中态，不改变当前 [RandomRoamUiState.scope]。
     */
    fun setBookDirectory(directory: RandomRoamScope.LocalDirectory?) {
        _state.update {
            it.copy(
                bookDirectory = directory?.let { scope ->
                    RandomRoamBookDirectory(
                        sourceId = scope.sourceId,
                        path = scope.path,
                        displayPath = scope.displayPath,
                    )
                },
                bookDirectoryResolved = true,
            )
        }
    }

    /** 跨书跳转前调用：标记「新阅读页要继续显示面板」，并推进代际。 */
    fun markRoamNavigation() {
        pendingHandoffScope = _state.value.scope
        pendingOpenAt = clock()
        generation++
        _state.update {
            it.copy(pendingOpen = true, historyOpen = false, settingsOpen = false, scopePickerOpen = false)
        }
    }

    /** 新阅读页挂载时调用；过期的交接直接丢弃，避免下一次开书误开浮窗。 */
    fun consumeRoamNavigation() {
        if (!_state.value.pendingOpen) return
        if (clock() - pendingOpenAt > PENDING_OPEN_TIMEOUT_MS) {
            pendingHandoffScope = null
            pendingOpenAt = 0L
            _state.update { it.copy(pendingOpen = false) }
            return
        }
        pendingOpenAt = 0L
        generation++
        _state.update {
            it.copy(
                pendingOpen = false,
                open = true,
                historyOpen = false,
                settingsOpen = false,
                scopePickerOpen = false,
            )
        }
    }

    fun openHistory() {
        _state.update { it.copy(open = true, historyOpen = true, settingsOpen = false, scopePickerOpen = false) }
    }

    fun closeHistory() {
        _state.update { it.copy(historyOpen = false) }
    }

    fun openSettings() {
        _state.update { it.copy(open = true, settingsOpen = true, historyOpen = false, scopePickerOpen = false) }
    }

    fun closeSettings() {
        _state.update { it.copy(settingsOpen = false) }
    }

    fun openScopePicker() {
        _state.update { it.copy(open = true, scopePickerOpen = true, settingsOpen = false, historyOpen = false) }
    }

    fun closeScopePicker() {
        _state.update { it.copy(scopePickerOpen = false) }
    }

    /** 拖动结束后保存归一化位置；非法值直接忽略，避免浮窗飞出屏幕。 */
    fun setPadPosition(x: Float, y: Float) {
        if (!x.isFinite() || !y.isFinite()) return
        _state.update {
            it.copy(padX = x.coerceIn(0f, 1f), padY = y.coerceIn(0f, 1f))
        }
    }

    /** 保存浮窗布局；先更新界面，再异步落盘，失败不回滚当前会话。 */
    fun setPadLayout(layout: RandomRoamPadLayout) {
        val safe = RandomRoamPadLayout.safe(layout.slots)
        _state.update { it.copy(padLayout = safe) }
        padLayoutWrites.trySend(RandomRoamPadLayout.encode(safe))
    }

    /** 保存「浮窗防遮挡」外观；与布局一样先更新界面，再异步落盘。 */
    fun setPadAppearance(appearance: RandomRoamPadAppearance) {
        val safe = appearance.normalized()
        _state.update { it.copy(padAppearance = safe) }
        padAppearanceWrites.trySend(RandomRoamPadAppearance.encode(safe))
    }

    /** 用户手动选择范围；一旦手动选择，同一本书的配置变更不再被入口范围覆盖。 */
    fun setScope(scope: RandomRoamScope) {
        manualScope = true
        if (_state.value.scope != scope) {
            _state.update { it.copy(scope = scope) }
        }
    }

    fun beginJump() {
        _state.update { it.copy(busy = true) }
    }

    fun endJump() {
        _state.update { it.copy(busy = false) }
    }

    fun clearBusy() {
        if (_state.value.busy) _state.update { it.copy(busy = false) }
    }

    /**
     * 阅读页挂载时按入口来源同步范围。
     *
     * 跨书漫游/历史交接会在 `markRoamNavigation` 时记下目标范围；新阅读页第一次 initData
     * 消费它，不能用入口范围覆盖。普通配置变更重跑 initData 时，如果用户手动选过范围，
     * 也保留当前范围；只有真正换了一本书或首次打开时才接受新的入口范围。
     */
    fun setScopeFromEntry(scope: RandomRoamScope, bookUrl: String?) {
        val current = _state.value
        val handoff = pendingHandoffScope
        val sameBook = bookUrl != null && bookUrl == entryBookUrl
        if (!sameBook) {
            _state.update {
                it.copy(
                    bookDirectory = null,
                    bookDirectoryResolved = false,
                )
            }
        }
        val sameEntry = entryScope?.let { scope.sameTarget(it) } == true
        val keepCurrent = (bookUrl != null && handoff != null) ||
            (sameBook && sameEntry && manualScope)
        val resolved = resolveEntryRoamScope(current.scope, scope, keepCurrent)
        if (handoff == null && (!sameBook || !sameEntry)) {
            manualScope = false
        }
        if (bookUrl != null) entryBookUrl = bookUrl
        entryScope = scope
        pendingHandoffScope = null
        if (current.scope != resolved) {
            _state.update { it.copy(scope = resolved) }
        }
    }

    fun historyLimit(): Int =
        RandomRoamHistory.clampLimit(settings.historyLimit)

    /** 每次随机只追加一个落点；不记录起点，也不截断游标之后的记录。 */
    fun recordRandom(stop: RandomRoamStop) = updateHistory { history ->
        RandomRoamHistory.push(history, stop, historyLimit())
    }

    fun moveCursor(index: Int) = updateHistory { history ->
        RandomRoamHistory.moveCursor(history, index)
    }

    /** 游标前一条；第一条回绕到最后一条。 */
    fun previous() = updateHistory { history -> RandomRoamHistory.previous(history) }

    /** 游标后一条；最后一条回绕到第一条。 */
    fun next() = updateHistory { history -> RandomRoamHistory.next(history) }

    fun clearHistory() = updateHistory { RandomRoamHistory.clear() }

    private companion object {
        /** 跨书交接只应在路由切换窗口内被消费；超过这个时间视为 OpenBookAt 已丢失。 */
        const val PENDING_OPEN_TIMEOUT_MS = 30_000L
    }

    private fun updateHistory(
        transform: (RandomRoamHistoryState) -> RandomRoamHistoryState,
    ) {
        val updated = _state.updateAndGet { current ->
            val next = transform(
                RandomRoamHistoryState(entries = current.entries, cursor = current.cursor)
            )
            val currentStop = next.entries.getOrNull(next.cursor)
            current.copy(
                entries = next.entries.toImmutableList(),
                cursor = next.cursor,
                scope = currentStop?.scope ?: current.scope,
            )
        }
        if (updated.current != null) manualScope = true
    }
}

/** 非文本类书籍（漫画/图片/PDF/音频/视频）没有可用于随机的章节。 */
internal fun Book?.supportsRandomInBook(): Boolean =
    this != null && !isImage && !isAudio && !isVideo && !isPdf && !isLocalManga
