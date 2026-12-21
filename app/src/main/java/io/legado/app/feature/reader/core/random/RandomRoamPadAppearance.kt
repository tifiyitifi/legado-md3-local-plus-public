package io.legado.app.feature.reader.core.random

import androidx.compose.runtime.Immutable

/** 浮窗防遮挡过渡的效果。 */
enum class RandomRoamFadeEffect(val storageKey: String) {
    /** 在配置时长内平滑过渡到终态。 */
    Gradient("gradient"),

    /** 直接切到终态。 */
    Instant("instant");

    companion object {
        fun fromStorageKey(raw: String?): RandomRoamFadeEffect? =
            entries.firstOrNull { it.storageKey == raw }
    }
}

/**
 * 防遮挡动作的终态。
 *
 * 变透明和收缩可以同时执行：收缩负责几何形态并把整块浮窗淡出，变透明负责最终可见面
 * （未收缩时是浮窗本身，收缩后是随机图标）的不透明度。
 */
@Immutable
data class RandomRoamPadBlockState(
    val collapsed: Boolean,
    val padAlpha: Float,
    val padScale: Float,
    val iconAlpha: Float,
    val iconScale: Float,
)

/**
 * 随机漫游浮窗「浮窗防遮挡」的外观配置。
 *
 * 只影响展示，不参与随机范围和落点身份。自动动作在浮窗闲置后同时播放，各有独立的
 * 效果与时长；「直接防遮」动作使用自己的终态预设并瞬时生效。延迟与时长最小 1 秒；
 * 透明度限制在 [MinTargetAlpha]..[MaxTargetAlpha]，避免完全看不见或滑出有效范围。
 */
@Immutable
data class RandomRoamPadAppearance(
    /** 闲置后是否自动进入防遮挡。 */
    val autoBlockEnabled: Boolean = true,
    val startDelaySeconds: Int = DefaultStartDelaySeconds,
    /** 自动动作之一：变透明。 */
    val autoFadeEnabled: Boolean = true,
    val autoFadeTargetAlpha: Float = DefaultTargetAlpha,
    val autoFadeEffect: RandomRoamFadeEffect = RandomRoamFadeEffect.Gradient,
    val autoFadeDurationSeconds: Int = DefaultFadeDurationSeconds,
    /** 自动动作之二：收缩为随机图标。 */
    val autoCollapseEnabled: Boolean = false,
    val autoCollapseEffect: RandomRoamFadeEffect = RandomRoamFadeEffect.Gradient,
    val autoCollapseDurationSeconds: Int = DefaultCollapseDurationSeconds,
    /** 「直接防遮」动作的终态预设，瞬时应用。 */
    val manualFadeEnabled: Boolean = true,
    val manualTargetAlpha: Float = DefaultTargetAlpha,
    val manualCollapseEnabled: Boolean = false,
    /**
     * 忽略系统「动画程序时长缩放」，始终按这里的秒数播放浮窗过渡。
     *
     * 系统缩放为 0（开发者选项或无障碍关闭动画）时 Compose 会把所有渐变压成瞬时；
     * 浮窗是纯装饰性的防遮挡过渡，默认按用户自己的设置播放。
     */
    val ignoreSystemMotionScale: Boolean = true,
) {

    /** 计算一次防遮挡动作的终态；[manual] 为 true 时使用「直接防遮」预设。 */
    fun resolveBlockState(manual: Boolean): RandomRoamPadBlockState {
        val fadeEnabled = if (manual) manualFadeEnabled else autoFadeEnabled
        val alpha = when {
            !fadeEnabled -> 1f
            manual -> manualTargetAlpha
            else -> autoFadeTargetAlpha
        }
        val collapsed = if (manual) manualCollapseEnabled else autoCollapseEnabled
        return if (collapsed) {
            RandomRoamPadBlockState(
                collapsed = true,
                padAlpha = 0f,
                padScale = CollapsedScale,
                iconAlpha = alpha,
                iconScale = 1f,
            )
        } else {
            RandomRoamPadBlockState(
                collapsed = false,
                padAlpha = alpha,
                padScale = 1f,
                iconAlpha = 0f,
                iconScale = IconRestScale,
            )
        }
    }

    fun normalized(): RandomRoamPadAppearance = copy(
        startDelaySeconds = startDelaySeconds.coerceIn(MinSeconds, MaxStartDelaySeconds),
        autoFadeTargetAlpha = autoFadeTargetAlpha.normalizedAlpha(),
        autoFadeDurationSeconds = autoFadeDurationSeconds.coerceIn(MinSeconds, MaxDurationSeconds),
        autoCollapseDurationSeconds =
            autoCollapseDurationSeconds.coerceIn(MinSeconds, MaxDurationSeconds),
        manualTargetAlpha = manualTargetAlpha.normalizedAlpha(),
    )

    private fun Float.normalizedAlpha(): Float =
        takeIf { it.isFinite() }?.coerceIn(MinTargetAlpha, MaxTargetAlpha) ?: DefaultTargetAlpha

    companion object {
        const val MinSeconds = 1
        const val MinTargetAlpha = 0.1f
        const val MaxTargetAlpha = 1f
        const val DefaultTargetAlpha = 0.3f
        const val DefaultStartDelaySeconds = 2
        const val DefaultFadeDurationSeconds = 3
        const val DefaultCollapseDurationSeconds = 1
        const val MaxStartDelaySeconds = 30
        const val MaxDurationSeconds = 10

        /** 收缩成图标时的缩放比例。 */
        const val CollapsedScale = 0.35f

        /** 图标展开前的初始缩放。 */
        const val IconRestScale = 0.5f

        val Default = RandomRoamPadAppearance()

        /**
         * 容错解码：缺字段、旧版本或手工改坏的值逐项回退。
         *
         * 字段 0-9 沿用旧格式的位置；6、7 是已废弃的手动效果/时长，只写不读；
         * 10 起追加新字段。旧配置的收缩效果/时长回落到旧的渐变设置，直接防遮的
         * 目标透明度回落到旧的结果透明度，保证升级后第一眼行为不变。
         */
        fun fromStorage(raw: String?): RandomRoamPadAppearance {
            if (raw.isNullOrBlank()) return Default
            val parts = raw.split(STORAGE_SEPARATOR)
            val defaults = Default
            val legacyAlpha = parts.getOrNull(1)?.toFloatOrNull() ?: defaults.autoFadeTargetAlpha
            val legacyEffect = RandomRoamFadeEffect.fromStorageKey(parts.getOrNull(3))
                ?: defaults.autoFadeEffect
            val legacyDuration = parts.getOrNull(4)?.toIntOrNull()
                ?: defaults.autoFadeDurationSeconds
            val legacyCollapse = parts.getOrNull(5).toCollapseEnabled(defaults.autoCollapseEnabled)
            return RandomRoamPadAppearance(
                autoBlockEnabled = parts.getOrNull(0)?.toBooleanStrictOrNull()
                    ?: defaults.autoBlockEnabled,
                startDelaySeconds = parts.getOrNull(2)?.toIntOrNull()
                    ?: defaults.startDelaySeconds,
                autoFadeEnabled = parts.getOrNull(10)?.toBooleanStrictOrNull() ?: true,
                autoFadeTargetAlpha = legacyAlpha,
                autoFadeEffect = legacyEffect,
                autoFadeDurationSeconds = legacyDuration,
                autoCollapseEnabled = legacyCollapse,
                autoCollapseEffect = RandomRoamFadeEffect.fromStorageKey(parts.getOrNull(11))
                    ?: legacyEffect,
                autoCollapseDurationSeconds = parts.getOrNull(12)?.toIntOrNull()
                    ?: legacyDuration,
                manualFadeEnabled = parts.getOrNull(13)?.toBooleanStrictOrNull() ?: true,
                manualTargetAlpha = parts.getOrNull(14)?.toFloatOrNull() ?: legacyAlpha,
                // 旧格式里手动收缩缺失时跟随自动收缩。
                manualCollapseEnabled = parts.getOrNull(8).toCollapseEnabled(legacyCollapse),
                ignoreSystemMotionScale = parts.getOrNull(9)?.toBooleanStrictOrNull()
                    ?: defaults.ignoreSystemMotionScale,
            ).normalized()
        }

        fun encode(appearance: RandomRoamPadAppearance): String {
            val safe = appearance.normalized()
            return listOf(
                safe.autoBlockEnabled.toString(),
                safe.autoFadeTargetAlpha.toString(),
                safe.startDelaySeconds.toString(),
                safe.autoFadeEffect.storageKey,
                safe.autoFadeDurationSeconds.toString(),
                safe.autoCollapseEnabled.toString(),
                // 6、7：旧版手动效果/时长，保留占位以维持旧字段下标。
                LEGACY_UNUSED,
                LEGACY_UNUSED,
                safe.manualCollapseEnabled.toString(),
                safe.ignoreSystemMotionScale.toString(),
                safe.autoFadeEnabled.toString(),
                safe.autoCollapseEffect.storageKey,
                safe.autoCollapseDurationSeconds.toString(),
                safe.manualFadeEnabled.toString(),
                safe.manualTargetAlpha.toString(),
            ).joinToString(STORAGE_SEPARATOR.toString())
        }

        private fun String?.toCollapseEnabled(fallback: Boolean): Boolean =
            this?.toBooleanStrictOrNull()
                ?: when (this) {
                    LEGACY_COLLAPSE_ICON -> true
                    LEGACY_COLLAPSE_PAD -> false
                    else -> fallback
                }

        private const val STORAGE_SEPARATOR = ';'
        private const val LEGACY_UNUSED = ""
        private const val LEGACY_COLLAPSE_PAD = "pad"
        private const val LEGACY_COLLAPSE_ICON = "icon"
    }
}
