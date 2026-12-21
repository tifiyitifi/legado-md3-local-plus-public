package io.legado.app.localplus.toc

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * 规则结构评分：不依赖书名/作者，只看“像不像一本书的章节切分”。
 *
 * 权重与 zh-chapter-splitter 的 adaptive_split 保持一致：
 * 序号连续性 0.35、章长均匀 0.20、章数合理 0.15、模板一致 0.15、覆盖 0.15。
 */
internal object TxtTocScorer {

    private const val W_SEQ = 0.35
    private const val W_SIZE = 0.20
    private const val W_COUNT = 0.15
    private const val W_MARKER = 0.15
    private const val W_COVERAGE = 0.15

    fun score(
        headings: List<TxtTocHeading>,
        windows: List<TxtTocSampleWindow>,
        estimatedTotalChars: Int,
    ): TxtTocScore {
        val matchCount = headings.size
        val totalLines = windows.sumOf { it.lineCount }.coerceAtLeast(1)
        val matchedLineRatio = matchCount.toDouble() / totalLines
        if (matchCount == 0) {
            return TxtTocScore(
                total = 0.0,
                seqContinuity = 0.0,
                sizeUniformity = 0.0,
                countSanity = 0.0,
                markerConsistency = 0.0,
                coverage = 0.0,
                matchCount = 0,
                matchedLineRatio = 0.0,
                rejects = listOf("无匹配"),
            )
        }

        val byWindow = headings.groupBy { it.windowIndex }
        val sizes = ArrayList<Int>(matchCount)
        for ((windowIndex, list) in byWindow) {
            val window = windows.getOrNull(windowIndex) ?: continue
            val sorted = list.sortedBy { it.start }
            for (index in sorted.indices) {
                val nextStart = sorted.getOrNull(index + 1)?.start ?: window.text.length
                sizes.add(max(0, nextStart - sorted[index].end))
            }
        }

        val seqContinuity = sequenceContinuity(headings, matchCount)
        val sizeUniformity = sizeUniformity(sizes)
        val countSanity = countSanity(matchCount, windows, estimatedTotalChars)
        val markerConsistency = markerConsistency(headings, matchCount)
        val coverage = coverage(byWindow, windows)

        val rejects = ArrayList<String>(4)
        if (matchCount < 2) rejects.add("章数不足")
        if (matchedLineRatio > 0.10) rejects.add("匹配行占比过高")
        if (coverage < 0.30) rejects.add("覆盖不足")
        val meanSize = if (sizes.isEmpty()) 0.0 else sizes.average()
        if (sizes.isNotEmpty() && meanSize < 200.0) rejects.add("章长过短")

        val total = W_SEQ * seqContinuity +
            W_SIZE * sizeUniformity +
            W_COUNT * countSanity +
            W_MARKER * markerConsistency +
            W_COVERAGE * coverage

        return TxtTocScore(
            total = round(total),
            seqContinuity = round(seqContinuity),
            sizeUniformity = round(sizeUniformity),
            countSanity = round(countSanity),
            markerConsistency = round(markerConsistency),
            coverage = round(coverage),
            matchCount = matchCount,
            matchedLineRatio = round(matchedLineRatio),
            rejects = rejects,
        )
    }

    private fun sequenceContinuity(headings: List<TxtTocHeading>, matchCount: Int): Double {
        var seqs = headings.mapNotNull { ChapterOrdinal.extract(it.title) }
        if (seqs.size >= 20) {
            val sorted = seqs.sorted()
            val p99 = sorted[(sorted.size * 0.99).toInt().coerceIn(0, sorted.lastIndex)]
            val cap = max(p99 * 2, matchCount * 2)
            seqs = seqs.filter { it <= cap }
        }
        if (seqs.size < 2) return 0.3
        val min = seqs.min()
        val max = seqs.max()
        val span = max - min + 1
        if (span <= 0) return 0.0
        val coverage = seqs.toSet().size.toDouble() / span
        val have = seqs.size.toDouble() / matchCount
        return coverage * (0.5 + 0.5 * have)
    }

    private fun sizeUniformity(sizes: List<Int>): Double {
        if (sizes.isEmpty()) return 0.0
        val mean = sizes.average()
        if (mean <= 0.0) return 0.0
        val variance = sizes.sumOf { size ->
            val diff = size - mean
            diff * diff
        } / sizes.size
        val cv = sqrt(variance) / mean
        return max(0.0, 1.0 - min(cv, 1.0))
    }

    private fun countSanity(
        matchCount: Int,
        windows: List<TxtTocSampleWindow>,
        estimatedTotalChars: Int,
    ): Double {
        if (estimatedTotalChars <= 0) return 1.0
        val sampledChars = windows.fold(0L) { acc, window -> acc + window.text.length }
            .coerceAtLeast(1L)
        val estimatedChapters = matchCount.toDouble() * estimatedTotalChars / sampledChars
        val lo = estimatedTotalChars / 8000.0
        val hi = estimatedTotalChars / 1500.0
        return when {
            estimatedChapters in lo..hi -> 1.0
            estimatedChapters < lo -> if (lo <= 0.0) 1.0 else (estimatedChapters / lo).coerceIn(0.0, 1.0)
            else -> if (estimatedChapters <= 0.0) 0.0 else (hi / estimatedChapters).coerceIn(0.0, 1.0)
        }
    }

    private fun markerConsistency(headings: List<TxtTocHeading>, matchCount: Int): Double {
        if (matchCount == 0) return 0.0
        val counts = HashMap<Pair<String, String>, Int>()
        for (heading in headings) {
            val key = ChapterTemplateInducer.skeletonKey(heading.title)
            counts[key] = (counts[key] ?: 0) + 1
        }
        return (counts.values.maxOrNull() ?: 0).toDouble() / matchCount
    }

    private fun coverage(
        byWindow: Map<Int, List<TxtTocHeading>>,
        windows: List<TxtTocSampleWindow>,
    ): Double {
        if (windows.isEmpty()) return 0.0
        val withHeadings = windows.count { window ->
            byWindow[window.index].orEmpty().isNotEmpty()
        }
        return withHeadings.toDouble() / windows.size
    }

    private fun round(value: Double): Double = kotlin.math.round(value * 10000) / 10000.0
}
