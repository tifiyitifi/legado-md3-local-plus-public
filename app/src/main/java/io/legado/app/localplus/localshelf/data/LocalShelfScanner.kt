package io.legado.app.localplus.localshelf.data

import androidx.room.withTransaction
import io.legado.app.localplus.localshelf.domain.LocalEntryClassifier
import io.legado.app.localplus.localshelf.domain.LocalEntryKind
import io.legado.app.localplus.localshelf.domain.LocalExistingChild
import io.legado.app.localplus.localshelf.domain.LocalMangaDirDetector
import io.legado.app.localplus.localshelf.domain.LocalRename
import io.legado.app.localplus.localshelf.domain.LocalScanPlan
import io.legado.app.localplus.localshelf.domain.LocalScanStatus
import io.legado.app.localplus.localshelf.domain.LocalScannedChild
import io.legado.app.localplus.localshelf.domain.LocalShelfErrorCode
import io.legado.app.localplus.localshelf.domain.LocalShelfDirScanState
import io.legado.app.localplus.localshelf.domain.LocalShelfPath
import io.legado.app.localplus.localshelf.domain.LocalShelfScanQueueStatus
import io.legado.app.localplus.localshelf.domain.LocalShelfScanState
import io.legado.app.localplus.localshelf.domain.LocalShelfSource
import io.legado.app.localplus.localshelf.domain.LocalShelfScanRequests
import io.legado.app.localplus.localshelf.domain.LocalSortKey
import io.legado.app.localplus.localshelf.domain.LocalSourceKind
import io.legado.app.localplus.localshelf.domain.EmptyListingOutcome
import io.legado.app.localplus.localshelf.domain.effectiveEntryKind
import io.legado.app.localplus.localshelf.domain.emptyListingOutcome
import io.legado.app.localplus.localshelf.domain.planLocalScan
import io.legado.app.localplus.localshelf.settings.LocalShelfSourceRepository
import io.legado.app.model.localBook.isLocalMangaImage
import io.legado.app.utils.FileDoc
import io.legado.app.utils.exists
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import kotlin.math.max

private data class RenameTarget(
    val rename: LocalRename,
    val old: LocalShelfEntry,
    val newBookUrl: String,
)

/**
 * 丢弃扫描计划里在本次扫描开始后被删除的路径。
 *
 * `missingFiles` / `missingDirs` 不需要过滤：它们只会把行标成 absent，不会复活旧行。
 */
internal fun LocalScanPlan.excludeScanStartInvalidations(
    sourceId: String,
    scanStartedAt: Long,
    invalidation: LocalShelfIndexInvalidation,
): LocalScanPlan {
    fun invalidated(path: String) =
        invalidation.isInvalidated(sourceId, path, scanStartedAt)

    if (upserts.none { invalidated(it.path) } &&
        renames.none { invalidated(it.oldPath) || invalidated(it.newPath) }
    ) {
        return this
    }
    return copy(
        upserts = upserts.filterNot { invalidated(it.path) },
        renames = renames.filterNot {
            invalidated(it.oldPath) || invalidated(it.newPath)
        },
    )
}

/**
 * 本地书库扫描器。
 *
 * 单目录增量写回：listing 成功才做 diff；失败只标记目录错误，绝不清空快照。
 * 目录先写行、再递归，最后自底向上写聚合，保证打开书库时先看到当前层。
 *
 * 目录队列持久化在索引库里：进程被杀后只补扫 pending/scanning 的目录。listing 用
 * 有界预取（SAF 3 路、本地路径 4 路），数据库写入仍然串行，避免把 provider 的并发
 * 问题带进 Room。
 */
class LocalShelfScanner(
    private val db: LocalShelfDatabase,
    private val dao: LocalShelfEntryDao,
    private val queueDao: LocalShelfScanQueueDao,
    private val sourceRepository: LocalShelfSourceRepository,
    private val aggregates: LocalShelfAggregates,
    private val binder: LocalShelfBookBinder,
    private val invalidation: LocalShelfIndexInvalidation,
) {

    private data class ScanRequest(val sourceId: String, val restart: Boolean, val generation: Long)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private var activeJob: Job? = null
    private val requests = LocalShelfScanRequests()
    private val requestChannel = Channel<ScanRequest>(Channel.UNLIMITED)

    /** 每次取消都会推进；已出队但尚未启动的请求据此作废。 */
    @Volatile
    private var generation = 0L

    @Volatile
    private var paused = false

    private val _state = MutableStateFlow(LocalShelfScanState())
    val state: StateFlow<LocalShelfScanState> = _state.asStateFlow()

    init {
        // 单消费者串行扫描多个源；同一源的重复请求在入队时去重。
        scope.launch {
            for (request in requestChannel) {
                // 请求可能在 cancel() 之前就已经出队；cancel() 已经清空 pending，
                // 这里直接丢弃，不能再去 finish() 一个可能已经重新入队的新请求。
                if (request.generation != generation) continue
                try {
                    val source = sourceRepository.currentSettings.sources
                        .firstOrNull { it.id == request.sourceId }
                    if (source != null) {
                        if (request.restart) queueDao.clearSource(request.sourceId)
                        if (request.generation != generation) continue
                        val job = scope.launch { mutex.withLock { runScan(source) } }
                        activeJob = job
                        job.join()
                        if (activeJob === job) activeJob = null
                    }
                } finally {
                    if (request.generation == generation) {
                        requests.finish(request.sourceId)
                    }
                }
            }
        }
    }

    /**
     * 排队扫描一个源；同一源正在扫描或已排队时忽略。
     *
     * @param restart 为 true 时先清空断点队列，从源根重新开始。
     */
    @Synchronized
    fun scanSource(source: LocalShelfSource, restart: Boolean = false) {
        if (!requests.enqueue(source.id)) return
        requestChannel.trySend(ScanRequest(source.id, restart, generation))
    }

    /** 取消当前扫描并丢弃排队请求；已写入的索引行保留。 */
    @Synchronized
    fun cancel() {
        paused = false
        // 先推进代次，再取消任务：消费者若已取出请求但尚未 launch，会在启动前看到新代次。
        generation++
        activeJob?.cancel()
        activeJob = null
        requests.clear()
        while (requestChannel.tryReceive().isSuccess) {
            // 丢弃尚未被消费者取走的请求。
        }
        _state.update { it.copy(paused = false) }
    }

    fun pause() {
        if (!_state.value.running) return
        paused = true
        _state.update { it.copy(paused = true) }
    }

    fun resume() {
        paused = false
        _state.update { it.copy(paused = false) }
    }

    /** 源被删除时清掉它的断点队列。 */
    suspend fun forgetSource(sourceId: String) {
        queueDao.clearSource(sourceId)
    }

    /**
     * 只列一层，用于进入尚未扫描的目录时立即出内容。
     * 若整源扫描正在占用写锁则直接跳过——整源扫描会从根目录开始，内容随后就到。
     *
     * 懒加载不发布 `running` 扫描状态：它只是进入目录时的补列，没有可暂停/取消的
     * 整源任务。若复用 [scanDir] 的进度上报，状态会永远停在 `running = true`，
     * 界面从此一直显示“正在扫描当前目录”。这里只递增 `version` 触发刷新。
     */
    fun syncDirectory(source: LocalShelfSource, relativePath: String) {
        scope.launch {
            if (!mutex.tryLock()) return@launch
            try {
                val path = LocalShelfPath.normalize(relativePath)
                val dir = LocalShelfSaf.resolve(source, path) ?: return@launch
                val counters = Counters()
                val dirScanStates = HashMap<String, String>()
                if (path.isEmpty()) {
                    if (source.emptyRootScanSuspect) {
                        dirScanStates[path] = LocalShelfDirScanState.EMPTY_SUSPECT
                    }
                } else {
                    dao.findByPath(source.id, path)?.let { dirScanStates[path] = it.scanState }
                }
                coroutineScope {
                    val session = ScanSession(
                        source = source,
                        counters = counters,
                        persistQueue = false,
                        status = HashMap(),
                        prefetch = HashMap(),
                        dirScanStates = dirScanStates,
                        semaphore = Semaphore(listingPermits(source)),
                        scanStartedAt = invalidation.now(),
                        scope = this,
                    )
                    scanDir(session, dir, path, recurse = false, publishProgress = false)
                }
                aggregates.refreshAncestors(source.id, path)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // 懒加载是 best-effort：单层扫描失败不把整源标错，整源扫描会给出正式错误。
            } finally {
                // 已被写回的索引仍要让界面刷新一次；不经过扫描进度状态，避免假 running。
                _state.update { it.copy(version = it.version + 1) }
                mutex.unlock()
            }
        }
    }

    private suspend fun runScan(source: LocalShelfSource) {
        val root = LocalShelfSaf.root(source)
        if (root == null) {
            markSourceError(source.id, LocalShelfErrorCode.SOURCE_UNREADABLE)
            queueDao.clearSource(source.id)
            return
        }
        // 本次扫描的失效基准：之后发生的删除/移除不能让旧 plan 在提交时复活。
        val scanStartedAt = invalidation.now()
        markSourceScanning(source.id)

        val resumable = queueDao.loadResumable(source.id)
        val resuming = resumable.isNotEmpty()
        val startPaths: List<String>
        val status = HashMap<String, String>()
        val dirScanStates = HashMap<String, String>()
        dao.listAll(source.id).forEach { dirScanStates[it.path] = it.scanState }
        if (source.emptyRootScanSuspect) {
            dirScanStates[""] = LocalShelfDirScanState.EMPTY_SUSPECT
        }
        if (resuming) {
            queueDao.listAll(source.id).forEach { status[it.path] = it.status }
            // 浅层优先：扫描祖先时会顺带完成整棵子树，深层 pending 随即被跳过。
            startPaths = resumable.map { it.path }
        } else {
            queueDao.clearSource(source.id)
            status[""] = LocalShelfScanQueueStatus.PENDING
            queueDao.enqueueAll(
                listOf(
                    LocalShelfScanQueueEntry(
                        sourceId = source.id,
                        path = "",
                        depth = 0,
                        status = LocalShelfScanQueueStatus.PENDING,
                        updatedAt = System.currentTimeMillis(),
                    )
                )
            )
            startPaths = listOf("")
        }

        val startedAt = System.currentTimeMillis()
        val counters = Counters()
        counters.dirs = status.count { it.value == LocalShelfScanQueueStatus.DONE }
        _state.value = LocalShelfScanState(
            sourceId = source.id,
            sourceName = source.displayName,
            running = true,
            paused = paused,
            scannedDirs = counters.dirs,
            discoveredDirs = startPaths.size.coerceAtLeast(1),
            totalEstimate = max(source.lastDirCount ?: 0, startPaths.size.coerceAtLeast(1)),
            startedAt = startedAt,
        )

        try {
            var rootFailed = false
            var rootFailureReason: String? = null
            coroutineScope {
                val session = ScanSession(
                    source = source,
                    counters = counters,
                    persistQueue = true,
                    status = status,
                    prefetch = HashMap(),
                    dirScanStates = dirScanStates,
                    semaphore = Semaphore(listingPermits(source)),
                    scanStartedAt = scanStartedAt,
                    scope = this,
                )
                for (path in startPaths) {
                    currentCoroutineContext().ensureActive()
                    if (session.status[path] == LocalShelfScanQueueStatus.DONE) continue
                    val dir = if (path.isEmpty()) root else LocalShelfSaf.resolve(source, path)
                    if (dir == null || !dir.isDir) {
                        session.fail(path, LocalShelfErrorCode.SOURCE_UNREADABLE)
                        if (path.isEmpty()) rootFailed = true
                        continue
                    }
                    val ok = scanDir(session, dir, path, recurse = source.scanRecursive)
                    if (!ok && path.isEmpty()) rootFailed = true
                }
                rootFailureReason = session.rootFailureReason ?: rootFailureReason
                session.cancelAllPrefetch()
            }
            if (rootFailed) {
                markSourceError(source.id, rootFailureReason ?: LocalShelfErrorCode.SOURCE_UNREADABLE)
            } else {
                // 续扫只从 pending/scanning 的深层目录开始；这些目录的祖先不会被重新列目录，
                // 必须显式向上刷新聚合，否则文件夹计数/大小会一直停在中断前的值。
                startPaths.forEach { path ->
                    if (path.isNotEmpty()) {
                        aggregates.refreshAncestors(source.id, path)
                    }
                }
                queueDao.clearSource(source.id)
                val warning = if (counters.errors > 0) {
                    LocalShelfErrorCode.PARTIAL_SCAN_FAILURE
                } else {
                    null
                }
                markSourceDone(source.id, counters.dirs, warning)
                _state.update {
                    it.copy(
                        running = false,
                        paused = false,
                        currentPath = "",
                        scannedDirs = counters.dirs,
                        discoveredDirs = max(it.discoveredDirs, counters.dirs),
                        version = it.version + 1,
                    )
                }
            }
        } catch (e: CancellationException) {
            markSourceIdle(source.id)
            _state.update { it.copy(running = false, paused = false) }
            throw e
        } catch (e: Throwable) {
            // 不向数据层注入界面文案：未知失败也只写稳定码，由 UI 映射为当前语言。
            markSourceError(source.id, LocalShelfErrorCode.SCAN_FAILED)
        }
    }

    private suspend fun scanDir(
        session: ScanSession,
        dir: FileDoc,
        relativePath: String,
        recurse: Boolean,
        prefetched: List<FileDoc>? = null,
        publishProgress: Boolean = true,
    ): Boolean {
        currentCoroutineContext().ensureActive()
        awaitPause()
        session.markScanning(relativePath)
        if (publishProgress) {
            _state.update {
                it.copy(
                    sourceId = session.source.id,
                    sourceName = session.source.displayName,
                    currentPath = relativePath,
                    running = true,
                    paused = paused,
                )
            }
        }

        var children = prefetched ?: session.list(dir)
        if (children == null) {
            session.fail(relativePath, LocalShelfErrorCode.DIR_UNREADABLE)
            return false
        }

        // 之前有子项、这次却列到 0 项时，先重列一次再决定是否软失效。
        // 权限失效/SAF 抖动都可能给出“成功但为空”的结果；直接 applyPlan 会把整层索引清空。
        val existing = if (relativePath.isEmpty()) {
            dao.listRootChildren(session.source.id)
        } else {
            dao.listChildren(session.source.id, relativePath)
        }
        // 已确认缺失的行仍会留在索引里；只有“仍然存在”的子项才需要空列表确认。
        val hasPresentChildren = existing.any { it.isPresent }
        if (hasPresentChildren && children.isEmpty()) {
            children = session.list(dir)
            if (children == null) {
                session.fail(relativePath, LocalShelfErrorCode.DIR_UNREADABLE)
                return false
            }
        }
        if (children.isEmpty()) {
            val directoryExists = runCatching { dir.exists() }.getOrDefault(false)
            if (!directoryExists) {
                session.fail(relativePath, LocalShelfErrorCode.DIR_UNREADABLE)
                return false
            }
            if (hasPresentChildren || session.wasEmptySuspect(relativePath)) {
                // 第一次空结果只记为可疑；权限有效且下一次仍为空才确认文件已删除。
                when (
                    emptyListingOutcome(
                        permissionValid = LocalShelfSaf.hasPersistedReadPermission(session.source),
                        directoryExists = true,
                        alreadySuspected = session.wasEmptySuspect(relativePath),
                    )
                ) {
                    EmptyListingOutcome.FORBIDDEN -> {
                        session.fail(relativePath, LocalShelfErrorCode.DIR_FORBIDDEN)
                        return false
                    }

                    EmptyListingOutcome.UNREADABLE -> {
                        session.fail(relativePath, LocalShelfErrorCode.DIR_UNREADABLE)
                        return false
                    }

                    EmptyListingOutcome.KEEP_SUSPECT -> {
                        session.markEmptySuspect(relativePath)
                        session.fail(relativePath, LocalShelfErrorCode.DIR_EMPTY_SUSPECT)
                        return false
                    }

                    EmptyListingOutcome.CONFIRM_ABSENT -> Unit
                }
            }
        }

        val fresh = ArrayList<Pair<LocalScannedChild, FileDoc>>(children.size)
        for (child in children) {
            val name = child.name
            if (!isSafeName(name)) continue
            val childPath = LocalShelfPath.join(relativePath, name)
            if (childPath == "Android/data" || childPath == "Android/obb") continue
            val kind = LocalEntryClassifier.classify(name, child.isDir) ?: continue
            fresh.add(
                LocalScannedChild(
                    path = childPath,
                    name = name,
                    kind = kind,
                    size = child.size,
                    modifiedAt = child.lastModified,
                    format = if (child.isDir) null else LocalEntryClassifier.format(name),
                ) to child
            )
        }

        val directImages = children.count { !it.isDir && isLocalMangaImage(it.name) }
        val directBooks = fresh.count { it.first.kind == LocalEntryKind.BOOK }
        val directArchives = fresh.count { it.first.kind == LocalEntryKind.ARCHIVE }
        val directSubdirs = fresh.count { it.first.kind == LocalEntryKind.DIR }
        // 先记下章节容器，后面递归子目录时才不会把每章都识别成一本漫画。
        if (LocalMangaDirDetector.isChapterContainer(
                directImages,
                directBooks,
                directArchives,
                directSubdirs,
            )
        ) {
            session.chapterContainers.add(relativePath)
        }

        val docs = HashMap<String, FileDoc>(fresh.size)
        for ((child, doc) in fresh) {
            docs[child.name] = doc
        }
        val plan = planLocalScan(existing.map { it.toExistingChild() }, fresh.map { it.first })
        applyPlan(
            sourceId = session.source.id,
            scanStartedAt = session.scanStartedAt,
            relativePath = relativePath,
            existing = existing,
            plan = plan,
            fresh = fresh.map { it.first },
            docs = docs,
        )
        maybeMarkMangaDir(
            source = session.source,
            relativePath = relativePath,
            session = session,
            images = directImages,
            books = directBooks,
            archives = directArchives,
            subdirs = directSubdirs,
        )

        val childDirs = fresh.filter { it.first.kind == LocalEntryKind.DIR }
        // 非递归源只索引直接子项，不能把子目录排进队列，否则恢复扫描会越界。
        if (recurse) session.enqueue(childDirs.map { it.first })

        if (relativePath.isNotEmpty()) {
            dao.updateDirScanState(
                session.source.id,
                relativePath,
                LocalShelfDirScanState.DONE,
                System.currentTimeMillis(),
            )
        } else if (session.wasEmptySuspect(relativePath)) {
            session.clearEmptySuspect(relativePath)
        }

        session.counters.dirs++
        session.counters.books += fresh.count { it.first.kind != LocalEntryKind.DIR }
        if (publishProgress) {
            _state.update {
                it.copy(
                    scannedDirs = session.counters.dirs,
                    foundBooks = session.counters.books,
                    discoveredDirs = max(it.discoveredDirs, session.status.size),
                    version = it.version + 1,
                )
            }
        }

        if (recurse && childDirs.isNotEmpty()) {
            val pendingChildren = childDirs.filter {
                session.status[it.first.path] != LocalShelfScanQueueStatus.DONE
            }
            pendingChildren.take(session.prefetchWindow).forEach { (child, doc) ->
                session.prefetchDir(child.path, doc)
            }
            for ((child, doc) in childDirs) {
                currentCoroutineContext().ensureActive()
                awaitPause()
                if (session.status[child.path] == LocalShelfScanQueueStatus.DONE) {
                    session.cancelPrefetch(child.path)
                    continue
                }
                val childPrefetched = session.awaitPrefetch(child.path)
                scanDir(session, doc, child.path, recurse = true, prefetched = childPrefetched)
            }
        }

        updateAggregates(session.source.id, relativePath)
        session.markDone(relativePath)
        if (session.counters.dirs % 32 == 0) yield()
        return true
    }

    /** 扁平图片目录写成 MANGA_DIR；已打开过或章节容器里的目录不参与自动判定。 */
    private suspend fun maybeMarkMangaDir(
        source: LocalShelfSource,
        relativePath: String,
        session: ScanSession,
        images: Int,
        books: Int,
        archives: Int,
        subdirs: Int,
    ) {
        if (relativePath.isEmpty()) return
        val self = dao.findByPath(source.id, relativePath) ?: return
        if (!self.bookUrl.isNullOrBlank()) return
        val selfKind = runCatching { LocalEntryKind.valueOf(self.kind) }
            .getOrDefault(LocalEntryKind.DIR)

        val parentPath = LocalShelfPath.parentPath(relativePath).orEmpty()
        val parent = dao.findByPath(source.id, parentPath)
        val parentKind = parent?.let {
            runCatching { LocalEntryKind.valueOf(it.kind) }.getOrDefault(LocalEntryKind.DIR)
        }
        // 整源扫描用会话里刚算出的容器标记；懒加载单层时用已存的聚合做保守回退。
        val parentIsContainer = parentPath in session.chapterContainers ||
            (parent != null && parent.directDirCount > 0 && parent.directBookCount == 0)

        val isManga = LocalMangaDirDetector.isMangaDirectory(
            directImages = images,
            directBookFiles = books,
            directArchiveFiles = archives,
            directSubdirs = subdirs,
            parentKind = parentKind,
            parentIsChapterContainer = parentIsContainer,
            alreadyHasBook = false,
        )
        when {
            isManga && selfKind != LocalEntryKind.MANGA_DIR ->
                dao.updateKind(source.id, relativePath, LocalEntryKind.MANGA_DIR.name)

            !isManga && selfKind == LocalEntryKind.MANGA_DIR ->
                dao.updateKind(source.id, relativePath, LocalEntryKind.DIR.name)
        }
    }

    private suspend fun applyPlan(
        sourceId: String,
        scanStartedAt: Long,
        relativePath: String,
        existing: List<LocalShelfEntry>,
        plan: LocalScanPlan,
        fresh: List<LocalScannedChild>,
        docs: Map<String, FileDoc>,
    ) {
        val safePlan = plan.excludeScanStartInvalidations(sourceId, scanStartedAt, invalidation)
        val existingByName = existing.associateBy { it.name }
        val freshByName = fresh.associateBy { it.name }
        val now = System.currentTimeMillis()
        val parent = if (relativePath.isEmpty()) null else relativePath

        fun buildUpsert(child: LocalScannedChild): LocalShelfEntry {
            val old = existingByName[child.name]
            return LocalShelfEntry(
                id = old?.id ?: 0,
                sourceId = sourceId,
                path = child.path,
                parentPath = parent,
                depth = LocalShelfPath.depth(child.path),
                name = child.name,
                sortKey = LocalSortKey.of(child.name, child.kind == LocalEntryKind.DIR),
                // 分类器只能看到目录名，扫描阶段才识别的 MANGA_DIR 会被重新分类成 DIR；
                // 重新扫描父目录时不能把已识别的漫画目录降级，否则会丢失漫画身份和
                // 已物化 Book 的链接。
                kind = effectiveEntryKind(old?.kind, child.kind),
                format = child.format,
                size = child.size,
                modifiedAt = child.modifiedAt,
                isPresent = true,
                lastSeenAt = now,
                hidden = old?.hidden ?: false,
                bookUrl = old?.bookUrl,
                // 保留目录上一次的空扫描确认状态；父目录重扫不能把 emptySuspect 抹掉。
                scanState = old?.scanState
                    ?: if (child.kind == LocalEntryKind.DIR) {
                        LocalShelfDirScanState.NOT_SCAN
                    } else {
                        LocalShelfDirScanState.DONE
                    },
                lastScanAt = old?.lastScanAt,
                directBookCount = old?.directBookCount ?: 0,
                directDirCount = old?.directDirCount ?: 0,
                directItemCount = old?.directItemCount ?: 0,
                totalBookCount = old?.totalBookCount ?: 0,
                totalDirCount = old?.totalDirCount ?: 0,
                totalItemCount = old?.totalItemCount ?: 0,
                totalBytes = old?.totalBytes ?: 0,
            )
        }

        // Book 主键迁移和索引改路径必须一起成功。先尝试 rebind：
        // 失败时把新文件当作普通 upsert、旧路径按 missing 处理，绝不让新行继承旧 bookUrl。
        val appliedRenames = ArrayList<RenameTarget>(safePlan.renames.size)
        val failedRenames = ArrayList<RenameTarget>(safePlan.renames.size)
        val rebound = ArrayList<Triple<String, String, String>>(safePlan.renames.size)
        for (rename in safePlan.renames) {
            val old = existingByName[rename.oldName] ?: continue
            val newDoc = docs[rename.newName] ?: continue
            val target = RenameTarget(rename, old, newDoc.toString())
            val oldBookUrl = old.bookUrl
            when {
                oldBookUrl.isNullOrBlank() -> appliedRenames.add(target)
                oldBookUrl == target.newBookUrl -> appliedRenames.add(target)
                binder.rebind(oldBookUrl, target.newBookUrl, rename.newName) -> {
                    appliedRenames.add(target)
                    rebound.add(Triple(oldBookUrl, target.newBookUrl, old.name))
                }
                else -> failedRenames.add(target)
            }
        }

        val upserts = ArrayList<LocalShelfEntry>(safePlan.upserts.size + failedRenames.size)
        safePlan.upserts.mapTo(upserts) { buildUpsert(it) }
        for (target in failedRenames) {
            val child = freshByName[target.rename.newName] ?: continue
            if (upserts.none { it.path == child.path }) {
                upserts.add(buildUpsert(child))
            }
        }

        val renames = appliedRenames.map { target ->
            target.old.copy(
                path = target.rename.newPath,
                parentPath = parent,
                depth = LocalShelfPath.depth(target.rename.newPath),
                name = target.rename.newName,
                sortKey = LocalSortKey.of(target.rename.newName, isDir = false),
                isPresent = true,
                lastSeenAt = now,
                bookUrl = if (target.old.bookUrl.isNullOrBlank()) {
                    target.old.bookUrl
                } else {
                    target.newBookUrl
                },
            )
        }

        val missingFiles = ArrayList<String>(safePlan.missingFiles.size + failedRenames.size)
        missingFiles.addAll(safePlan.missingFiles)
        for (target in failedRenames) {
            if (target.rename.oldPath !in missingFiles) {
                missingFiles.add(target.rename.oldPath)
            }
        }

        try {
            db.withTransaction {
                if (renames.isNotEmpty()) {
                    dao.upsertAll(renames)
                }
                if (plan.missingDirs.isNotEmpty()) {
                    for (chunk in plan.missingDirs.chunked(800)) {
                        dao.markAbsent(sourceId, chunk)
                    }
                    for (dir in plan.missingDirs) {
                        dao.markSubtreeAbsent(sourceId, "${LocalShelfPath.likePrefix(dir)}/%")
                    }
                }
                if (missingFiles.isNotEmpty()) {
                    for (chunk in missingFiles.chunked(800)) {
                        dao.markAbsent(sourceId, chunk)
                    }
                }
                if (upserts.isNotEmpty()) {
                    for (chunk in upserts.chunked(500)) {
                        dao.upsertAll(chunk)
                    }
                }
            }
        } catch (e: Throwable) {
            // 索引事务失败时把已迁移的 Book 退回旧位置，避免 bookUrl 与索引路径分叉。
            // 取消也必须完成补偿，否则会留下“Book 在新位置、索引在旧位置”的半状态。
            withContext(NonCancellable) {
                rebound.asReversed().forEach { (oldUrl, newUrl, oldName) ->
                    runCatching { binder.rebind(newUrl, oldUrl, oldName) }
                }
            }
            throw e
        }
    }

    private suspend fun updateAggregates(sourceId: String, relativePath: String) {
        aggregates.refresh(sourceId, relativePath)
    }

    private suspend fun awaitPause() {
        while (paused) {
            currentCoroutineContext().ensureActive()
            delay(PAUSE_POLL_MS)
        }
    }

    private fun isSafeName(name: String): Boolean {
        if (name.isBlank() || name == "." || name == "..") return false
        if (name.contains('/') || name.contains('\\')) return false
        return !name.startsWith(".")
    }

    private fun listingPermits(source: LocalShelfSource): Int =
        if (source.kind == LocalSourceKind.FILE_PATH) {
            FILE_PATH_LISTING_PERMITS
        } else {
            SAF_LISTING_PERMITS
        }

    private fun LocalShelfEntry.toExistingChild(): LocalExistingChild {
        val parsedKind = runCatching { LocalEntryKind.valueOf(kind) }.getOrDefault(LocalEntryKind.DIR)
        return LocalExistingChild(
            path = path,
            name = name,
            kind = parsedKind,
            size = size,
            modifiedAt = modifiedAt,
            format = format,
            isPresent = isPresent,
        )
    }

    private fun markSourceScanning(sourceId: String) {
        sourceRepository.updateSource(sourceId) {
            it.copy(lastScanStatus = LocalScanStatus.SCANNING, lastError = null)
        }
    }

    private fun markSourceDone(sourceId: String, dirCount: Int, error: String? = null) {
        sourceRepository.updateSource(sourceId) {
            it.copy(
                lastScanStatus = LocalScanStatus.DONE,
                lastScanAt = System.currentTimeMillis(),
                lastError = error,
                lastDirCount = dirCount,
            )
        }
    }

    private fun markSourceIdle(sourceId: String) {
        sourceRepository.updateSource(sourceId) {
            it.copy(lastScanStatus = LocalScanStatus.IDLE)
        }
    }

    private fun markSourceError(sourceId: String, message: String) {
        sourceRepository.updateSource(sourceId) {
            it.copy(
                lastScanStatus = LocalScanStatus.ERROR,
                lastError = message,
                lastScanAt = System.currentTimeMillis(),
            )
        }
        _state.update {
            it.copy(
                running = false,
                paused = false,
                error = message,
                version = it.version + 1,
            )
        }
    }

    /**
     * 一次扫描会话的共享状态：目录队列、预取窗口和聚合计数。
     *
     * [persistQueue] 为 false 时（懒加载单层）不读写断点队列。
     */
    private inner class ScanSession(
        val source: LocalShelfSource,
        val counters: Counters,
        private val persistQueue: Boolean,
        val status: MutableMap<String, String>,
        private val prefetch: MutableMap<String, Deferred<List<FileDoc>?>>,
        /** 目录行上一次的 `scanState`；用于确认“连续两次空扫”。 */
        private val dirScanStates: MutableMap<String, String>,
        private val semaphore: Semaphore,
        /** 本次扫描写入计划的失效基准；见 [LocalShelfIndexInvalidation]。 */
        val scanStartedAt: Long,
        private val scope: CoroutineScope,
    ) {
        val prefetchWindow: Int =
            if (source.kind == LocalSourceKind.FILE_PATH) FILE_PATH_PREFETCH_WINDOW else SAF_PREFETCH_WINDOW

        /** 已确认只含子目录的父目录；子目录不应各自被识别成漫画书。 */
        val chapterContainers = HashSet<String>()

        /** 源根读取失败的具体原因，供状态栏显示，而不是笼统的“无法读取”。 */
        var rootFailureReason: String? = null
            private set

        suspend fun list(dir: FileDoc): List<FileDoc>? =
            semaphore.withPermit { LocalShelfSaf.listStrict(dir) }

        suspend fun fail(path: String, reason: String) {
            markError(path)
            counters.errors++
            if (path.isEmpty()) rootFailureReason = reason
        }

        fun wasEmptySuspect(path: String): Boolean =
            dirScanStates[path] == LocalShelfDirScanState.EMPTY_SUSPECT

        suspend fun markEmptySuspect(path: String) {
            setDirScanState(path, LocalShelfDirScanState.EMPTY_SUSPECT)
        }

        suspend fun clearEmptySuspect(path: String) {
            setDirScanState(path, LocalShelfDirScanState.DONE)
        }

        private suspend fun setDirScanState(path: String, state: String) {
            dirScanStates[path] = state
            if (path.isEmpty()) {
                sourceRepository.updateSource(source.id) {
                    it.copy(emptyRootScanSuspect = state == LocalShelfDirScanState.EMPTY_SUSPECT)
                }
            } else {
                dao.updateDirScanState(source.id, path, state, System.currentTimeMillis())
            }
        }

        fun prefetchDir(path: String, doc: FileDoc) {
            if (prefetch.containsKey(path)) return
            prefetch[path] = scope.async { list(doc) }
        }

        suspend fun awaitPrefetch(path: String): List<FileDoc>? =
            prefetch.remove(path)?.await()

        fun cancelPrefetch(path: String) {
            prefetch.remove(path)?.cancel()
        }

        fun cancelAllPrefetch() {
            prefetch.values.forEach { it.cancel() }
            prefetch.clear()
        }

        suspend fun markScanning(path: String) = setStatus(path, LocalShelfScanQueueStatus.SCANNING)

        suspend fun markDone(path: String) = setStatus(path, LocalShelfScanQueueStatus.DONE)

        suspend fun markError(path: String) = setStatus(path, LocalShelfScanQueueStatus.ERROR)

        suspend fun enqueue(children: List<LocalScannedChild>) {
            if (!persistQueue || children.isEmpty()) return
            val now = System.currentTimeMillis()
            queueDao.enqueueAll(
                children.map { child ->
                    LocalShelfScanQueueEntry(
                        sourceId = source.id,
                        path = child.path,
                        depth = LocalShelfPath.depth(child.path),
                        status = LocalShelfScanQueueStatus.PENDING,
                        updatedAt = now,
                    )
                }
            )
            for (child in children) {
                if (status[child.path] == null) {
                    status[child.path] = LocalShelfScanQueueStatus.PENDING
                }
            }
        }

        private suspend fun setStatus(path: String, value: String) {
            if (!persistQueue) return
            val now = System.currentTimeMillis()
            val updated = queueDao.updateStatus(source.id, path, value, now)
            if (updated == 0) {
                queueDao.enqueueAll(
                    listOf(
                        LocalShelfScanQueueEntry(
                            sourceId = source.id,
                            path = path,
                            depth = LocalShelfPath.depth(path),
                            status = value,
                            updatedAt = now,
                        )
                    )
                )
            }
            status[path] = value
        }
    }

    private class Counters {
        var dirs: Int = 0
        var books: Int = 0
        var errors: Int = 0
    }

    private companion object {
        const val SAF_LISTING_PERMITS = 3
        const val FILE_PATH_LISTING_PERMITS = 6
        const val SAF_PREFETCH_WINDOW = 3
        const val FILE_PATH_PREFETCH_WINDOW = 4
        const val PAUSE_POLL_MS = 200L
    }
}
