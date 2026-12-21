package io.legado.app.domain.gateway

import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookChapter
import io.legado.app.feature.reader.core.random.RandomRoamScope

/**
 * 随机漫游的本地书库取数入口。
 *
 * 阅读器只依赖这个契约；实现放在本地书库侧，负责索引查询、启用源过滤、目录过滤和按需物化，
 * 避免 Room/SAF 细节渗进阅读核心。
 */
interface RandomRoamLocalBookGateway {

    /**
     * 从本地书库随机取一本可阅读的文本书，按需物化。
     *
     * [scope] 只接受 [RandomRoamScope.LocalShelf]、[RandomRoamScope.LocalAndBookshelf] 或
     * [RandomRoamScope.LocalDirectory]；[RandomRoamScope.Bookshelf] 由阅读器自己的书架仓库处理。
     *
     * @param excludeBookUrl 当前正在读的书，避免随机到原地；未物化的书不受影响。
     * @param excludeBookUrls 额外排除的书（本地+书架并集去重时传书架已有 URL）。
     * @return 没有候选或物化失败时返回 null。
     */
    suspend fun randomBook(
        scope: RandomRoamScope,
        excludeBookUrl: String?,
        excludeBookUrls: Set<String> = emptySet(),
    ): Book?

    /** [randomBook] 的候选数，用于本地+书架按池大小加权；[excludeBookUrls] 语义相同。 */
    suspend fun countCandidates(
        scope: RandomRoamScope,
        excludeBookUrl: String?,
        excludeBookUrls: Set<String> = emptySet(),
    ): Int

    /**
     * 保证本地文件书在随机前有目录。
     *
     * 本地书物化（[randomBook] 或“加入书架”）只写书籍行，目录要等第一次打开阅读器才解析；
     * 未打开的本地书因此没有章节可随机。这里按需补解析并落库，其他书直接返回已持久化目录。
     *
     * @return 目录；非本地书、文件不可读或解析失败时返回空列表。
     */
    suspend fun ensureChapters(book: Book): List<BookChapter>

    /**
     * 把当前书所在的本地目录解析成范围；当前书不在本地书库索引里时返回 null。
     *
     * [recursive] 为 true 时包含子目录，否则只取目录下的直接文件。
     */
    suspend fun resolveDirectoryScope(
        book: Book,
        recursive: Boolean,
    ): RandomRoamScope.LocalDirectory?
}
