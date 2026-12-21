package io.legado.app.ui.book.read

import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookChapter
import io.legado.app.help.book.offsetContentLength
import io.legado.app.help.book.parseContentLength
import kotlin.random.Random

/** 一次随机跳转的落点。`chapterPos` 是章内字符位置，和书签/阅读进度同一口径。 */
internal data class RandomReadingTarget(
    val chapterIndex: Int,
    val chapterPos: Int,
)

/**
 * 书内随机落点。
 *
 * 按章节字数加权而不是按章号均匀抽：长章在书里占的阅读时间更多，
 * 均匀抽章会让短章被明显高估。字数未知时退回本地字节长度/全书平均章长，
 * 保证没有 `wordCount` 的书也能抽到章内随机位置。
 */
internal object RandomReadingTargetPicker {

    fun pick(
        book: Book,
        chapters: List<BookChapter>,
        random: Random = Random.Default,
    ): RandomReadingTarget? {
        val readable = chapters.filter { it.index >= 0 && !it.isVolume }
        if (readable.isEmpty()) return null
        // 付费章可能直接触发购买流程，随机跳转应尽量避开；整本都锁定时才退回全量。
        val candidates = readable.filterNot { it.isVip && !it.isPay }.ifEmpty { readable }
        val fallbackLength = fallbackChapterLength(book, readable)
        val weights = candidates.map { chapterWeight(it, fallbackLength) }
        val totalWeight = weights.sumOf { it.toLong() }
        if (totalWeight <= 0L) return null

        var roll = random.nextLong(totalWeight)
        var chosen = candidates.last()
        for (index in candidates.indices) {
            roll -= weights[index]
            if (roll < 0L) {
                chosen = candidates[index]
                break
            }
        }
        val contentLength = chosen.wordCount.parseContentLength() ?: fallbackLength
        val position = if (contentLength > 1) {
            random.nextInt(contentLength)
        } else {
            0
        }
        return RandomReadingTarget(chosen.index, position)
    }

    private fun chapterWeight(chapter: BookChapter, fallbackLength: Int): Int {
        val parsed = chapter.wordCount.parseContentLength()
            ?: chapter.offsetContentLength()?.coerceAtMost(Int.MAX_VALUE.toLong())?.toInt()
        return (parsed ?: fallbackLength).coerceAtLeast(1)
    }

    private fun fallbackChapterLength(book: Book, chapters: List<BookChapter>): Int {
        val average = book.wordCount.parseContentLength()
            ?.div(chapters.size.coerceAtLeast(1))
        return average?.coerceAtLeast(MIN_FALLBACK_LENGTH) ?: DEFAULT_CHAPTER_LENGTH
    }

    private const val DEFAULT_CHAPTER_LENGTH = 2_000
    private const val MIN_FALLBACK_LENGTH = 200
}
