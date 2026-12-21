package io.legado.app.localplus.localshelf.domain

import java.text.Collator
import java.util.Locale

/**
 * 把显示名折叠成可在 SQLite 里直接 `ORDER BY` 的排序键。
 *
 * - 去掉扩展名后再比较，避免 `a.epub` / `a.txt` 的扩展名干扰；
 * - 数字段补零，保证 `2` 排在 `10` 前面；
 * - 中文按项目书架一致的简体中文 Collator 取二进制 collation key，再转成十六进制，
 *   这样 SQLite 的 BINARY 排序就等同于 `cnCompare` 的顺序。
 */
object LocalSortKey {

    private const val NATURAL_DIGITS = 10
    private val hex = "0123456789abcdef".toCharArray()

    private val collator = ThreadLocal.withInitial {
        Collator.getInstance(Locale.SIMPLIFIED_CHINESE)
    }

    fun of(name: String, isDir: Boolean): String {
        val base = if (isDir) name else name.substringBeforeLast('.', name)
        val folded = padNumbers(base.lowercase(Locale.ROOT))
        if (folded.isEmpty()) return ""
        return runCatching {
            collator.get()!!.getCollationKey(folded).toByteArray().toHex()
        }.getOrElse { folded }
    }

    /** 可见包内函数便于单测；只处理 ASCII 数字段。 */
    internal fun padNumbers(input: String): String {
        if (input.isEmpty()) return input
        val out = StringBuilder(input.length + 8)
        var i = 0
        while (i < input.length) {
            val c = input[i]
            if (c in '0'..'9') {
                var end = i
                while (end < input.length && input[end] in '0'..'9') end++
                val run = input.substring(i, end)
                if (run.length >= NATURAL_DIGITS) {
                    // 短数字段补到 10 位后以 '0' 开头；长数字段用 '1' + 3 位长度前缀，
                    // 保证长度更长的数值一定排在后面，同时保留同长度数字的自然顺序。
                    out.append('1')
                    out.append(run.length.coerceAtMost(999).toString().padStart(3, '0'))
                    out.append(run)
                } else {
                    repeat(NATURAL_DIGITS - run.length) { out.append('0') }
                    out.append(run)
                }
                i = end
            } else {
                out.append(c)
                i++
            }
        }
        return out.toString()
    }

    private fun ByteArray.toHex(): String {
        val out = CharArray(size * 2)
        for (index in indices) {
            val value = this[index].toInt() and 0xFF
            out[index * 2] = hex[value ushr 4]
            out[index * 2 + 1] = hex[value and 0x0F]
        }
        return String(out)
    }
}
