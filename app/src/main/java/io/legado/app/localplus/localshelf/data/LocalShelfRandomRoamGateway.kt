package io.legado.app.localplus.localshelf.data

import io.legado.app.constant.AppLog
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookChapter
import io.legado.app.data.repository.BookRepository
import io.legado.app.domain.gateway.RandomRoamLocalBookGateway
import io.legado.app.feature.reader.core.random.RandomRoamScope
import io.legado.app.help.book.isAudio
import io.legado.app.help.book.isImage
import io.legado.app.help.book.isLocal
import io.legado.app.help.book.isLocalManga
import io.legado.app.help.book.isPdf
import io.legado.app.help.book.isVideo
import io.legado.app.localplus.localshelf.domain.LocalEntryKind
import io.legado.app.localplus.localshelf.domain.LocalShelfPath
import io.legado.app.localplus.localshelf.domain.LocalShelfSource
import io.legado.app.localplus.localshelf.settings.LocalShelfSourceRepository
import io.legado.app.model.localBook.LocalBook
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.random.Random

/**
 * 随机漫游的本地书库实现。
 *
 * 只取 `kind = BOOK` 且格式非 PDF 的索引行；多本压缩包和漫画目录不参与文本阅读器随机。
 * 命中未打开的书时用 [LocalShelfRepository.ensureBook] 物化，并补齐目录：物化只写书籍行，
 * 目录要等第一次打开阅读器才解析，没有目录就无法随机落点。
 */
class LocalShelfRandomRoamGateway(
    private val sourceRepository: LocalShelfSourceRepository,
    private val repository: LocalShelfRepository,
    private val entryDao: LocalShelfEntryDao,
    private val bookRepository: BookRepository,
) : RandomRoamLocalBookGateway {

    override suspend fun randomBook(
        scope: RandomRoamScope,
        excludeBookUrl: String?,
        excludeBookUrls: Set<String>,
    ): Book? = withContext(Dispatchers.IO) {
        val query = resolveQuery(scope) ?: return@withContext null
        val exclusions = normalizeExclusions(excludeBookUrl, excludeBookUrls)
        // 排除集合不大时直接交给 SQL；超过绑定参数预算时按 id 分页扫描全部候选行，
        // 在 Kotlin 侧过滤后做蓄水池抽样。不能只用少量随机样本：书架远大于本地池时，
        // 固定 8×32 次取样会把“仅本地”的书显著低估甚至完全抽不到。
        if (exclusions.size <= MAX_SQL_EXCLUSIONS) {
            val candidates = entryDao.randomBookCandidates(
                sourceIds = query.sourceIds,
                excludeBookUrl = excludeBookUrl,
                excludedBookUrls = exclusions.toList().ifEmpty { listOf(NO_EXCLUDED_BOOK_URL) },
                directorySourceId = query.directorySourceId,
                directoryPath = query.directoryPath,
                directoryRecursive = query.directoryRecursive,
                directoryPrefix = query.directoryPrefix,
                limit = CANDIDATE_BATCH,
            )
            return@withContext materializeFirst(query, candidates, excludeBookUrl, exclusions)
        }
        materializeFirst(
            query = query,
            candidates = sampleLargeExclusionCandidates(query, excludeBookUrl, exclusions),
            excludeBookUrl = excludeBookUrl,
            exclusions = exclusions,
        )
    }

    private suspend fun materializeFirst(
        query: LocalQuery,
        candidates: List<LocalShelfEntry>,
        excludeBookUrl: String?,
        exclusions: Set<String>,
    ): Book? {
        for (entry in candidates) {
            val entryUrl = entry.bookUrl
            if (entryUrl != null && entryUrl in exclusions) continue
            val source = query.sources[entry.sourceId] ?: continue
            val book = repository.ensureBook(source, entry).getOrNull() ?: continue
            if (book.bookUrl == excludeBookUrl) continue
            if (book.bookUrl in exclusions) continue
            if (!book.supportsRandomRoam()) continue
            // 文件损坏或目录为空时换下一条，避免返回一本只能弹“没有章节”的书。
            if (ensureChapters(book).isEmpty()) continue
            return book
        }
        return null
    }

    /**
     * 分页扫描全部候选行并做蓄水池抽样。
     *
     * 只保留 [LARGE_SET_SAMPLE_SIZE] 条样本，避免把 1 万本书全部读进内存；排除集合只在
     * Kotlin 侧判断，未物化行（bookUrl 为空）仍参与抽样，选中后再 `ensureBook`。
     */
    private suspend fun sampleLargeExclusionCandidates(
        query: LocalQuery,
        excludeBookUrl: String?,
        exclusions: Set<String>,
    ): List<LocalShelfEntry> {
        val sample = ArrayList<LocalShelfEntry>(LARGE_SET_SAMPLE_SIZE)
        var seen = 0
        var offset = 0
        while (true) {
            val page = entryDao.randomBookCandidatePage(
                sourceIds = query.sourceIds,
                excludeBookUrl = excludeBookUrl,
                directorySourceId = query.directorySourceId,
                directoryPath = query.directoryPath,
                directoryRecursive = query.directoryRecursive,
                directoryPrefix = query.directoryPrefix,
                limit = LARGE_SET_SCAN_PAGE,
                offset = offset,
            )
            for (entry in page) {
                val url = entry.bookUrl
                if (excludeBookUrl != null && url == excludeBookUrl) continue
                if (url != null && url in exclusions) continue
                seen++
                if (sample.size < LARGE_SET_SAMPLE_SIZE) {
                    sample += entry
                } else {
                    val index = Random.nextInt(seen)
                    if (index < LARGE_SET_SAMPLE_SIZE) sample[index] = entry
                }
            }
            offset += page.size
            if (page.size < LARGE_SET_SCAN_PAGE) break
        }
        sample.shuffle(Random.Default)
        return sample
    }

    override suspend fun countCandidates(
        scope: RandomRoamScope,
        excludeBookUrl: String?,
        excludeBookUrls: Set<String>,
    ): Int = withContext(Dispatchers.IO) {
        val query = resolveQuery(scope) ?: return@withContext 0
        val total = entryDao.countRandomBookCandidates(
            sourceIds = query.sourceIds,
            excludeBookUrl = excludeBookUrl,
            excludedBookUrls = listOf(NO_EXCLUDED_BOOK_URL),
            directorySourceId = query.directorySourceId,
            directoryPath = query.directoryPath,
            directoryRecursive = query.directoryRecursive,
            directoryPrefix = query.directoryPrefix,
        )
        val exclusions = normalizeExclusions(excludeBookUrl, excludeBookUrls)
        if (exclusions.isEmpty()) return@withContext total
        // 总数按行计，已上架命中数也按行计；分块求和即可得到“仅本地”的行数。
        var excluded = 0
        exclusions.chunked(MAX_SQL_EXCLUSIONS).forEach { chunk ->
            excluded += entryDao.countRandomBookCandidatesByBookUrls(
                sourceIds = query.sourceIds,
                excludeBookUrl = excludeBookUrl,
                bookUrls = chunk,
                directorySourceId = query.directorySourceId,
                directoryPath = query.directoryPath,
                directoryRecursive = query.directoryRecursive,
                directoryPrefix = query.directoryPrefix,
            )
        }
        (total - excluded).coerceAtLeast(0)
    }

    override suspend fun ensureChapters(book: Book): List<BookChapter> =
        withContext(Dispatchers.IO) {
            val persisted = bookRepository.getChapters(book.bookUrl)
            if (!shouldEnsureLocalChapters(book, persisted)) return@withContext persisted
            try {
                val chapters = LocalBook.getChapterList(book)
                bookRepository.replaceChaptersAndUpdateBook(book, chapters)
                chapters
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                AppLog.put("随机漫游补目录失败: ${e.localizedMessage}", e)
                emptyList()
            }
        }

    override suspend fun resolveDirectoryScope(
        book: Book,
        recursive: Boolean,
    ): RandomRoamScope.LocalDirectory? = withContext(Dispatchers.IO) {
        val sources = enabledSources()
        if (sources.isEmpty()) return@withContext null
        val entry = entryDao.findByBookUrl(book.bookUrl)
            .firstOrNull { candidate ->
                candidate.isPresent &&
                    candidate.kind == LocalEntryKind.BOOK.name &&
                    sources.containsKey(candidate.sourceId)
            }
            ?: return@withContext null
        val source = sources[entry.sourceId] ?: return@withContext null
        val directory = LocalShelfPath.parent(entry.path).orEmpty()
        RandomRoamScope.LocalDirectory(
            sourceId = entry.sourceId,
            path = directory,
            recursive = recursive,
            displayPath = LocalShelfSaf.readablePath(
                root = LocalShelfSaf.readableRoot(source),
                relativePath = directory,
            ),
        )
    }

    private fun resolveQuery(scope: RandomRoamScope): LocalQuery? {
        val sources = enabledSources()
        if (sources.isEmpty()) return null
        return when (scope) {
            RandomRoamScope.Bookshelf -> null
            RandomRoamScope.LocalShelf,
            RandomRoamScope.LocalAndBookshelf -> LocalQuery(
                sources = sources,
                sourceIds = sources.keys.toList(),
            )

            is RandomRoamScope.LocalDirectory -> {
                if (!sources.containsKey(scope.sourceId)) return null
                LocalQuery(
                    sources = sources,
                    sourceIds = listOf(scope.sourceId),
                    directorySourceId = scope.sourceId,
                    directoryPath = scope.path,
                    directoryRecursive = scope.recursive,
                    directoryPrefix = if (scope.path.isBlank()) {
                        "%"
                    } else {
                        "${LocalShelfPath.likePrefix(scope.path)}/%"
                    },
                )
            }
        }
    }

    private fun enabledSources() = sourceRepository.currentSettings.sources
        .filter { it.enabled }
        .associateBy { it.id }

    private fun normalizeExclusions(
        excludeBookUrl: String?,
        excludeBookUrls: Set<String>,
    ): Set<String> = buildSet {
        excludeBookUrl?.takeIf { it.isNotBlank() }?.let(::add)
        excludeBookUrls.filterTo(this) { it.isNotBlank() }
    }

    private fun Book.supportsRandomRoam(): Boolean =
        !isImage && !isAudio && !isVideo && !isPdf && !isLocalManga

    private data class LocalQuery(
        val sources: Map<String, LocalShelfSource>,
        val sourceIds: List<String>,
        val directorySourceId: String? = null,
        val directoryPath: String? = null,
        val directoryRecursive: Boolean = true,
        val directoryPrefix: String? = null,
    )

    private companion object {
        /** 一次多取几条，前几条文件失效时还能继续尝试。 */
        const val CANDIDATE_BATCH = 8

        /** 单条 SQL 最多绑定的排除 URL 数，给 sourceIds 和目录参数留出余量。 */
        const val MAX_SQL_EXCLUSIONS = 500

        /** 排除集合超过参数预算时，分页扫描全部候选行并做蓄水池抽样。 */
        const val LARGE_SET_SCAN_PAGE = 512
        const val LARGE_SET_SAMPLE_SIZE = 24
    }
}

/**
 * 只有「本地文件书 + 还没有持久化目录」才需要补解析。
 *
 * 在线书目录由书源提供，物化/加入书架不会缺；本地书物化只写书籍行，目录要等首次打开，
 * 这里就是那次补解析的判定。
 */
internal fun shouldEnsureLocalChapters(book: Book, persisted: List<BookChapter>): Boolean =
    persisted.isEmpty() && book.isLocal
