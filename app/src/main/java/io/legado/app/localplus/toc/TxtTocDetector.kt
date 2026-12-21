package io.legado.app.localplus.toc

import kotlin.math.max

/**
 * 纯端侧 TXT 章节规则识别总入口。
 *
 * 输入是稀疏采样窗口和规则库中的预设规则；输出一条最可信的 chapterRule。
 * 不访问文件、不访问数据库，方便单测与后续复用。
 */
internal object TxtTocDetector {

    private const val MAX_CANDIDATE_LINES = 5000
    private const val MAX_TOC_TITLES = 500
    private const val MAX_LITERAL_TOC_TITLES = 200
    private const val MAX_LITERAL_TOC_LENGTH = 20_000

    private val TOC_HEADER = Regex(
        "^\\s*(?:目录|目次|目錄|contents|table of contents)\\s*$",
        RegexOption.IGNORE_CASE,
    )
    private val TOC_TRAILING_PAGE = Regex("[.．·…\\s]{1,}\\d{1,4}$")
    private val EXPLICIT = Regex(
        "^(?:第\\s*[0-9０-９零〇一二两三四五六七八九十百千万壹贰叁肆伍陆柒捌玖拾佰仟]+\\s*[章节回卷集部篇话幕]" +
            "|序章|楔子|引子|前言|后记|尾声|终章|番外|外传" +
            "|(?:chapter|section|part|episode|book|volume|chap\\.?)\\s*[0-9０-９IVXLCDMivxlcdm]+)",
        RegexOption.IGNORE_CASE,
    )

    fun detect(
        windows: List<TxtTocSampleWindow>,
        presetRules: List<TxtTocCandidateRule>,
        estimatedTotalChars: Int,
    ): TxtTocDetection? {
        if (windows.isEmpty()) return null

        val candidates = extractCandidates(windows)
        val tocTitles = detectTocTitles(windows.first().text)

        val rules = ArrayList<TxtTocCandidateRule>()
        val tocRule = buildTocRule(tocTitles)
        if (tocRule != null) rules.add(tocRule)
        ChapterTemplateInducer.induce(candidates.map { it.title })?.let { derived ->
            rules.add(
                TxtTocCandidateRule(
                    id = "derived",
                    name = "本书标题模板",
                    chapterRule = derived.chapterRule,
                )
            )
        }
        rules.addAll(presetRules.filter { it.chapterRule.isNotBlank() })

        val deduped = rules.distinctBy { it.chapterRule }
        if (deduped.isEmpty()) return null

        data class Evaluated(
            val rule: TxtTocCandidateRule,
            val score: TxtTocScore,
            val headings: List<TxtTocHeading>,
            val source: TxtTocSource,
        )

        val evaluated = ArrayList<Evaluated>(deduped.size)
        for (rule in deduped) {
            val result = evaluate(rule, windows, estimatedTotalChars) ?: continue
            if (!result.first.accepted) continue
            val source = when {
                rule.id.startsWith("toc:") -> TxtTocSource.TOC
                rule.id == "derived" -> TxtTocSource.DERIVED
                else -> TxtTocSource.PRESET
            }
            evaluated.add(Evaluated(rule, result.first, result.second, source))
        }
        if (evaluated.isEmpty()) return null

        val sorted = evaluated.sortedWith(
            compareByDescending<Evaluated> { it.score.total }
                .thenBy { sourceRank(it.source) }
                .thenBy { it.rule.id }
        )
        val best = sorted.first()
        if (best.score.total < TxtTocDetection.SUGGEST_SCORE) return null

        val tocMatched = if (best.source == TxtTocSource.TOC && tocTitles.isNotEmpty()) {
            countMatchedTitles(best.headings, tocTitles)
        } else {
            0
        }
        val tocRatio = if (tocTitles.isEmpty()) 0.0 else tocMatched.toDouble() / tocTitles.size
        val finalSource = if (best.source == TxtTocSource.TOC &&
            tocRatio >= TxtTocDetection.TOC_MATCH_THRESHOLD
        ) {
            TxtTocSource.TOC
        } else if (best.source == TxtTocSource.TOC) {
            TxtTocSource.DERIVED
        } else {
            best.source
        }

        val sampledChars = windows.fold(0L) { acc, window -> acc + window.text.length }
            .coerceAtLeast(1L)
        val estimated = if (finalSource == TxtTocSource.TOC && tocTitles.isNotEmpty()) {
            tocTitles.size
        } else if (estimatedTotalChars > 0) {
            max(1, (best.headings.size.toDouble() * estimatedTotalChars / sampledChars).toInt())
        } else {
            best.headings.size
        }

        val runnerUp = sorted.getOrNull(1)?.rule?.name
        return TxtTocDetection(
            chapterRule = best.rule.chapterRule,
            volumeRule = best.rule.volumeRule,
            source = finalSource,
            score = best.score,
            estimatedChapterCount = estimated,
            tocTitlesTotal = tocTitles.size,
            tocTitlesMatched = tocMatched,
            candidateLines = candidates.take(MAX_CANDIDATE_LINES),
            ruleName = best.rule.name,
            runnerUp = runnerUp,
        )
    }

    private fun extractCandidates(windows: List<TxtTocSampleWindow>): List<TxtTocCandidateLine> {
        val result = ArrayList<TxtTocCandidateLine>()
        for (window in windows) {
            val lines = window.text.split('\n')
            for ((index, raw) in lines.withIndex()) {
                if (result.size >= MAX_CANDIDATE_LINES) return result
                if (!TxtTocLineFilter.isCandidate(raw)) continue
                val title = raw.trim()
                val number = ChapterOrdinal.extract(title)
                if (number == null && !EXPLICIT.containsMatchIn(title)) continue
                result.add(
                    TxtTocCandidateLine(
                        windowIndex = window.index,
                        line = index + 1,
                        title = title,
                        number = number,
                    )
                )
            }
        }
        return result
    }

    private fun detectTocTitles(headText: String): List<String> {
        val lines = headText.split('\n')
        val headerIndex = lines.indexOfFirst { TOC_HEADER.matches(it) }
        if (headerIndex < 0) return emptyList()

        val titles = ArrayList<String>()
        var emptyRun = 0
        var bodyRun = 0
        for (index in headerIndex + 1 until lines.size) {
            if (titles.size >= MAX_TOC_TITLES) break
            val raw = lines[index]
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) {
                emptyRun++
                if (emptyRun >= 3) break
                continue
            }
            emptyRun = 0
            if (trimmed.length > 60) break
            if (TxtTocLineFilter.isLikelyBody(trimmed)) {
                bodyRun++
                if (bodyRun >= 2) break
                continue
            }
            bodyRun = 0
            val cleaned = cleanTocTitle(trimmed)
            if (cleaned.isNotEmpty()) titles.add(cleaned)
        }
        return titles.distinct()
    }

    private fun cleanTocTitle(raw: String): String {
        var value = raw.trim()
        value = value.replace(TOC_TRAILING_PAGE, "").trim()
        value = value.trimStart('•', '·', '-', '—', '*', '　', ' ')
        return value.trim()
    }

    private fun buildTocRule(titles: List<String>): TxtTocCandidateRule? {
        if (titles.size < 2) return null
        ChapterTemplateInducer.induce(titles)?.let { induced ->
            if (induced.count >= max(3, titles.size / 2)) {
                return TxtTocCandidateRule(
                    id = "toc:derived",
                    name = "目录页模板",
                    chapterRule = induced.chapterRule,
                )
            }
        }
        if (titles.size > MAX_LITERAL_TOC_TITLES) return null
        val literals = titles.joinToString("|") { Regex.escape(it) }
        if (literals.length > MAX_LITERAL_TOC_LENGTH) return null
        return TxtTocCandidateRule(
            id = "toc:literal",
            name = "目录页标题",
            chapterRule = "^(?:$literals)$",
        )
    }

    private fun evaluate(
        rule: TxtTocCandidateRule,
        windows: List<TxtTocSampleWindow>,
        estimatedTotalChars: Int,
    ): Pair<TxtTocScore, List<TxtTocHeading>>? {
        val regex = runCatching { Regex(rule.chapterRule, RegexOption.MULTILINE) }
            .getOrNull() ?: return null
        val headings = ArrayList<TxtTocHeading>()
        for (window in windows) {
            for (match in regex.findAll(window.text)) {
                if (match.value.isEmpty()) continue
                if (!isStandaloneLine(window.text, match.range.first, match.range.last + 1, match.value)) {
                    continue
                }
                headings.add(
                    TxtTocHeading(
                        windowIndex = window.index,
                        start = match.range.first,
                        end = match.range.last + 1,
                        title = match.value.trim(),
                    )
                )
            }
        }
        val score = TxtTocScorer.score(headings, windows, estimatedTotalChars)
        return score to headings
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

    private fun countMatchedTitles(        headings: List<TxtTocHeading>,
        titles: List<String>,
    ): Int {
        if (titles.isEmpty()) return 0
        val normalized = headings.mapTo(HashSet()) { normalize(it.title) }
        return titles.count { normalize(it) in normalized }
    }

    private fun normalize(value: String): String =
        value.replace(Regex("\\s+"), "").trim()

    private fun sourceRank(source: TxtTocSource): Int = when (source) {
        TxtTocSource.TOC -> 0
        TxtTocSource.DERIVED -> 1
        TxtTocSource.PRESET -> 2
        TxtTocSource.FALLBACK -> 3
    }
}
