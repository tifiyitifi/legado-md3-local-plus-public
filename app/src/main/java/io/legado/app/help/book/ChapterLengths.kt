package io.legado.app.help.book

import io.legado.app.data.entities.BookChapter

/**
 * 章节字数投影。
 *
 * 书架的 `wordCount` 是展示字符串（可能带“万/千”或千分位），整书页码估算和随机跳转
 * 都需要同一个解析口径；放在这里，避免 `ReadBook` 与阅读页各自复制一份正则。
 */
internal fun String?.parseContentLength(): Int? {
    val value = this?.replace(",", "")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val match = Regex("""(\d+(?:\.\d+)?)\s*([万千百]?)""").find(value) ?: return null
    val multiplier = when (match.groupValues[2]) {
        "万" -> 10_000f
        "千" -> 1_000f
        "百" -> 100f
        else -> 1f
    }
    return (match.groupValues[1].toFloatOrNull()?.times(multiplier))
        ?.toInt()
        ?.takeIf { it > 0 }
}

/** 本地 TXT/Markdown 的字节偏移；未知或非法时返回 null。 */
internal fun BookChapter.offsetContentLength(): Long? {
    val startOffset = start ?: return null
    val endOffset = end ?: return null
    return (endOffset - startOffset).takeIf { it > 0 }
}
