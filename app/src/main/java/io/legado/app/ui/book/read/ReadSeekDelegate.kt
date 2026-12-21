package io.legado.app.ui.book.read

import io.legado.app.data.repository.ReadSettingsRepository
import io.legado.app.feature.reader.core.navigation.ReaderChapterPagePosition
import io.legado.app.feature.reader.core.navigation.ReaderChapterPaginationSnapshot
import io.legado.app.model.ReadBook
import kotlin.random.Random

/**
 * 浮窗页信息最终采用的章节页码。
 *
 * 顺序：当前章 Compose 位置 → 当前章分页快照 → 控制器直接页数。直接页数只有总数，
 * 页码回退到第 1 页；它用于切章/重排后快照暂时缺失的窗口，避免显示 0 / 0。
 */
internal data class ChapterPageInfo(
    val chapterIndex: Int,
    val pageIndex: Int,
    val pageCount: Int,
)

internal fun resolveChapterPageInfo(
    currentChapterIndex: Int,
    composePagePosition: ReaderChapterPagePosition?,
    snapshot: ReaderChapterPaginationSnapshot?,
    snapshotChapterPosition: Int,
    directPageCount: Int,
): ChapterPageInfo? {
    composePagePosition?.takeIf { it.chapterIndex == currentChapterIndex }?.let {
        return ChapterPageInfo(it.chapterIndex, it.pageIndex, it.pageCount)
    }
    snapshot?.let {
        return ChapterPageInfo(
            chapterIndex = it.chapterIndex,
            pageIndex = it.pageIndex(snapshotChapterPosition),
            pageCount = it.pageCount,
        )
    }
    return directPageCount.takeIf { it > 0 }?.let {
        ChapterPageInfo(currentChapterIndex, pageIndex = 0, pageCount = it)
    }
}

/**
 * 底栏进度条定位域。
 *
 * 三种行为（本章页数 / 章节位置 / 全书进度）的刻度换算、松手提交和
 * “整书估算到达后重新取数”都收在这里；VM 只保留 `_seekState` 这个宿主状态
 * 和一条 `update { }` 通道，不再散落一套私有算法。
 */
class ReadSeekDelegate(
    private val readSettingsRepository: ReadSettingsRepository,
    private val random: Random = Random.Default,
    private val updateSeekState: (transform: (ReadSeekUiState) -> ReadSeekUiState) -> Unit,
) {

    /**
     * 快照刷新（切章/换书/估算校正）：按当前行为重新算刻度。
     *
     * [composePagePosition] 由宿主传入而不是复制一份状态：滚动时它比 `durPageIndex` 新。
     */
    fun publish(composePagePosition: ReaderChapterPagePosition?) {
        val behavior = behavior()
        val wholeBook = if (behavior == "book") currentWholeBookPageState(composePagePosition) else null
        val page = currentChapterPage(composePagePosition)
        updateSeekState { current ->
            current.copy(
                seekProgress = if (behavior == "book") {
                    wholeBook?.let { (it.currentPage - 1).coerceAtLeast(0) } ?: 0
                } else {
                    chapterProgress(behavior, composePagePosition)
                },
                seekMax = if (behavior == "book") {
                    wholeBook?.let { (it.totalPages - 1).coerceAtLeast(0) } ?: 0
                } else {
                    chapterMax(behavior, composePagePosition)
                },
                readingAnchorAvailable = ReadBook.hasReadingAnchor(),
                seekEstimated = wholeBook?.estimated == true,
                chapterPageIndex = page?.pageIndex ?: 0,
                chapterPageCount = page?.pageCount ?: 0,
                chapterPageChapterIndex = page?.chapterIndex ?: -1,
            )
        }
    }

    /**
     * Compose 阅读页跨页：只更新刻度，不重建 UiState。
     *
     * 滚动热路径每跨一页调用一次，调用方已做 250ms 尾随节流。
     */
    fun publishComposeProgress(position: ReaderChapterPagePosition?) {
        val page = position?.takeIf { it.chapterIndex == ReadBook.durChapterIndex } ?: return
        updateSeekState { current ->
            val base = current.copy(
                chapterPageIndex = page.pageIndex,
                chapterPageCount = page.pageCount,
                chapterPageChapterIndex = page.chapterIndex,
            )
            when (behavior()) {
                "page" -> base.copy(
                    seekProgress = page.pageIndex,
                    seekMax = page.pageCount.coerceAtLeast(1) - 1,
                )

                "book" -> {
                    val state = ReadBook.getWholeBookPageState(page.chapterIndex, page.pageIndex)
                    if (state == null) {
                        base
                    } else {
                        base.copy(
                            seekProgress = (state.currentPage - 1).coerceAtLeast(0),
                            seekMax = (state.totalPages - 1).coerceAtLeast(0),
                            seekEstimated = state.estimated,
                        )
                    }
                }

                else -> base
            }
        }
    }

    /** 全书进度条松手：估算区间内随机取页，反查目标章，保存阅读锚点后跳转。 */
    fun seekToWholeBookPage(pageIndex: Int) {
        val targetPage = ReadBook.locateWholeBookPageInterval(pageIndex)
            ?.randomPage(random)
            ?: pageIndex
        ReadBook.locateWholeBookPage(targetPage)?.let { target ->
            ReadBook.saveReadingAnchorBeforeChapterJump(target.chapterIndex)
        }
        ReadBook.skipToWholeBookPage(targetPage)
    }

    /** 切换进度条行为：整书页码估算/分页的按需启停。 */
    fun onProgressBarBehaviorChanged() {
        ReadBook.updateWholeBookPageDemand()
    }

    private fun chapterProgress(
        behavior: String,
        composePagePosition: ReaderChapterPagePosition?,
    ): Int =
        if (behavior == "page") {
            seekPageIndex(composePagePosition)
        } else {
            ReadBook.durChapterIndex
        }

    private fun chapterMax(
        behavior: String,
        composePagePosition: ReaderChapterPagePosition?,
    ): Int =
        if (behavior == "page") {
            composePagePosition?.takeIf { it.chapterIndex == ReadBook.durChapterIndex }
                ?.pageCount
                ?.minus(1)
                ?: 0
        } else {
            ReadBook.chapterSize - 1
        }

    /** Compose 阅读页位置优先（滚动时比 durPageIndex 新），否则回退到会话分页。 */
    private fun seekPageIndex(composePagePosition: ReaderChapterPagePosition?): Int =
        composePagePosition?.takeIf { it.chapterIndex == ReadBook.durChapterIndex }
            ?.pageIndex
            ?: ReadBook.durPageIndex

    private fun currentWholeBookPageState(composePagePosition: ReaderChapterPagePosition?) =
        ReadBook.getWholeBookPageState(
            ReadBook.durChapterIndex,
            seekPageIndex(composePagePosition),
        )

    private fun currentChapterPage(
        composePagePosition: ReaderChapterPagePosition?,
    ): ChapterPageInfo? = resolveChapterPageInfo(
        currentChapterIndex = ReadBook.durChapterIndex,
        composePagePosition = composePagePosition,
        snapshot = ReadBook.readerPagination(),
        snapshotChapterPosition = ReadBook.durChapterPos,
        directPageCount = ReadBook.directReaderChapterPageCount(ReadBook.durChapterIndex),
    )

    private fun behavior(): String =
        readSettingsRepository.currentSettings.progressBarBehavior
}
