package io.legado.app.help.book.text

/**
 * TXT 分章时的换行定位。
 *
 * 旧实现只按单字节 0x0A 查找换行：UTF-16BE 的换行是 `00 0A`，切在 0x0A 上会把
 * 代码单元切成两半，后续所有块都错位。这里按字符集返回换行**起始字节**，
 * 保证调用方截断 buffer 时仍落在代码单元边界上。
 */
object TxtLineBreak {

    /** 换行符本身占用的字节数；UTF-16 的一个代码单元是 2 字节。 */
    fun lineBreakLength(charsetName: String): Int = when {
        charsetName.startsWith("UTF-16", ignoreCase = true) -> 2
        charsetName.startsWith("UTF-32", ignoreCase = true) -> 4
        else -> 1
    }

    fun firstLineBreakStart(
        bytes: ByteArray,
        from: Int,
        to: Int,
        charsetName: String,
    ): Int {
        val end = to.coerceAtMost(bytes.size)
        val start = from.coerceAtLeast(0)
        if (start >= end) return -1
        return when {
            charsetName.startsWith("UTF-16LE", ignoreCase = true) -> {
                var index = if (start % 2 == 0) start else start + 1
                while (index + 1 < end) {
                    if (bytes[index] == 0x0A.toByte() && bytes[index + 1] == 0.toByte()) {
                        return index
                    }
                    index += 2
                }
                -1
            }

            charsetName.startsWith("UTF-16BE", ignoreCase = true) -> {
                var index = if (start % 2 == 0) start else start + 1
                while (index + 1 < end) {
                    if (bytes[index] == 0.toByte() && bytes[index + 1] == 0x0A.toByte()) {
                        return index
                    }
                    index += 2
                }
                -1
            }

            else -> {
                for (index in start until end) {
                    if (bytes[index] == 0x0A.toByte()) return index
                }
                -1
            }
        }
    }

    fun lastLineBreakStart(
        bytes: ByteArray,
        from: Int,
        to: Int,
        charsetName: String,
    ): Int {
        val end = to.coerceAtMost(bytes.size)
        val start = from.coerceAtLeast(0)
        if (start >= end) return -1
        return when {
            charsetName.startsWith("UTF-16LE", ignoreCase = true) -> {
                var index = if (start % 2 == 0) start else start + 1
                var last = -1
                while (index + 1 < end) {
                    if (bytes[index] == 0x0A.toByte() && bytes[index + 1] == 0.toByte()) {
                        last = index
                    }
                    index += 2
                }
                last
            }

            charsetName.startsWith("UTF-16BE", ignoreCase = true) -> {
                var index = if (start % 2 == 0) start else start + 1
                var last = -1
                while (index + 1 < end) {
                    if (bytes[index] == 0.toByte() && bytes[index + 1] == 0x0A.toByte()) {
                        last = index
                    }
                    index += 2
                }
                last
            }

            else -> {
                var last = -1
                for (index in start until end) {
                    if (bytes[index] == 0x0A.toByte()) last = index
                }
                last
            }
        }
    }
}
