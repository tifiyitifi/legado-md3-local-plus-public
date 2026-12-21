package io.legado.app.localplus.toc

import java.util.Locale

/**
 * 章节序号解析：支持阿拉伯数字、全角数字、中文数字（含大写）、罗马数字。
 *
 * 序号只用于结构评分和缺章检测，不代表最终章节编号。
 */
internal object ChapterOrdinal {

    private val CN_DIGIT = mapOf(
        '零' to 0, '〇' to 0,
        '一' to 1, '二' to 2, '两' to 2, '三' to 3, '四' to 4,
        '五' to 5, '六' to 6, '七' to 7, '八' to 8, '九' to 9,
    )

    private val CN_UNIT = mapOf(
        '十' to 10, '百' to 100, '千' to 1000, '万' to 10000,
    )

    private val CN_UPPER_DIGIT = mapOf(
        '壹' to 1, '贰' to 2, '叁' to 3, '肆' to 4, '伍' to 5,
        '陆' to 6, '柒' to 7, '捌' to 8, '玖' to 9,
    )

    private val CN_UPPER_UNIT = mapOf(
        '拾' to 10, '佰' to 100, '仟' to 1000,
    )

    private val NUMBER_RUN = Regex(
        "[0-9０-９]+|[零〇一二两三四五六七八九十百千万壹贰叁肆伍陆柒捌玖拾佰仟]+"
    )
    private val ENGLISH_ORDINAL = Regex(
        "\\b(?:chapter|section|part|episode|book|volume|chap\\.?)\\s+([IVXLCDMivxlcdm]+)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val ROMAN_VALUE = mapOf(
        'I' to 1, 'V' to 5, 'X' to 10, 'L' to 50,
        'C' to 100, 'D' to 500, 'M' to 1000,
    )

    /** 全角数字转半角；其余字符不变。 */
    fun normalizeFullWidth(raw: String): String {
        if (raw.isEmpty()) return raw
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            sb.append(
                if (ch in '０'..'９') ('0' + (ch - '０')) else ch
            )
        }
        return sb.toString()
    }

    /**
     * 取标题中第一个序号。先找阿拉伯/中文数字；没有时，仅当标题含英文章节关键词才尝试罗马数字。
     */
    fun extract(title: String): Int? {
        if (title.isBlank()) return null
        val normalized = normalizeFullWidth(title)
        val number = NUMBER_RUN.find(normalized)
        if (number != null) {
            return parseNumber(number.value)
        }
        val english = ENGLISH_ORDINAL.find(normalized) ?: return null
        return romanToInt(english.groupValues[1])
    }

    /** 解析一段纯数字/中文数字/全角数字。 */
    fun parseNumber(raw: String): Int? {
        val s = normalizeFullWidth(raw).trim()
        if (s.isEmpty()) return null
        if (s.all { it in '0'..'9' }) {
            return s.toIntOrNull()
        }
        var total = 0
        var section = 0
        var current = 0
        var seen = false
        for (ch in s) {
            val digit = CN_DIGIT[ch] ?: CN_UPPER_DIGIT[ch]
            val unit = CN_UNIT[ch] ?: CN_UPPER_UNIT[ch]
            when {
                digit != null -> {
                    current = digit
                    seen = true
                }

                unit != null -> {
                    seen = true
                    if (unit == 10000) {
                        section = (section + current) * unit
                        total += section
                        section = 0
                    } else {
                        if (current == 0) current = 1
                        section += current * unit
                    }
                    current = 0
                }

                else -> return null
            }
        }
        return if (seen) total + section + current else null
    }

    fun romanToInt(raw: String): Int? {
        if (raw.isBlank()) return null
        val upper = raw.uppercase(Locale.ROOT)
        var total = 0
        for (i in upper.indices) {
            val value = ROMAN_VALUE[upper[i]] ?: return null
            val next = upper.getOrNull(i + 1)?.let { ROMAN_VALUE[it] } ?: 0
            total += if (value < next) -value else value
        }
        return total.takeIf { it > 0 }
    }
}
