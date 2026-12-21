package io.legado.app.help.book.text

import java.nio.charset.Charset

/**
 * 单个读取块内「字符下标 → 文件绝对字节偏移」的增量换算。
 *
 * TXT 分章按块（512 KB）读取，正则匹配给出的只是块内字符下标。一个标题的绝对字节
 * 偏移必须是「块起点 + 块内前缀字节数」；如果写成「块起点 + 上一匹配到本匹配的字节数」，
 * 就会漏掉块内已经走过的前缀。长章节拆分曾因此把拆分终点算短，丢掉最多一个块的正文，
 * 表现是「读到某一句后直接跳到下一章」。
 */
internal class TxtBlockByteCursor(
    private val blockContent: String,
    blockByteStart: Long,
    private val charset: Charset,
) {
    private var charIndex = 0
    private var byteOffset = blockByteStart

    /**
     * 返回 [charIndex] 对应的绝对字节偏移。
     *
     * 只向前推进；传入比上次更小的下标时按当前位置返回，重复查询同一位置不会重复累加。
     */
    fun byteOffsetOf(charIndex: Int): Long {
        val target = charIndex.coerceIn(this.charIndex, blockContent.length)
        if (target > this.charIndex) {
            byteOffset += blockContent.substring(this.charIndex, target).toByteArray(charset).size
            this.charIndex = target
        }
        return byteOffset
    }
}

/**
 * 只剥离正文开头的章节标题。
 *
 * 旧实现是 `content.substringAfter(title)`：标题只要在正文任意位置出现，标题之前的字符
 * 就全部被丢掉。章节偏移一旦算错，正文会被静默吞掉一大段而不是显示出错。这里要求标题
 * 位于（跳过前导空白后的）正文开头才裁剪，偏移不可信时最多多显示一行标题。
 */
internal fun stripLeadingChapterTitle(content: String, title: String): String {
    if (title.isEmpty()) return content
    val bodyStart = content.indexOfFirst { !it.isWhitespace() }
    if (bodyStart < 0) return content
    if (content.regionMatches(bodyStart, title, 0, title.length)) {
        return content.substring(bodyStart + title.length)
    }
    return content
}

/** 标题出现在正文中间而不是开头：章节偏移可能失配的可诊断信号。 */
internal fun titleBuriedInsideBody(content: String, title: String): Boolean {
    if (title.isEmpty()) return false
    val bodyStart = content.indexOfFirst { !it.isWhitespace() }
    if (bodyStart < 0) return false
    if (content.regionMatches(bodyStart, title, 0, title.length)) return false
    return content.indexOf(title, bodyStart) > bodyStart
}
