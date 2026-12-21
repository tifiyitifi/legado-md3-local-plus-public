package io.legado.app.localplus.toc

/**
 * 逐行判断"是否可能是章节标题"以及是否为正文段落。
 *
 * 这里只做低成本的结构过滤，最终是否采用仍由 [TxtTocScorer] 的整体评分决定。
 */
internal object TxtTocLineFilter {

    const val DEFAULT_MAX_TITLE_LEN = 48

    private val SENTENCE_END = Regex("[。！？!?；;，,]$")
    private val TRAILING_SENTENCE = Regex("[。！？!?；;]")
    private val NOISE = Regex(
        "(?:打赏|咸鱼|天前|https?://|www\\.|收藏|评论|更新时间|字数[:：]|作者[:：])"
    )
    private val QUESTION = Regex("^\\d{1,4}[：:].*")
    private val DATE = Regex("^\\d{1,4}[-/.年]\\d{1,2}[-/.月]\\d{1,2}.*$")
    private val URL = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://\\S+$")

    /** 两个及以上全角空格开头，按正文段落处理。 */
    fun isBodyIndented(rawLine: String): Boolean {
        var count = 0
        for (ch in rawLine) {
            if (ch == '　') count++ else break
        }
        return count >= 2
    }

    /**
     * 候选标题行：短、独占一行、不像句子、不含常见噪声。
     */
    fun isCandidate(rawLine: String, maxTitleLen: Int = DEFAULT_MAX_TITLE_LEN): Boolean {
        val value = rawLine.trim()
        if (value.isEmpty() || value.length > maxTitleLen) return false
        if (isBodyIndented(rawLine)) return false
        if (SENTENCE_END.containsMatchIn(value)) return false
        if (NOISE.containsMatchIn(value)) return false
        if (QUESTION.matches(value)) return false
        if (DATE.matches(value)) return false
        if (URL.matches(value)) return false
        return true
    }

    /** 正文行的粗略判断：以句末标点结尾，或明显过长。 */
    fun isLikelyBody(rawLine: String): Boolean {
        val value = rawLine.trim()
        if (value.length > 100) return true
        return TRAILING_SENTENCE.containsMatchIn(value) && value.length > 20
    }
}
