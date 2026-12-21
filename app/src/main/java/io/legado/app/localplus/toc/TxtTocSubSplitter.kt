package io.legado.app.localplus.toc

/**
 * 超长章内部的二次切分：当一章明显过长时，优先按同一套规则找回漏切的子标题，
 * 而不是直接按字数硬拆。
 *
 * 纯字符串实现，不做文件 IO；由 TextFile 负责把字符偏移换算成字节偏移。
 */
internal object TxtTocSubSplitter {

    data class Segment(
        val title: String,
        val startChar: Int,
        val endChar: Int,
    )

    private const val MIN_SCORE = 0.5

    fun split(
        text: String,
        rules: List<String>,
        minScore: Double = MIN_SCORE,
    ): List<Segment>? {
        if (text.isBlank()) return null
        val lineCount = text.count { it == '\n' } + 1
        val window = TxtTocSampleWindow(0, 0, text, lineCount)

        var best: List<Segment>? = null
        var bestScore = 0.0
        for (rule in rules.asSequence().filter { it.isNotBlank() }.distinct()) {
            val regex = runCatching { Regex(rule, RegexOption.MULTILINE) }.getOrNull() ?: continue
            val matches = regex.findAll(text)
                .filter { it.value.isNotEmpty() }
                .filter { isStandaloneLine(text, it.range.first, it.range.last + 1, it.value) }
                .map { it.range.first to (it.range.last + 1) }
                .toList()
            if (matches.size < 2) continue

            val headings = matches.map { (start, end) ->
                TxtTocHeading(
                    windowIndex = 0,
                    start = start,
                    end = end,
                    title = text.substring(start, end).trim(),
                )
            }
            val score = TxtTocScorer.score(headings, listOf(window), text.length)
            if (!score.accepted || score.total < minScore) continue
            if (score.total <= bestScore) continue

            val segments = buildSegments(text, matches)
            if (segments.size < 2) continue
            best = segments
            bestScore = score.total
        }
        return best
    }

    private fun isStandaloneLine(
        text: String,
        start: Int,
        end: Int,
        value: String,
    ): Boolean {
        val lineStart = text.lastIndexOf('\n', (start - 1).coerceAtLeast(0)) + 1
        val lineEnd = text.indexOf('\n', end).let { if (it < 0) text.length else it }
        val rawLine = text.substring(lineStart, lineEnd)
        if (TxtTocLineFilter.isBodyIndented(rawLine)) return false
        return rawLine.trim() == value.trim()
    }

    private fun buildSegments(        text: String,
        matches: List<Pair<Int, Int>>,
    ): List<Segment> {
        val segments = ArrayList<Segment>(matches.size)
        for (index in matches.indices) {
            val (start, end) = matches[index]
            val nextStart = matches.getOrNull(index + 1)?.first ?: text.length
            val bodyEnd = nextStart.coerceAtMost(text.length)
            if (bodyEnd <= end) continue
            val title = text.substring(start, end).trim()
            // 第一段从 0 开始，保证父章标题行不丢字。
            val segmentStart = if (index == 0) 0 else start
            segments.add(
                Segment(
                    title = title,
                    startChar = segmentStart,
                    endChar = bodyEnd,
                )
            )
        }
        return segments
    }
}
