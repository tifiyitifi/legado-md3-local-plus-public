package io.legado.app.localplus.localshelf.data

import androidx.room.withTransaction
import androidx.sqlite.db.SimpleSQLiteQuery
import io.legado.app.constant.AppLog
import io.legado.app.constant.AppPattern
import io.legado.app.data.entities.Book
import io.legado.app.data.repository.BookRepository
import io.legado.app.domain.usecase.DeleteBooksUseCase
import io.legado.app.exception.NoBooksDirException
import io.legado.app.localplus.localshelf.domain.LocalArchiveEntries
import io.legado.app.localplus.localshelf.domain.LocalEntryClassifier
import io.legado.app.localplus.localshelf.domain.LocalEntryKind
import io.legado.app.localplus.localshelf.domain.LocalShelfActions
import io.legado.app.localplus.localshelf.domain.LocalShelfBookInfo
import io.legado.app.localplus.localshelf.domain.LocalShelfErrorCode
import io.legado.app.localplus.localshelf.domain.hasLocalShelfReadingProgress
import io.legado.app.localplus.localshelf.domain.LocalShelfFailure
import io.legado.app.localplus.localshelf.domain.LocalShelfItem
import io.legado.app.localplus.localshelf.domain.LocalShelfPage
import io.legado.app.localplus.localshelf.domain.LocalShelfPath
import io.legado.app.localplus.localshelf.domain.LocalShelfQuerySpec
import io.legado.app.localplus.localshelf.domain.LocalShelfSource
import io.legado.app.localplus.localshelf.domain.LocalShelfSqlBuilder
import io.legado.app.localplus.localshelf.domain.LocalSortKey
import io.legado.app.model.localBook.LocalBook
import io.legado.app.model.localBook.LocalMangaFiles
import io.legado.app.utils.ArchiveUtils
import io.legado.app.utils.FileDoc
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

data class LocalOpenResult(
    val book: Book,
    val bookCount: Int,
)

data class LocalOpenable(
    val uri: String,
    val mimeType: String?,
    val displayName: String,
)

/**
 * 已物化且源文件仍可解析时直接复用 Book。
 *
 * [LocalBook.importFile] / [LocalBook.importMangaDirectory] 在书籍已存在时会重建目录，
 * 重复打开会丢阅读进度；因此导入前必须先短路，只在未物化或文件失效时重新导入。
 */
internal fun shouldReuseMaterializedBook(
    bookUrl: String?,
    bookExists: Boolean,
    fileResolvable: Boolean,
): Boolean = !bookUrl.isNullOrBlank() && bookExists && fileResolvable

/**
 * 本地书库的读写门面：分页查询 + 打开时懒物化 Book + 失效条目修复。
 *
 * ViewModel 不直接碰 DAO / LocalBook；平台文件解析与导入都留在这一层。
 */
class LocalShelfRepository(
    private val db: LocalShelfDatabase,
    private val dao: LocalShelfEntryDao,
    private val bookRepository: BookRepository,
    private val binder: LocalShelfBookBinder,
    private val aggregates: LocalShelfAggregates,
    private val deleteBooksUseCase: DeleteBooksUseCase,
    private val invalidation: LocalShelfIndexInvalidation,
) {

    suspend fun count(spec: LocalShelfQuerySpec): Int {
        val query = LocalShelfSqlBuilder.count(spec)
        return dao.queryCount(SimpleSQLiteQuery(query.sql, query.args.toTypedArray()))
    }

    suspend fun page(
        spec: LocalShelfQuerySpec,
        sources: List<LocalShelfSource>,
    ): LocalShelfPage {
        // count 与 rows 必须是同一快照；扫描写回可能正好落在两次查询之间。
        val (total, rows) = db.withTransaction {
            val count = LocalShelfSqlBuilder.count(spec)
            val total = dao.queryCount(SimpleSQLiteQuery(count.sql, count.args.toTypedArray()))
            val page = LocalShelfSqlBuilder.page(spec)
            val rows = dao.queryEntries(SimpleSQLiteQuery(page.sql, page.args.toTypedArray()))
            total to rows
        }
        val books = bookRepository.getBooksByUrls(rows.mapNotNull { it.bookUrl }.toSet())
            .associateBy { it.bookUrl }
        val sourceNames = sources.associate { it.id to it.displayName }
        val sourceRoots = sources.associate { it.id to LocalShelfSaf.readableRoot(it) }
        return LocalShelfPage(
            items = rows.map { it.toItem(sourceNames, sourceRoots, books[it.bookUrl]) },
            total = total,
        )
    }

    suspend fun openEntry(
        source: LocalShelfSource,
        entry: LocalShelfEntry,
    ): Result<LocalOpenResult> = withContext(Dispatchers.IO) {
        val doc = LocalShelfSaf.resolve(source, entry.path)
        if (doc == null) {
            dao.markAbsent(source.id, listOf(entry.path))
            return@withContext Result.failure(LocalShelfFailure(LocalShelfErrorCode.ENTRY_MISSING))
        }
        val existingUrl = entry.bookUrl?.takeIf { it.isNotBlank() }
        val existing = existingUrl?.let { bookRepository.getBook(it) }
        if (shouldReuseMaterializedBook(existingUrl, existing != null, fileResolvable = true)) {
            return@withContext Result.success(LocalOpenResult(book = existing!!, bookCount = 1))
        }
        try {
            val books = if (entry.kind == LocalEntryKind.MANGA_DIR.name) {
                listOf(LocalBook.importMangaDirectory(doc))
            } else {
                LocalBook.importFiles(doc.uri)
            }
            val book = books.firstOrNull()
                ?: throw LocalShelfFailure(LocalShelfErrorCode.NO_OPENABLE_BOOK)
            dao.updateBookUrl(source.id, entry.path, book.bookUrl)
            Result.success(LocalOpenResult(book = book, bookCount = books.size))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    /**
     * 把索引条目物化为书架书籍，但不打开阅读器。
     *
     * 已物化的条目直接复用现有 Book：[LocalBook.importFile] 在书籍已存在时会重建目录，
     * 重复调用会丢阅读进度，所以这里必须在调用导入前短路。
     */
    suspend fun ensureBook(
        source: LocalShelfSource,
        entry: LocalShelfEntry,
    ): Result<Book> = withContext(Dispatchers.IO) {
        try {
            val existingUrl = entry.bookUrl?.takeIf { it.isNotBlank() }
            if (existingUrl != null) {
                val existing = bookRepository.getBook(existingUrl)
                if (existing != null) return@withContext Result.success(existing)
            }
            val doc = LocalShelfSaf.resolve(source, entry.path)
            if (doc == null) {
                dao.markAbsent(source.id, listOf(entry.path))
                return@withContext Result.failure(LocalShelfFailure(LocalShelfErrorCode.ENTRY_MISSING))
            }
            val kind = runCatching { LocalEntryKind.valueOf(entry.kind) }
                .getOrDefault(LocalEntryKind.DIR)
            val book = when (kind) {
                LocalEntryKind.BOOK, LocalEntryKind.ARCHIVE -> LocalBook.importFile(doc.uri)
                LocalEntryKind.MANGA_DIR -> LocalBook.importMangaDirectory(doc)
                else -> return@withContext Result.failure(
                    LocalShelfFailure(LocalShelfErrorCode.NO_OPENABLE_BOOK),
                )
            }
            dao.updateBookUrl(source.id, entry.path, book.bookUrl)
            Result.success(book)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    /**
     * 图片型压缩包没有可枚举的书籍条目，应沿用原来的漫画压缩包导入路径，而不是报错。
     */
    suspend fun isMangaArchive(
        source: LocalShelfSource,
        entry: LocalShelfEntry,
    ): Boolean = withContext(Dispatchers.IO) {
        val doc = LocalShelfSaf.resolve(source, entry.path) ?: return@withContext false
        try {
            LocalMangaFiles.isMangaArchive(doc)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            false
        }
    }

    /** 列出压缩包内可作为书籍打开的条目名；只读取索引，不解压。 */
    suspend fun listArchiveBookNames(
        source: LocalShelfSource,
        entry: LocalShelfEntry,
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        try {
            val doc = LocalShelfSaf.resolve(source, entry.path)
                ?: return@withContext Result.failure(LocalShelfFailure(LocalShelfErrorCode.ENTRY_MISSING))
            val names = ArchiveUtils.getArchiveFilesName(doc) { it.matches(AppPattern.bookFileRegex) }
            Result.success(LocalArchiveEntries.bookNames(names))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    /** 打开用户选中的压缩包条目；只把这一本解压到设置里的书籍保存位置。 */
    suspend fun openArchiveEntry(
        source: LocalShelfSource,
        entry: LocalShelfEntry,
        name: String,
    ): Result<LocalOpenResult> = withContext(Dispatchers.IO) {
        importArchiveAction(source, entry) { doc ->
            val books = LocalBook.importArchiveFile(doc.uri, filter = { it == name })
            val book = books.firstOrNull()
                ?: throw LocalShelfFailure(LocalShelfErrorCode.ARCHIVE_NO_BOOKS)
            dao.updateBookUrl(source.id, entry.path, book.bookUrl)
            LocalOpenResult(book = book, bookCount = books.size)
        }
    }

    /** 加入书架但不打开阅读器；同样只解压选中的那一本。 */
    suspend fun ensureArchiveBook(
        source: LocalShelfSource,
        entry: LocalShelfEntry,
        name: String,
    ): Result<Book> = withContext(Dispatchers.IO) {
        importArchiveAction(source, entry) { doc ->
            val books = LocalBook.importArchiveFile(doc.uri, filter = { it == name })
            val book = books.firstOrNull()
                ?: throw LocalShelfFailure(LocalShelfErrorCode.ARCHIVE_NO_BOOKS)
            dao.updateBookUrl(source.id, entry.path, book.bookUrl)
            book
        }
    }

    private inline fun <T> importArchiveAction(
        source: LocalShelfSource,
        entry: LocalShelfEntry,
        action: (FileDoc) -> T,
    ): Result<T> {
        val doc = LocalShelfSaf.resolve(source, entry.path)
            ?: return Result.failure(LocalShelfFailure(LocalShelfErrorCode.ENTRY_MISSING))
        return try {
            Result.success(action(doc))
        } catch (e: CancellationException) {
            throw e
        } catch (_: NoBooksDirException) {
            Result.failure(LocalShelfFailure(LocalShelfErrorCode.NO_BOOKS_DIR))
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    suspend fun openMangaDirectory(
        source: LocalShelfSource,
        entry: LocalShelfEntry,
    ): Result<LocalOpenResult> = withContext(Dispatchers.IO) {
        val doc = LocalShelfSaf.resolve(source, entry.path)
        if (doc == null) {
            dao.markAbsent(source.id, listOf(entry.path))
            return@withContext Result.failure(LocalShelfFailure(LocalShelfErrorCode.DIR_MISSING))
        }
        val existingUrl = entry.bookUrl?.takeIf { it.isNotBlank() }
        val existing = existingUrl?.let { bookRepository.getBook(it) }
        if (shouldReuseMaterializedBook(existingUrl, existing != null, fileResolvable = true)) {
            return@withContext Result.success(LocalOpenResult(book = existing!!, bookCount = 1))
        }
        try {
            val book = LocalBook.importMangaDirectory(doc)
            dao.updateBookUrl(source.id, entry.path, book.bookUrl)
            Result.success(LocalOpenResult(book = book, bookCount = 1))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    /** 系统分享/打开用的 URI 与 MIME；不在这里启动 Activity。 */
    suspend fun openableInfo(
        source: LocalShelfSource,
        entry: LocalShelfEntry,
    ): Result<LocalOpenable> = withContext(Dispatchers.IO) {
        val doc = LocalShelfSaf.resolve(source, entry.path)
            ?: return@withContext Result.failure(LocalShelfFailure(LocalShelfErrorCode.ENTRY_MISSING))
        Result.success(
            LocalOpenable(
                uri = doc.toString(),
                mimeType = LocalShelfActions.mimeTypeOf(doc.name),
                displayName = doc.name,
            )
        )
    }

    /**
     * 彻底删除单个源文件：先删磁盘文件，再删书架记录和索引。
     * Book 用 deleteOriginal = false，避免二次删除已删掉的文件。
     */
    suspend fun deleteFile(
        source: LocalShelfSource,
        entry: LocalShelfEntry,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            // resolve 返回 null 可能是文件已不存在，也可能是 SAF 读权限失效。后者若继续
            // 往下走会删掉书架记录和阅读进度却报成功，因此这里一律按失败处理，保持 fail-closed。
            val doc = LocalShelfSaf.resolve(source, entry.path)
                ?: return@withContext Result.failure(
                    LocalShelfFailure(LocalShelfErrorCode.DELETE_FILE_FAILED),
                )
            if (!LocalShelfSaf.deleteFile(doc)) {
                return@withContext Result.failure(
                    LocalShelfFailure(LocalShelfErrorCode.DELETE_FILE_FAILED),
                )
            }
            entry.bookUrl?.takeIf { it.isNotBlank() }?.let { bookUrl ->
                // 文件已经删除；Book/索引同步失败不能把成功删除报成失败，也不应让异常
                // 冒出协程。下一次扫描/打开会重新对齐。
                runCatching {
                    deleteBooksUseCase.execute(setOf(bookUrl), deleteOriginal = false)
                }.onFailure {
                    AppLog.put("删除本地文件后同步书籍失败: $bookUrl", it)
                }
            }
            dao.deleteByPath(source.id, entry.path)
            // 索引行删除之后再打标记：任何在写入前开始的扫描都读到过旧行，
            // 其 scanStartedAt 早于标记时间，旧计划提交时会被拦下。
            invalidation.invalidate(source.id, entry.path)
            aggregates.refreshLineage(source.id, LocalShelfPath.parentPath(entry.path).orEmpty())
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            AppLog.put("删除本地文件失败: ${entry.path}", e)
            Result.failure(e)
        }
    }

    suspend fun deleteSource(sourceId: String) {
        invalidation.invalidateSubtree(sourceId, "")
        dao.deleteBySource(sourceId)
    }

    suspend fun deleteDeeperThan(sourceId: String, depth: Int) {
        invalidation.invalidateSubtree(sourceId, "")
        dao.deleteDeeperThan(sourceId, depth)
    }

    suspend fun sourceCounts(sourceId: String): Pair<Int, Int> {
        return dao.countBooks(sourceId) to dao.countDirs(sourceId)
    }

    suspend fun setHidden(sourceId: String, path: String, hidden: Boolean) {
        dao.updateHidden(sourceId, path, hidden)
    }

    suspend fun findEntry(sourceId: String, path: String): LocalShelfEntry? =
        dao.findByPath(sourceId, path)

    suspend fun countAbsent(): Int = dao.countAllAbsent()

    /** 删除全部失效索引行；书籍记录与磁盘文件都不动。 */
    suspend fun cleanupAbsent(): Int = withContext(Dispatchers.IO) {
        dao.deleteAllAbsent()
    }

    /**
     * 从本地书库移除条目。
     *
     * [removeBookFromShelf] 为 true 时同时删掉已物化的 Book 和阅读进度；索引和原文件之外
     * 没有任何副作用。索引行本身一定删除，重新扫描目录可以再次加入。
     */
    suspend fun removeEntry(
        sourceId: String,
        path: String,
        removeBookFromShelf: Boolean,
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val entry = dao.findByPath(sourceId, path) ?: return@withContext false
            if (removeBookFromShelf) {
                entry.bookUrl?.takeIf { it.isNotBlank() }?.let { bookUrl ->
                    runCatching {
                        deleteBooksUseCase.execute(setOf(bookUrl), deleteOriginal = false)
                    }.onFailure {
                        AppLog.put("移除本地书库条目时删除书籍失败: $bookUrl", it)
                    }
                }
            }
            dao.deleteByPath(sourceId, path)
            // 删除提交后再打标记：并发扫描若在写入前读到旧行，旧计划不能把它写回。
            invalidation.invalidate(sourceId, path)
            aggregates.refreshLineage(sourceId, LocalShelfPath.parentPath(entry.path).orEmpty())
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            AppLog.put("移除本地书库条目失败: $sourceId/$path", e)
            false
        }
    }

    /**
     * 移出书架，但保留本地书库索引。
     *
     * 条目回到「未打开」状态，仍在本地书库可见；原文件与索引行都不动。
     */
    suspend fun removeFromShelf(sourceId: String, path: String): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val entry = dao.findByPath(sourceId, path) ?: return@withContext false
                val bookUrl = entry.bookUrl?.takeIf { it.isNotBlank() }
                    ?: return@withContext false
                runCatching {
                    deleteBooksUseCase.execute(setOf(bookUrl), deleteOriginal = false)
                }.onFailure {
                    AppLog.put("移出书架时删除书籍失败: $bookUrl", it)
                }
                dao.updateBookUrl(sourceId, path, null)
                // 清空提交后再打标记：扫描可能已经读到旧 bookUrl，旧计划必须被拦。
                invalidation.invalidate(sourceId, path)
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                AppLog.put("移出书架失败: $sourceId/$path", e)
                false
            }
        }

    /**
     * 把失效条目重新定位到源内同一文件的新路径。
     *
     * 路径是身份的一部分，因此这里只接受源内路径；已打开的书按新位置迁移 Book 主键，
     * 阅读进度与分组保持不变。
     */
    suspend fun relinkEntry(
        source: LocalShelfSource,
        entry: LocalShelfEntry,
        newPath: String,
    ): Result<LocalShelfEntry> = withContext(Dispatchers.IO) {
        val kind = runCatching { LocalEntryKind.valueOf(entry.kind) }
            .getOrDefault(LocalEntryKind.DIR)
        if (kind == LocalEntryKind.DIR) {
            return@withContext Result.failure(LocalShelfFailure(LocalShelfErrorCode.DIR_ENTRY_RELINK))
        }
        val path = LocalShelfPath.normalize(newPath)
        if (path.isEmpty()) {
            return@withContext Result.failure(LocalShelfFailure(LocalShelfErrorCode.RELINK_OUTSIDE_SOURCE))
        }
        if (path == entry.path) return@withContext Result.success(entry)

        val doc = LocalShelfSaf.resolve(source, path)
            ?: return@withContext Result.failure(LocalShelfFailure(LocalShelfErrorCode.RELINK_TARGET_MISSING))
        val expectsDir = kind == LocalEntryKind.MANGA_DIR
        if (doc.isDir != expectsDir) {
            return@withContext Result.failure(
                LocalShelfFailure(
                    if (expectsDir) {
                        LocalShelfErrorCode.RELINK_PICK_MANGA_DIR
                    } else {
                        LocalShelfErrorCode.RELINK_PICK_FILE
                    },
                ),
            )
        }

        val existing = dao.findByPath(source.id, path)
        if (existing != null &&
            existing.id != entry.id &&
            !existing.bookUrl.isNullOrBlank()
        ) {
            // 目标位置已有物化 Book 时不能覆盖：下面的事务只会删掉目标索引行，不会迁移
            // 对方的阅读进度；源行随后以 bookUrl=null 落库，再打开时会把对方的 Book 清空重建。
            return@withContext Result.failure(LocalShelfFailure(LocalShelfErrorCode.RELINK_TARGET_OCCUPIED))
        }

        val oldBookUrl = entry.bookUrl
        val newBookUrl = doc.toString()
        val rebound = !oldBookUrl.isNullOrBlank() && oldBookUrl != newBookUrl
        if (rebound && !binder.rebind(oldBookUrl, newBookUrl, doc.name)) {
            return@withContext Result.failure(LocalShelfFailure(LocalShelfErrorCode.RELINK_TARGET_CONFLICT))
        }

        val name = LocalShelfPath.name(path)
        val updated = entry.copy(
            path = path,
            parentPath = LocalShelfPath.parentPath(path),
            depth = LocalShelfPath.depth(path),
            name = name,
            sortKey = LocalSortKey.of(name, isDir = false),
            kind = if (expectsDir) {
                entry.kind
            } else {
                LocalEntryClassifier.classify(name, isDir = false)?.name ?: entry.kind
            },
            format = LocalEntryClassifier.format(name),
            size = doc.size,
            modifiedAt = doc.lastModified,
            isPresent = true,
            lastSeenAt = System.currentTimeMillis(),
            bookUrl = when {
                oldBookUrl.isNullOrBlank() -> oldBookUrl
                oldBookUrl == newBookUrl -> oldBookUrl
                else -> newBookUrl
            },
        )
        try {
            db.withTransaction {
                // 只有 rebind 成功后才允许清掉目标位置的未打开重复行；否则冲突失败会
                // 留下“目标行已删、旧行仍失效”的孤儿。
                if (existing != null && existing.id != entry.id) {
                    dao.deleteByPath(source.id, path)
                }
                dao.upsertAll(listOf(updated))
            }
        } catch (e: Throwable) {
            withContext(NonCancellable) {
                if (rebound) {
                    runCatching { binder.rebind(newBookUrl, oldBookUrl, entry.name) }
                }
            }
            throw e
        }
        aggregates.refreshLineage(source.id, LocalShelfPath.parentPath(entry.path).orEmpty())
        aggregates.refreshLineage(source.id, LocalShelfPath.parentPath(path).orEmpty())
        Result.success(dao.findByPath(source.id, path) ?: updated)
    }

    private fun LocalShelfEntry.toItem(
        sourceNames: Map<String, String>,
        sourceRoots: Map<String, String>,
        book: Book?,
    ): LocalShelfItem {
        val kind = runCatching { LocalEntryKind.valueOf(kind) }.getOrDefault(LocalEntryKind.DIR)
        return LocalShelfItem(
            key = "$sourceId:$path",
            sourceId = sourceId,
            sourceName = sourceNames[sourceId] ?: "",
            path = path,
            name = name,
            displayName = LocalEntryClassifier.displayName(name, kind == LocalEntryKind.DIR),
            kind = kind,
            format = format,
            size = size,
            modifiedAt = modifiedAt,
            isPresent = isPresent,
            bookCount = if (kind == LocalEntryKind.DIR) totalBookCount else 0,
            dirCount = if (kind == LocalEntryKind.DIR) totalDirCount else 0,
            sourceRoot = sourceRoots[sourceId].orEmpty(),
            totalBytes = totalBytes,
            book = book?.toBookInfo(),
        )
    }

    private fun Book.toBookInfo(): LocalShelfBookInfo {
        val total = totalChapterNum
        val fraction = if (total > 0) {
            (durChapterIndex.toFloat() / total.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        val isUnread = !hasLocalShelfReadingProgress(durChapterIndex, durChapterPos)
        val progressText = if (isUnread) {
            null
        } else {
            when {
                total > 0 -> "${min(durChapterIndex + 1, total)}/$total"
                durChapterTitle.isNullOrBlank() -> null
                else -> durChapterTitle
            }
        }
        return LocalShelfBookInfo(
            bookUrl = bookUrl,
            name = name,
            author = author,
            coverUrl = customCoverUrl?.takeIf { it.isNotBlank() } ?: coverUrl,
            progressText = progressText,
            progressFraction = max(0f, fraction),
            isUnread = isUnread,
        )
    }
}
