package io.legado.app.localplus.localshelf

import io.legado.app.domain.model.settings.DEFAULT_LOCAL_SHELF_DATE_FORMAT
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap

/**
 * 本地书库卡片的文字排版纯函数。
 *
 * 卡片只有 100dp 左右宽，路径、日期这类长文本不能交给 Compose 的尾部省略：
 * 尾部恰恰是末级目录和时间里信息量最大的部分。
 */
internal object LocalShelfDisplay {

    /** 模式 → 格式化器。卡片滚动时每项都会调用，避免反复解析模式串。 */
    private val dateFormatters = ConcurrentHashMap<String, DateTimeFormatter>()

    /**
     * 中间省略：保留头尾，尾部权重更高（`书架/小说/…/第 12 卷`）。
     *
     * [maxChars] 是按字号估出来的字符预算；中文按整字宽估算，调用方给保守值即可。
     */
    fun middleEllipsis(text: String, maxChars: Int): String {
        if (maxChars <= 2 || text.length <= maxChars) return text
        val keep = maxChars - 1
        val tail = (keep * 3) / 5
        val head = keep - tail
        return text.substring(0, head) + "…" + text.substring(text.length - tail)
    }

    /**
     * 按用户设置的模式格式化文件修改时间。
     *
     * 非法模式回退到 [DEFAULT_LOCAL_SHELF_DATE_FORMAT]，避免一个坏设置让整列日期消失；
     * 0 表示数据源没有提供修改时间，返回 null 由调用方跳过该行。
     */
    fun formatDate(
        timestampMillis: Long,
        pattern: String = DEFAULT_LOCAL_SHELF_DATE_FORMAT,
    ): String? {
        if (timestampMillis <= 0L) return null
        val formatter = dateFormatters.getOrPut(pattern) {
            runCatching { DateTimeFormatter.ofPattern(pattern) }
                .getOrElse { DateTimeFormatter.ofPattern(DEFAULT_LOCAL_SHELF_DATE_FORMAT) }
        }
        return Instant.ofEpochMilli(timestampMillis)
            .atZone(ZoneId.systemDefault())
            .format(formatter)
    }
}
