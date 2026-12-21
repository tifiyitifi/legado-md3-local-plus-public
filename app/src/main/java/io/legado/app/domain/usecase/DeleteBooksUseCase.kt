package io.legado.app.domain.usecase

import io.legado.app.constant.AppLog
import io.legado.app.domain.gateway.BookSourceCallbackGateway
import io.legado.app.domain.gateway.LocalBookGateway
import io.legado.app.domain.gateway.LocalShelfBookIndexGateway
import io.legado.app.domain.repository.BookDomainRepository

class DeleteBooksUseCase(
    private val bookRepository: BookDomainRepository,
    private val localBookGateway: LocalBookGateway,
    private val bookSourceCallbackGateway: BookSourceCallbackGateway,
    private val localShelfBookIndexGateway: LocalShelfBookIndexGateway,
) {

    suspend fun execute(bookUrls: Set<String>, deleteOriginal: Boolean): List<String> {
        if (bookUrls.isEmpty()) return emptyList()
        val books = bookRepository.getDeletableBooks(bookUrls)
        // 原文件删除失败时保留本地书库索引行（以及 bookUrl），让用户还能从本地书库重新
        // 打开/重新定位；否则文件还在磁盘上，索引入口却已经丢了。
        val failedOriginalDeletes = HashSet<String>()
        books.forEach { book ->
            if (book.isLocal) {
                val deleted = localBookGateway.deleteBook(book.bookUrl, deleteOriginal)
                if (deleteOriginal && !deleted) {
                    failedOriginalDeletes += book.bookUrl
                    AppLog.put("删除本地书籍原文件失败，保留本地书库索引入口: ${book.bookUrl}")
                }
            } else {
                bookSourceCallbackGateway.onDeleteFromShelf(book.bookUrl)
            }
            bookRepository.deleteChaptersByBook(book.bookUrl)
        }
        bookRepository.deleteBooks(books.map { it.bookUrl }.toSet())
        books.forEach { book ->
            if (book.bookUrl in failedOriginalDeletes) return@forEach
            // Book/文件已经删除；索引同步失败不应把整个删除报成失败，只记录日志，
            // 下一次扫描/进入本地书库时会重新对齐。
            runCatching {
                localShelfBookIndexGateway.onBookRemoved(
                    bookUrl = book.bookUrl,
                    deleteOriginal = deleteOriginal,
                    sourceIsBookUrl = book.sourceIsBookUrl,
                )
            }.onFailure {
                AppLog.put("同步本地书库索引失败: ${book.bookUrl}", it)
            }
        }
        return books.map { it.bookUrl }
    }
}
