package io.legado.app.localplus.localshelf.data

import io.legado.app.data.AppDatabase
import io.legado.app.help.book.BookHelp
import io.legado.app.help.book.canSafelyRebindTo
import io.legado.app.help.book.removeLocalUriCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 把已打开的本地书籍迁到新文件位置。
 *
 * 与 [io.legado.app.model.localBook.LocalBook] 的失效同名复用语义保持一致：
 * 保留分组与阅读进度，清掉旧目录（正文偏移对新文件没有意义），并迁移图片缓存目录。
 * 与同名复用不同，这里用「路径变化」作为判据，因此文件改名也能接回原来的 Book。
 */
class LocalShelfBookBinder(private val appDb: AppDatabase) {

    /**
     * @param newOriginName 新文件名；用于后续按文件名重新定位。
     * @return true 表示索引行应指向 [newBookUrl]（包含「本来就没有 Book 行」的情况）；
     *   false 表示目标位置与另一本书冲突，调用方应保留旧值。
     */
    suspend fun rebind(
        oldBookUrl: String,
        newBookUrl: String,
        newOriginName: String? = null,
    ): Boolean = withContext(Dispatchers.IO) {
        if (oldBookUrl == newBookUrl) return@withContext true
        val oldBook = appDb.bookDao.getBook(oldBookUrl) ?: return@withContext true
        if (!oldBook.canSafelyRebindTo(newBookUrl)) return@withContext false
        val newBook = oldBook.copy(
            bookUrl = newBookUrl,
            originName = newOriginName ?: oldBook.originName,
            // 触发 isLocalModified：旧目录的章节偏移对新文件无效，必须重新解析
            latestChapterTime = 0,
        )
        appDb.runInTransaction {
            appDb.bookChapterDao.delByBook(oldBookUrl)
            appDb.bookDao.replace(oldBook, newBook)
            BookHelp.updateCacheFolder(oldBook, newBook)
        }
        oldBook.removeLocalUriCache()
        newBook.removeLocalUriCache()
        true
    }
}
