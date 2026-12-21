package io.legado.app.localplus.toc

data class TxtTocApplyDecision(
    val tocUrl: String,
    val autoApplied: Boolean,
    val volumeRule: String?,
    val origin: TxtTocRuleOrigin?,
)

data class TxtTocDetectionPlan(
    val shouldDetect: Boolean,
    val locked: Boolean,
)

/**
 * 判断这次打开目录是否需要运行智能识别。
 *
 * 旧版本写入的规则没有来源标记；已有规则时按手动规则锁定，避免升级后误伤。
 */
object TxtTocDetectionPolicy {

    fun plan(
        existingTocUrl: String,
        existingOrigin: TxtTocRuleOrigin?,
        fileModified: Boolean,
        smartEnabled: Boolean,
        reevaluateOnChange: Boolean,
    ): TxtTocDetectionPlan {
        val locked = existingOrigin == TxtTocRuleOrigin.USER ||
            (existingOrigin == null && existingTocUrl.isNotBlank())
        val shouldDetect = !locked &&
            smartEnabled &&
            (existingTocUrl.isBlank() || (fileModified && reevaluateOnChange))
        return TxtTocDetectionPlan(shouldDetect = shouldDetect, locked = locked)
    }
}

/**
 * 决定文件里识别出的目录规则是否写回 `book.tocUrl`。
 *
 * 用户手动选择的规则（[TxtTocRuleOrigin.USER]）永远优先，即使文件被修改、
 * 智能识别也给出了高置信度结果，也不能静默覆盖。
 *
 * 自动写入的规则（[TxtTocRuleOrigin.SMART] / [TxtTocRuleOrigin.LEGACY]）
 * 只有在调用方确认“可以重判”时才允许被智能结果替换；否则保留现有规则。
 * 空白规则仍然先尝试智能结果，失败后回退规则库。
 */
object TxtTocApplyPolicy {

    fun decide(
        existingTocUrl: String,
        existingOrigin: TxtTocRuleOrigin?,
        allowReplaceExisting: Boolean,
        detectedChapterRule: String?,
        detectedVolumeRule: String?,
        detectedAutoApplicable: Boolean,
        fallbackChapterRule: String?,
    ): TxtTocApplyDecision {
        val existingBlank = existingTocUrl.isBlank()
        val replaceable = existingOrigin != TxtTocRuleOrigin.USER &&
            (existingBlank || allowReplaceExisting)
        val smartWins = replaceable &&
            detectedAutoApplicable &&
            !detectedChapterRule.isNullOrBlank()

        if (smartWins) {
            return TxtTocApplyDecision(
                tocUrl = detectedChapterRule,
                autoApplied = true,
                volumeRule = detectedVolumeRule,
                origin = TxtTocRuleOrigin.SMART,
            )
        }
        if (!existingBlank) {
            return TxtTocApplyDecision(
                tocUrl = existingTocUrl,
                autoApplied = false,
                volumeRule = null,
                origin = existingOrigin,
            )
        }
        val fallback = fallbackChapterRule.orEmpty()
        return TxtTocApplyDecision(
            tocUrl = fallback,
            autoApplied = false,
            volumeRule = null,
            origin = when {
                fallback.isNotBlank() -> TxtTocRuleOrigin.LEGACY
                existingOrigin == TxtTocRuleOrigin.USER -> TxtTocRuleOrigin.USER
                else -> null
            },
        )
    }
}
