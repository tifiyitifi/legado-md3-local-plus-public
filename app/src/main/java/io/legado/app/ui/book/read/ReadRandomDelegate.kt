package io.legado.app.ui.book.read

import android.content.Context
import io.legado.app.R
import io.legado.app.constant.AppLog
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookChapter
import io.legado.app.data.repository.BookRepository
import io.legado.app.domain.gateway.RandomRoamLocalBookGateway
import io.legado.app.feature.reader.core.random.RandomRoamScope
import io.legado.app.feature.reader.core.random.RandomRoamScopeChoice
import io.legado.app.feature.reader.core.random.RandomRoamStop
import io.legado.app.feature.reader.core.random.staticScopeOrNull
import io.legado.app.model.ReadBook
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

/**
 * 底栏「随机漫游」的取数与跳转。
 *
 * 随机落点本身在 [RandomReadingTargetPicker]（纯函数，可单测）；队列与浮窗状态在
 * [RandomRoamSession]（进程级单例，跨书不丢）。这里只负责取消上一次未完成的随机任务、
 * 查目录、追加队列，并把结果换成 `openChapter` 或 `ReadBookEffect.OpenBookAt`。
 *
 * 队列只保存随机出来的位置，不保存「随机前的位置」。因此「上一个/下一个」永远遍历随机
 * 历史；想回到随机前，用阅读页自己的阅读锚点。
 * 跨书跳转不在这里直接改 ReadBook 单例，否则导航栈仍停在旧书，返回和生命周期都会错位。
 */
internal class ReadRandomDelegate(
    private val context: Context,
    private val scope: CoroutineScope,
    private val bookRepository: BookRepository,
    private val localBookGateway: RandomRoamLocalBookGateway,
    private val roamSession: RandomRoamSession,
    private val openChapter: (chapterIndex: Int, chapterPos: Int) -> Unit,
    private val openBookAt: (
        bookUrl: String,
        chapterIndex: Int,
        chapterPos: Int,
        scope: RandomRoamScope,
    ) -> Unit,
    private val emitToast: (String) -> Unit,
    private val random: Random = Random.Default,
) {
    private var job: Job? = null
    /** 目录范围解析独立于随机跳转，避免用户紧接着点随机时把范围选择取消掉。 */
    private var scopeJob: Job? = null
    /** 当前书目录探测；换书后旧结果由 [ReadBook.book] 校验丢弃。 */
    private var directoryJob: Job? = null

    fun jump(target: RandomJumpTarget, historyIndex: Int = -1) {
        if (target == RandomJumpTarget.RoamOpen) {
            roamSession.open()
            return
        }
        if (roamSession.state.value.busy) return
        job?.cancel()
        roamSession.beginJump()
        job = scope.launch(Dispatchers.IO) {
            try {
                when (target) {
                    RandomJumpTarget.RoamBook -> roamCurrentBook()
                    RandomJumpTarget.RoamShelf -> roamShelfBook()
                    RandomJumpTarget.RoamPrevious -> traverseHistory(forward = false)
                    RandomJumpTarget.RoamNext -> traverseHistory(forward = true)
                    RandomJumpTarget.RoamJumpTo -> {
                        roamSession.moveCursor(historyIndex)
                        roamJumpTo(roamSession.state.value.current)
                    }

                    RandomJumpTarget.RoamOpen -> Unit
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.put("随机跳转失败", e)
                toast(R.string.random_jump_failed)
            } finally {
                withContext(NonCancellable + Dispatchers.Main) {
                    roamSession.endJump()
                }
            }
        }
    }

    /**
     * 手动切换「书架随机」的取数范围。
     *
     * 目录选项依赖当前书在本地书库索引里的路径，解析不到时保留旧范围并提示；静态范围
     * 直接写入会话，不需要等待任何 IO。
     */
    fun selectScope(choice: RandomRoamScopeChoice) {
        choice.staticScopeOrNull()?.let {
            roamSession.setScope(it)
            return
        }
        scopeJob?.cancel()
        scopeJob = scope.launch(Dispatchers.IO) {
            try {
                val book = ReadBook.book ?: return@launch toast(R.string.random_jump_no_book)
                val recursive = choice == RandomRoamScopeChoice.CurrentDirectoryRecursive
                val resolved = localBookGateway.resolveDirectoryScope(book, recursive)
                    ?: return@launch toast(R.string.random_roam_scope_no_directory)
                withContext(Dispatchers.Main) {
                    // 解析期间可能已跨书；迟到的目录不应改掉新书的范围。
                    if (ReadBook.book?.bookUrl != book.bookUrl) return@withContext
                    roamSession.setBookDirectory(resolved)
                    roamSession.setScope(resolved)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.put("随机范围解析失败", e)
                toast(R.string.random_jump_failed)
            }
        }
    }

    /**
     * 解析当前书所在目录，供范围弹窗判断目录选项是否可用、以及选中态比较 path。
     *
     * 文件选择器导入/WebDAV/压缩包提取的本地书没有索引路径，解析结果为 null，目录选项
     * 应禁用；解析是异步的，不阻塞阅读页首帧。
     */
    fun refreshBookDirectory(book: Book?) {
        directoryJob?.cancel()
        val bookUrl = book?.bookUrl
        if (bookUrl.isNullOrBlank()) {
            roamSession.setBookDirectory(null)
            return
        }
        directoryJob = scope.launch(Dispatchers.IO) {
            val directory = try {
                localBookGateway.resolveDirectoryScope(book, recursive = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.put("随机范围目录解析失败", e)
                null
            }
            withContext(Dispatchers.Main) {
                // 跨书交接后旧页的解析可能晚到；只接受当前书的结果。
                if (ReadBook.book?.bookUrl != bookUrl) return@withContext
                roamSession.setBookDirectory(directory)
            }
        }
    }

    // ── 随机落点 ──────────────────────────────────────────────────

    private suspend fun roamCurrentBook() {
        val book = ReadBook.book ?: return toast(R.string.random_jump_no_book)
        if (!book.supportsRandomInBook()) {
            return toast(R.string.random_jump_unsupported_book)
        }
        val chapters = chaptersOf(book)
        val target = RandomReadingTargetPicker.pick(book, chapters, random)
        val resolved = target ?: run {
            val chapterCount = ReadBook.chapterSize
            if (chapterCount <= 0) return toast(R.string.random_jump_no_chapters)
            RandomReadingTarget(random.nextInt(chapterCount), 0)
        }
        val stop = stopOf(
            book = book,
            target = resolved,
            chapterTitle = chapters.chapterTitle(resolved.chapterIndex),
            chapterCount = chapters.size,
            scope = roamSession.state.value.scope,
        )
        withContext(Dispatchers.Main) {
            if (ReadBook.book?.bookUrl != book.bookUrl) return@withContext
            ReadBook.saveReadingAnchorBeforeChapterJump(resolved.chapterIndex, resolved.chapterPos)
            roamSession.recordRandom(stop)
            openChapter(resolved.chapterIndex, resolved.chapterPos)
        }
    }

    /** 「书架随机」按当前落点的范围分派：书架、本地书库、并集或本地目录。 */
    private suspend fun roamShelfBook() {
        when (val scope = roamSession.state.value.scope) {
            RandomRoamScope.Bookshelf -> roamBookshelfBook()
            RandomRoamScope.LocalShelf -> roamLocalShelfBook(scope)
            RandomRoamScope.LocalAndBookshelf -> roamCombinedBook()
            is RandomRoamScope.LocalDirectory -> roamLocalShelfBook(scope)
        }
    }

    private suspend fun roamBookshelfBook() {
        val currentBook = ReadBook.book
        val currentUrl = currentBook?.bookUrl
        val shelfBooks = bookRepository.getReadableShelfBooks()
            .filter { it.supportsRandomInBook() }
        if (shelfBooks.isEmpty()) return toast(R.string.random_shelf_empty)

        val book = pickShelfBook(shelfBooks, currentUrl)
        if (book == null) {
            // 书架只有当前这本：退化为书内随机，跨书导航没有意义。
            return fallbackToCurrentOrToast(currentBook, R.string.random_shelf_empty)
        }
        openCrossBook(
            book = book,
            scope = RandomRoamScope.Bookshelf,
        )
    }

    /**
     * 本地书库随机：候选含未打开的书，命中后由 gateway 按需物化，再走和新路由同一条
     * [openBookAt] 通道。物化失败/候选为空时退化为书内随机，仍不行才提示为空。
     */
    private suspend fun roamLocalShelfBook(scope: RandomRoamScope) {
        val currentBook = ReadBook.book
        val currentUrl = currentBook?.bookUrl
        val book = localBookGateway.randomBook(scope, excludeBookUrl = currentUrl)
        if (book == null) {
            return fallbackToCurrentOrToast(currentBook, R.string.random_local_empty)
        }
        openCrossBook(book = book, scope = scope)
    }

    /**
     * 本地+书架：把两个池按 `bookUrl` 去重后，按池大小加权选本地还是书架。
     *
     * 本地候选里已经上架的书同时出现在书架池；这里把书架 URL 传给本地查询排除，权重和
     * 实际抽取都只使用“仅本地”的候选，避免同一本书被算两次。
     */
    private suspend fun roamCombinedBook() {
        val currentBook = ReadBook.book
        val currentUrl = currentBook?.bookUrl
        val shelfBooks = bookRepository.getReadableShelfBooks()
            .filter { it.supportsRandomInBook() }
        val shelfCandidates = shelfBooks.filter { it.bookUrl != currentUrl }
        val shelfUrls = shelfCandidates.mapTo(HashSet()) { it.bookUrl }
        val shelfCount = shelfCandidates.size
        val localCount = localBookGateway.countCandidates(
            scope = RandomRoamScope.LocalShelf,
            excludeBookUrl = currentUrl,
            excludeBookUrls = shelfUrls,
        )
        val total = shelfCount + localCount
        if (total <= 0) {
            return fallbackToCurrentOrToast(currentBook, R.string.random_combined_empty)
        }

        val pickLocal = pickCombinedLocalBucket(
            shelfCount = shelfCount,
            localCount = localCount,
            dice = if (shelfCount > 0 && localCount > 0) random.nextInt(total) else 0,
        )
        val localBook = if (pickLocal) {
            localBookGateway.randomBook(
                scope = RandomRoamScope.LocalShelf,
                excludeBookUrl = currentUrl,
                excludeBookUrls = shelfUrls,
            )
        } else {
            null
        }
        val book = localBook ?: pickShelfBook(shelfCandidates, currentUrl)
        if (book == null) {
            return fallbackToCurrentOrToast(currentBook, R.string.random_combined_empty)
        }
        openCrossBook(book = book, scope = RandomRoamScope.LocalAndBookshelf)
    }

    /** 避免在同一个漫游里上一本与下一本互相弹来弹去。 */
    private fun pickShelfBook(shelfBooks: List<Book>, currentUrl: String?): Book? {
        val others = shelfBooks.filter { it.bookUrl != currentUrl }
        if (others.isEmpty()) return null
        val lastBookUrl = roamSession.state.value.current?.bookUrl
        val withChapters = others.filter { it.totalChapterNum > 0 }.ifEmpty { others }
        val pool = if (withChapters.size > 1 && lastBookUrl != null) {
            withChapters.filter { it.bookUrl != lastBookUrl }.ifEmpty { withChapters }
        } else {
            withChapters
        }
        return pool.random(random)
    }

    private suspend fun openCrossBook(book: Book, scope: RandomRoamScope) {
        val chapters = chaptersOf(book)
        val target = RandomReadingTargetPicker.pick(book, chapters, random)
        val resolved = target ?: run {
            val chapterCount = book.totalChapterNum
            if (chapterCount <= 0) return toast(R.string.random_jump_no_chapters)
            RandomReadingTarget(random.nextInt(chapterCount), 0)
        }
        val stop = stopOf(
            book = book,
            target = resolved,
            chapterTitle = chapters.chapterTitle(resolved.chapterIndex),
            chapterCount = chapters.size,
            scope = scope,
        )
        withContext(Dispatchers.Main) {
            // 换路由前先把上一本的当前位置落库，避免跨书随机把原书进度留在旧内存。
            ReadBook.saveRead()
            roamSession.recordRandom(stop)
            roamSession.markRoamNavigation()
            openBookAt(
                book.bookUrl,
                resolved.chapterIndex,
                resolved.chapterPos,
                scope,
            )
        }
    }

    private suspend fun fallbackToCurrentOrToast(book: Book?, emptyRes: Int) {
        if (book != null && book.supportsRandomInBook()) {
            roamCurrentBook()
        } else {
            toast(emptyRes)
        }
    }

    // ── 遍历随机队列 ──────────────────────────────────────────────

    /**
     * 上一个 / 下一个。
     *
     * 游标在两端会溢出循环，所以这里不需要「到头」的判断；只有一条记录时两个方向都没有
     * 遍历意义，直接忽略。
     */
    private suspend fun traverseHistory(forward: Boolean) {
        if (!roamSession.state.value.canTraverse) return
        if (forward) roamSession.next() else roamSession.previous()
        roamJumpTo(roamSession.state.value.current)
    }

    /**
     * 跳到队列里的某个落点：同一本书走章内跳转，跨书换路由。
     *
     * 这里**不**追加队列：遍历历史本身不是一次新的随机，只有「本书随机 / 书架随机」才
     * 追加落点。下一次随机才由 [roamCurrentBook] / [roamShelfBook] 写队列。
     */
    private suspend fun roamJumpTo(stop: RandomRoamStop?) {
        if (stop == null) return
        withContext(Dispatchers.Main) {
            if (stop.bookUrl == ReadBook.book?.bookUrl) {
                ReadBook.saveReadingAnchorBeforeChapterJump(stop.chapterIndex, stop.chapterPos)
                openChapter(stop.chapterIndex, stop.chapterPos)
            } else {
                ReadBook.saveRead()
                roamSession.markRoamNavigation()
                openBookAt(stop.bookUrl, stop.chapterIndex, stop.chapterPos, stop.scope)
            }
        }
    }

    /**
     * 随机取章节：普通书用已持久化目录；本地书未打开过时由 gateway 解析并落库。
     */
    private suspend fun chaptersOf(book: Book): List<BookChapter> {
        val persisted = bookRepository.getChapters(book.bookUrl)
        if (persisted.isNotEmpty()) return persisted
        return localBookGateway.ensureChapters(book)
    }

    private fun stopOf(
        book: Book,
        target: RandomReadingTarget,
        chapterTitle: String,
        chapterCount: Int,
        scope: RandomRoamScope,
    ): RandomRoamStop = RandomRoamStop(
        bookUrl = book.bookUrl,
        bookName = book.name,
        chapterIndex = target.chapterIndex,
        chapterPos = target.chapterPos,
        chapterTitle = chapterTitle,
        chapterCount = chapterCount,
        createdAt = System.currentTimeMillis(),
        scope = scope,
    )

    private fun List<BookChapter>.chapterTitle(chapterIndex: Int): String =
        firstOrNull { it.index == chapterIndex }?.title.orEmpty()

    private fun toast(resId: Int) {
        emitToast(context.getString(resId))
    }
}

/**
 * 组合范围按池大小选本地还是书架。
 *
 * [dice] 由调用方在 `0 until shelfCount + localCount` 内随机；这里只做纯边界判定，便于
 * 用固定骰子覆盖空池和边界。`localCount` 已经是“仅本地”的数量，不包含书架重复项。
 */
internal fun pickCombinedLocalBucket(
    shelfCount: Int,
    localCount: Int,
    dice: Int,
): Boolean {
    if (localCount <= 0) return false
    if (shelfCount <= 0) return true
    return dice in 0 until (shelfCount + localCount) && dice < localCount
}
