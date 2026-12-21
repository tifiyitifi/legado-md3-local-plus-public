package io.legado.app.feature.reader.core.random

import androidx.compose.runtime.Immutable

/**
 * 一次随机漫游落点。
 *
 * 历史队列只保存随机出来的位置，不保存「随机前的位置」。用户要看的是「我随机到过哪些地方」，
 * 而「回到随机前」由阅读页自己的阅读锚点负责，两者不是同一条历史。
 *
 * [chapterPos] 与书签/阅读进度同一口径（章内字符位置），跨书跳转时也靠它还原到同一页。
 */
@Immutable
data class RandomRoamStop(
    val bookUrl: String,
    val bookName: String,
    val chapterIndex: Int,
    val chapterPos: Int,
    val chapterTitle: String,
    val chapterCount: Int,
    val createdAt: Long,
    /** 产生这条落点的随机范围；遍历历史时用它恢复「书架随机」的取数范围。 */
    val scope: RandomRoamScope = RandomRoamScope.Bookshelf,
) {

    /** 用于面板里的百分比展示；章节数未知时退回 0。 */
    val percent: Int
        get() = if (chapterCount <= 0) {
            0
        } else {
            (((chapterIndex + 1).toLong() * 100L) / chapterCount).toInt().coerceIn(0, 100)
        }
}

/**
 * 随机漫游队列的纯逻辑。
 *
 * [entries] 按「旧 → 新」保存随机落点，[cursor] 指向当前所在的一条。随机跳转只追加，
 * 不截断游标之后的记录；[previous] / [next] 在两端溢出循环，因此历史永远不会走到尽头。
 * 所有函数都返回新状态，不修改入参，方便单测。
 */
data class RandomRoamHistoryState(
    /** 旧 → 新。 */
    val entries: List<RandomRoamStop> = emptyList(),
    val cursor: Int = -1,
) {
    val current: RandomRoamStop?
        get() = entries.getOrNull(cursor)

    /** 「上一个」的落点：游标前一条；已在第一条时回绕到最后一条。 */
    val previous: RandomRoamStop?
        get() = entries.getOrNull(previousIndex)

    /** 「下一个」的落点：游标后一条；已在最后一条时回绕到第一条。 */
    val next: RandomRoamStop?
        get() = entries.getOrNull(nextIndex)

    val previousIndex: Int
        get() = RandomRoamHistory.previousIndex(entries.size, cursor)

    val nextIndex: Int
        get() = RandomRoamHistory.nextIndex(entries.size, cursor)

    /** 只有一条记录时「上一个/下一个」都会回到自己，没有遍历意义。 */
    val canTraverse: Boolean
        get() = entries.size > 1
}

object RandomRoamHistory {

    /** 历史条目的硬上限；设置值在应用侧已收敛，这里再兜一次底。 */
    const val MIN_LIMIT = 10
    const val MAX_LIMIT = 300

    fun clampLimit(limit: Int): Int = limit.coerceIn(MIN_LIMIT, MAX_LIMIT)

    /**
     * 追加一条随机落点，游标移到最新。
     *
     * 不截断游标之后的条目：队列是「随机到过的地方」的完整记录，从中间某条再随机时，
     * 新落点仍然追加到队尾。超过 [limit] 时只丢最旧的一条。
     */
    fun push(
        state: RandomRoamHistoryState,
        stop: RandomRoamStop,
        limit: Int,
    ): RandomRoamHistoryState {
        val appended = state.entries + stop
        val capped = appended.takeLast(clampLimit(limit))
        return RandomRoamHistoryState(entries = capped, cursor = capped.lastIndex)
    }

    /** 只移动游标（点历史条目），不删除也不重排。 */
    fun moveCursor(state: RandomRoamHistoryState, index: Int): RandomRoamHistoryState =
        if (index in state.entries.indices) state.copy(cursor = index) else state

    /** 游标前一条；第一条回绕到最后一条。 */
    fun previous(state: RandomRoamHistoryState): RandomRoamHistoryState =
        if (state.canTraverse) {
            state.copy(cursor = previousIndex(state.entries.size, state.cursor))
        } else {
            state
        }

    /** 游标后一条；最后一条回绕到第一条。 */
    fun next(state: RandomRoamHistoryState): RandomRoamHistoryState =
        if (state.canTraverse) {
            state.copy(cursor = nextIndex(state.entries.size, state.cursor))
        } else {
            state
        }

    fun previousIndex(size: Int, cursor: Int): Int = when {
        size <= 0 -> -1
        cursor !in 0 until size -> size - 1
        else -> (cursor - 1 + size) % size
    }

    fun nextIndex(size: Int, cursor: Int): Int = when {
        size <= 0 -> -1
        cursor !in 0 until size -> 0
        else -> (cursor + 1) % size
    }

    fun clear(): RandomRoamHistoryState = RandomRoamHistoryState()
}
