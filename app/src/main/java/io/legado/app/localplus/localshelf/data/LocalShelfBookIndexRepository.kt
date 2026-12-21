package io.legado.app.localplus.localshelf.data

import io.legado.app.domain.gateway.LocalShelfBookIndexGateway
import io.legado.app.localplus.localshelf.domain.LocalEntryKind
import io.legado.app.localplus.localshelf.domain.LocalShelfPath

/**
 * 删除书籍后同步本地书库索引。
 *
 * 只按 `bookUrl` 反向查找索引行：单文件条目的 bookUrl 就是源文件 URI；普通压缩包条目
 * 的 bookUrl 是解压出来的书籍 URI；漫画压缩包/漫画目录的 bookUrl 又是源文件/目录本身。
 * 因此删除原文件时不能只看 kind：普通压缩包解压书只清空 bookUrl，源文件型条目才删行。
 */
class LocalShelfBookIndexRepository(
    private val dao: LocalShelfEntryDao,
    private val aggregates: LocalShelfAggregates,
    private val invalidation: LocalShelfIndexInvalidation,
) : LocalShelfBookIndexGateway {

    override suspend fun isIndexedBook(bookUrl: String): Boolean =
        bookUrl.isNotBlank() && dao.findByBookUrl(bookUrl).isNotEmpty()

    override suspend fun onBookRemoved(
        bookUrl: String,
        deleteOriginal: Boolean,
        sourceIsBookUrl: Boolean,
    ) {
        if (bookUrl.isBlank()) return
        val entries = dao.findByBookUrl(bookUrl)
        entries.forEach { entry ->
            val kind = runCatching { LocalEntryKind.valueOf(entry.kind) }.getOrNull()
            if (deleteOriginal && (kind == LocalEntryKind.BOOK || sourceIsBookUrl)) {
                dao.deleteByPath(entry.sourceId, entry.path)
                aggregates.refreshLineage(
                    entry.sourceId,
                    LocalShelfPath.parentPath(entry.path).orEmpty(),
                )
            } else {
                dao.updateBookUrl(entry.sourceId, entry.path, null)
            }
            // 删除/清空提交后打标：并发扫描若在写入前读到旧行，旧 plan 会被拦下。
            invalidation.invalidate(entry.sourceId, entry.path)
        }
    }
}
