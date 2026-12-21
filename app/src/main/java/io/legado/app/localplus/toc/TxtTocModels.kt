package io.legado.app.localplus.toc

/**
 * 本地 TXT 智能分章的数据模型。
 *
 * 该包只依赖 Kotlin/JVM 标准库，不引用 Android、Room 或网络类型，方便 JVM 单测。
 */
internal enum class TxtTocSource {
    /** 来自书首目录页反查。 */
    TOC,

    /** 从本书短行聚类归纳出的模板规则。 */
    DERIVED,

    /** 规则库中的预设规则。 */
    PRESET,

    /** 未识别到可靠规则，调用方应回退到字数分章。 */
    FALLBACK,
}

internal data class TxtTocCandidateRule(
    val id: String,
    val name: String,
    val chapterRule: String,
    val volumeRule: String? = null,
)

internal data class TxtTocSampleWindow(
    val index: Int,
    val baseOffsetBytes: Long,
    val text: String,
    val lineCount: Int,
)

internal data class TxtTocHeading(
    val windowIndex: Int,
    val start: Int,
    val end: Int,
    val title: String,
)

internal data class TxtTocScore(
    val total: Double,
    val seqContinuity: Double,
    val sizeUniformity: Double,
    val countSanity: Double,
    val markerConsistency: Double,
    val coverage: Double,
    val matchCount: Int,
    val matchedLineRatio: Double,
    val rejects: List<String> = emptyList(),
) {
    val accepted: Boolean get() = rejects.isEmpty()
}

internal data class TxtTocCandidateLine(
    val windowIndex: Int,
    val line: Int,
    val title: String,
    val number: Int?,
)

internal data class TxtTocDetection(
    val chapterRule: String,
    val volumeRule: String?,
    val source: TxtTocSource,
    val score: TxtTocScore,
    val estimatedChapterCount: Int,
    val tocTitlesTotal: Int,
    val tocTitlesMatched: Int,
    val candidateLines: List<TxtTocCandidateLine>,
    val ruleName: String,
    val runnerUp: String? = null,
) {
    /** 是否达到自动应用阈值；调用方仍应只在 tocUrl 为空时自动应用。 */
    val autoApplicable: Boolean
        get() = source == TxtTocSource.TOC ||
            (score.accepted && score.total >= AUTO_APPLY_SCORE)

    companion object {
        const val AUTO_APPLY_SCORE = 0.65
        const val SUGGEST_SCORE = 0.45
        const val TOC_MATCH_THRESHOLD = 0.80
    }
}
