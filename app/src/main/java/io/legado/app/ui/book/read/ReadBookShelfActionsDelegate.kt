package io.legado.app.ui.book.read

import android.content.Context
import io.legado.app.R
import io.legado.app.domain.gateway.LocalShelfBookIndexGateway
import io.legado.app.domain.usecase.DeleteBooksUseCase
import io.legado.app.help.book.isLocal
import io.legado.app.model.CacheBook
import io.legado.app.model.ReadAloud
import io.legado.app.model.ReadBook
import io.legado.app.service.BaseReadAloudService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 底栏「移出书架 / 彻底删除」域。
 *
 * 两个动作都先弹确认框，确认后才动 Book；删除当前书后立即结束阅读页，
 * 否则会话里残留的自动保存会继续写一本已经不存在的书。
 */
internal class ReadBookShelfActionsDelegate(
    private val context: Context,
    private val scope: CoroutineScope,
    private val deleteBooksUseCase: DeleteBooksUseCase,
    private val localShelfBookIndexGateway: LocalShelfBookIndexGateway,
    private val inBookshelf: () -> Boolean,
    private val showDialog: (ReadBookDialog) -> Unit,
    private val dismissDialog: () -> Unit,
    private val finish: () -> Unit,
    private val emitToast: (String) -> Unit,
) {

    /** 合并管理框「选中即执行」，双击时只允许第一个确认进入删除流程。 */
    private val actionGate = ReadBookShelfActionGate()

    fun requestBookManage() {
        val book = ReadBook.book ?: return
        scope.launch {
            val fromLocalShelf = isFromLocalShelf(book.bookUrl)
            if (ReadBook.book?.bookUrl != book.bookUrl) return@launch
            // 选择框本身就是确认：选项写清后果，选中即执行
            showDialog(
                ReadBookDialog.BookManage(
                    bookName = book.name,
                    inBookshelf = inBookshelf(),
                    isLocal = book.isLocal,
                    fromLocalShelf = fromLocalShelf,
                )
            )
        }
    }

    fun requestRemoveFromShelf() {
        val book = ReadBook.book ?: return
        if (!inBookshelf()) return
        scope.launch {
            val fromLocalShelf = isFromLocalShelf(book.bookUrl)
            if (!inBookshelf() || ReadBook.book?.bookUrl != book.bookUrl) return@launch
            showDialog(ReadBookDialog.ConfirmRemoveFromShelf(book.name, fromLocalShelf))
        }
    }

    fun confirmRemoveFromShelf(fromLocalShelf: Boolean) {
        val book = ReadBook.book ?: return
        if (!actionGate.tryStart()) return
        dismissDialog()
        scope.launch(Dispatchers.IO) {
            val result = runCatching {
                // 只删书架记录与阅读进度，本地文件保留
                deleteBooksUseCase.execute(setOf(book.bookUrl), deleteOriginal = false)
            }
            withContext(Dispatchers.Main) {
                result.fold(
                    onSuccess = {
                        stopReadAloudIfPlaying(book.bookUrl)
                        ReadBook.clearCurrentBook()
                        emitToast(
                            context.getString(
                                if (fromLocalShelf) {
                                    R.string.read_book_removed_from_shelf_local_shelf
                                } else {
                                    R.string.read_book_removed_from_shelf
                                }
                            )
                        )
                        finish()
                    },
                    onFailure = {
                        actionGate.finish()
                        reportFailure(it)
                    },
                )
            }
        }
    }

    fun requestDeleteBook() {
        val book = ReadBook.book ?: return
        scope.launch {
            val fromLocalShelf = isFromLocalShelf(book.bookUrl)
            if (ReadBook.book?.bookUrl != book.bookUrl) return@launch
            showDialog(
                ReadBookDialog.ConfirmDeleteBook(
                    bookName = book.name,
                    isLocal = book.isLocal,
                    fromLocalShelf = fromLocalShelf,
                )
            )
        }
    }

    fun confirmDeleteBook() {
        val book = ReadBook.book ?: return
        if (!actionGate.tryStart()) return
        val isLocal = book.isLocal
        dismissDialog()
        scope.launch(Dispatchers.IO) {
            val result = runCatching {
                // 在线书的下载目录不会随 Book 一起删除，这里显式清掉，
                // 才让「彻底删除」和「移出书架」有区别。
                if (!isLocal) CacheBook.removeAwait(context, book.bookUrl)
                deleteBooksUseCase.execute(setOf(book.bookUrl), deleteOriginal = true)
            }
            withContext(Dispatchers.Main) {
                result.fold(
                    onSuccess = {
                        stopReadAloudIfPlaying(book.bookUrl)
                        ReadBook.clearCurrentBook()
                        emitToast(context.getString(R.string.read_book_deleted))
                        finish()
                    },
                    onFailure = {
                        actionGate.finish()
                        reportFailure(it)
                    },
                )
            }
        }
    }

    /**
     * 删除/移出书架后 Book 会被清空，closeReadBook 已无法再判断朗读归属；
     * 必须在清空之前按保存下来的 bookUrl 显式停止朗读。
     */
    private fun stopReadAloudIfPlaying(bookUrl: String) {
        if (shouldStopReadAloudForDeletedBook(
                isReadAloudRunning = BaseReadAloudService.isRun,
                ownsDeletedBook = ReadAloud.bookSession.owns(bookUrl),
            )
        ) {
            ReadAloud.stop(context)
        }
    }

    private suspend fun isFromLocalShelf(bookUrl: String): Boolean =
        withContext(Dispatchers.IO) {
            runCatching { localShelfBookIndexGateway.isIndexedBook(bookUrl) }
                .getOrDefault(false)
        }

    private fun reportFailure(error: Throwable) {
        val message = error.localizedMessage?.takeIf { it.isNotBlank() }
        emitToast(
            listOf(context.getString(R.string.delete_failed), message).filterNotNull()
                .joinToString("\n"),
        )
    }
}

/** 只有正在朗读的正是被删除的书时才需要停止；其他书的后台朗读不受影响。 */
internal fun shouldStopReadAloudForDeletedBook(
    isReadAloudRunning: Boolean,
    ownsDeletedBook: Boolean,
): Boolean = isReadAloudRunning && ownsDeletedBook

/** 书籍管理确认的防重入门闩：一次只允许一个删除/移出动作在飞行中。 */
internal class ReadBookShelfActionGate {

    private var inFlight = false

    @Synchronized
    fun tryStart(): Boolean {
        if (inFlight) return false
        inFlight = true
        return true
    }

    @Synchronized
    fun finish() {
        inFlight = false
    }
}
