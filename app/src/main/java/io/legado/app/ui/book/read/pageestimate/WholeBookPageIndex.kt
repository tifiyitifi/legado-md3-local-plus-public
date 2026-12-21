package io.legado.app.ui.book.read.pageestimate

import kotlin.math.ceil
import kotlin.random.Random

class WholeBookPageIndex(
    private val chapterCount: Int,
) {
    private var cumulativePages: IntArray? = null
    private val exactFlags = BooleanArray(chapterCount)
    private var exactChapterCount = 0
    private var firstInexactIndex = 0

    val isInitialized: Boolean
        get() = cumulativePages != null

    fun initialize(pageCounts: IntArray, exactChapters: Set<Int> = emptySet()) {
        require(pageCounts.size == chapterCount)
        var total = 0
        cumulativePages = IntArray(chapterCount) { index ->
            total += pageCounts[index].coerceAtLeast(1)
            total
        }
        exactFlags.fill(false)
        exactChapterCount = 0
        exactChapters.forEach { index ->
            if (index in exactFlags.indices && !exactFlags[index]) {
                exactFlags[index] = true
                exactChapterCount++
            }
        }
        firstInexactIndex = 0
        advanceFirstInexactIndex()
    }

    fun correct(chapterIndex: Int, realPageCount: Int): Boolean {
        val pages = cumulativePages ?: return false
        if (chapterIndex !in pages.indices) return false

        val pageOffset = if (chapterIndex == 0) 0 else pages[chapterIndex - 1]
        val oldPageCount = pages[chapterIndex] - pageOffset
        val correctedPageCount = realPageCount.coerceAtLeast(1)
        val delta = correctedPageCount - oldPageCount
        val becameExact = !exactFlags[chapterIndex]
        if (becameExact) {
            exactFlags[chapterIndex] = true
            exactChapterCount++
            if (chapterIndex == firstInexactIndex) advanceFirstInexactIndex()
        }
        if (delta != 0) {
            for (index in chapterIndex until pages.size) {
                pages[index] += delta
            }
        }
        return becameExact || delta != 0
    }

    fun updateEstimatedPageCount(chapterIndex: Int, estimatedPageCount: Int): Boolean {
        val pages = cumulativePages ?: return false
        if (chapterIndex !in pages.indices || exactFlags[chapterIndex]) return false

        val pageOffset = if (chapterIndex == 0) 0 else pages[chapterIndex - 1]
        val oldPageCount = pages[chapterIndex] - pageOffset
        val delta = estimatedPageCount.coerceAtLeast(1) - oldPageCount
        if (delta == 0) return false

        for (index in chapterIndex until pages.size) {
            pages[index] += delta
        }
        return true
    }

    fun invalidateExact(chapterIndex: Int, estimatedPageCount: Int): Boolean {
        val pages = cumulativePages ?: return false
        if (chapterIndex !in pages.indices || !exactFlags[chapterIndex]) return false

        exactFlags[chapterIndex] = false
        exactChapterCount--
        firstInexactIndex = minOf(firstInexactIndex, chapterIndex)

        val pageOffset = if (chapterIndex == 0) 0 else pages[chapterIndex - 1]
        val oldPageCount = pages[chapterIndex] - pageOffset
        val delta = estimatedPageCount.coerceAtLeast(1) - oldPageCount
        if (delta != 0) {
            for (index in chapterIndex until pages.size) {
                pages[index] += delta
            }
        }
        return true
    }

    fun getChapterPageCount(chapterIndex: Int): Int? {
        val pages = cumulativePages ?: return null
        if (chapterIndex !in pages.indices) return null
        val pageOffset = if (chapterIndex == 0) 0 else pages[chapterIndex - 1]
        return pages[chapterIndex] - pageOffset
    }

    fun isExact(chapterIndex: Int): Boolean =
        chapterIndex in exactFlags.indices && exactFlags[chapterIndex]

    fun getState(chapterIndex: Int, localPageIndex: Int): WholeBookPageState? {
        val pages = cumulativePages ?: return null
        if (chapterIndex !in pages.indices) return null
        val pageOffset = if (chapterIndex == 0) 0 else pages[chapterIndex - 1]
        val chapterPageCount = pages[chapterIndex] - pageOffset
        val totalPages = pages.lastOrNull() ?: return null
        return WholeBookPageState(
            currentPage = (pageOffset + localPageIndex.coerceAtLeast(0) + 1)
                .coerceAtMost(totalPages),
            totalPages = totalPages,
            chapterPage = localPageIndex.coerceAtLeast(0) + 1,
            chapterPageCount = chapterPageCount,
            currentChapterExact = exactFlags[chapterIndex],
            allPreviousChaptersExact = chapterIndex <= firstInexactIndex,
            estimated = exactChapterCount < chapterCount,
        )
    }

    /**
     * 整书页码反查：0 基整书页 → 章号 + 章内页。
     *
     * 全书进度条只在松手时用它把刻度换成“章 + 章内比例”，所以越界值按端点夹取，
     * 不返回 null 让调用方到处判空；估算未初始化时才返回 null。
     */
    fun locate(wholePageIndex: Int): WholeBookPageLocation? {
        val pages = cumulativePages ?: return null
        if (pages.isEmpty()) return null
        val totalPages = pages.last()
        if (totalPages <= 0) return null
        val target = wholePageIndex.coerceIn(0, totalPages - 1)
        var low = 0
        var high = pages.lastIndex
        while (low < high) {
            val mid = (low + high) ushr 1
            if (pages[mid] <= target) low = mid + 1 else high = mid
        }
        val pageOffset = if (low == 0) 0 else pages[low - 1]
        return WholeBookPageLocation(
            chapterIndex = low,
            localPageIndex = target - pageOffset,
            chapterPageCount = pages[low] - pageOffset,
            totalPages = totalPages,
            chapterExact = exactFlags[low],
            allPreviousChaptersExact = low <= firstInexactIndex,
        )
    }

    /**
     * 全书进度条的“可跳区间”。
     *
     * 只有「目标章 exact 且它之前所有章都 exact」时才是单页；否则累计估算误差可能让
     * 目标页落在相邻页，给一个围绕目标页、限制在目标章内的区间。区间只在本章内随机，
     * 不跨章：跨章随机等于把一次点击变成另一段剧情，不是这里要解决的问题。
     */
    fun locateInterval(wholePageIndex: Int): WholeBookPageInterval? {
        val pages = cumulativePages ?: return null
        if (pages.isEmpty()) return null
        val totalPages = pages.last()
        if (totalPages <= 0) return null
        val target = wholePageIndex.coerceIn(0, totalPages - 1)
        val location = locate(target) ?: return null
        val pageOffset = target - location.localPageIndex
        if (location.chapterExact && location.allPreviousChaptersExact) {
            return WholeBookPageInterval(target, target, estimated = false)
        }
        if (location.chapterPageCount <= 1) {
            return WholeBookPageInterval(target, target, estimated = true)
        }
        val radius = ceil(location.chapterPageCount * INTERVAL_RADIUS_RATIO)
            .toInt()
            .coerceIn(MIN_INTERVAL_RADIUS, MAX_INTERVAL_RADIUS)
        val firstLocal = (location.localPageIndex - radius).coerceAtLeast(0)
        val lastLocal = (location.localPageIndex + radius)
            .coerceAtMost(location.chapterPageCount - 1)
        return WholeBookPageInterval(
            firstPage = pageOffset + firstLocal,
            lastPage = pageOffset + lastLocal,
            estimated = true,
        )
    }

    private fun advanceFirstInexactIndex() {
        while (firstInexactIndex < chapterCount && exactFlags[firstInexactIndex]) {
            firstInexactIndex++
        }
    }

    private companion object {
        const val INTERVAL_RADIUS_RATIO = 0.05f
        const val MIN_INTERVAL_RADIUS = 1
        const val MAX_INTERVAL_RADIUS = 30
    }
}

data class WholeBookPageState(
    val currentPage: Int,
    val totalPages: Int,
    val chapterPage: Int,
    val chapterPageCount: Int,
    val currentChapterExact: Boolean,
    val allPreviousChaptersExact: Boolean,
    val estimated: Boolean,
)

/**
 * 整书页码反查结果。
 *
 * [chapterContentLength] 由 `WholeBookPageCoordinator` 在已知章节正文长度时补齐，
 * 用于把“章内第几页”换算成章内字符位置；未知时为 null，跳章只能先落到章首再按比例校正。
 */
data class WholeBookPageLocation(
    val chapterIndex: Int,
    val localPageIndex: Int,
    val chapterPageCount: Int,
    val totalPages: Int,
    val chapterExact: Boolean,
    val allPreviousChaptersExact: Boolean = false,
    val chapterContentLength: Int? = null,
) {
    /** 章内进度的连续比例，0..1。单页章恒为 0，避免除零。 */
    val pageFraction: Float
        get() = if (chapterPageCount <= 1) {
            0f
        } else {
            localPageIndex.toFloat().coerceIn(0f, (chapterPageCount - 1).toFloat()) /
                (chapterPageCount - 1)
        }
}

/**
 * 全书进度条一次提交允许落点的页区间（0 基整书页），闭区间。
 *
 * [estimated] 为 true 表示区间来自估算；单页区间时调用方不需要随机。
 */
data class WholeBookPageInterval(
    val firstPage: Int,
    val lastPage: Int,
    val estimated: Boolean = false,
) {
    fun randomPage(random: Random): Int {
        val start = minOf(firstPage, lastPage)
        val end = maxOf(firstPage, lastPage)
        return if (start == end) start else random.nextInt(start, end + 1)
    }
}
