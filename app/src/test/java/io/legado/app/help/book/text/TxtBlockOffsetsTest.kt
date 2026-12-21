package io.legado.app.help.book.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset

class TxtBlockOffsetsTest {

    private val utf8: Charset = Charsets.UTF_8

    /**
     * 回归用例：块内「第二个标题」的绝对偏移必须包含本块已经走过、但在标题之前的那段前缀。
     *
     * 旧实现用 `块起点 + 上一匹配到本匹配的字节数` 当作拆分终点，正好漏掉这段前缀；
     * 长章节拆分时终点被算短，剩下的正文不属于任何章节（随后又被按标题裁剪），
     * 表现就是「读到某句后直接跳到下一章」。
     */
    @Test
    fun `heading offset keeps prefix consumed before the previous match`() {
        val blockByteStart = 511_873L
        // 本块从上一章正文中间开始，标题前还有一段前缀
        val head = "残句".repeat(6_867)
        val chapter7Title = "　　第七章： 妈妈主动\r\n\r\n"
        val body = "正".repeat(13_770)
        val chapter8Title = "第八章：学校亵玩妹妹"
        val block = head + chapter7Title + body + chapter8Title

        val cursor = TxtBlockByteCursor(block, blockByteStart, utf8)
        val chapter7Start = head.length
        val chapter8Start = chapter7Title.length + body.length + head.length

        val chapter7Byte = cursor.byteOffsetOf(chapter7Start)
        val chapter8Byte = cursor.byteOffsetOf(chapter8Start)

        assertEquals(blockByteStart + head.toByteArray(utf8).size, chapter7Byte)
        assertEquals(
            chapter7Byte + chapter7Title.toByteArray(utf8).size + body.toByteArray(utf8).size,
            chapter8Byte,
        )

        // 旧公式的结果：blockByteStart + chapterContent 的字节数（漏掉标题前的前缀）
        val legacyEnd = blockByteStart +
            block.substring(chapter7Start, chapter8Start).toByteArray(utf8).size
        assertTrue(legacyEnd < chapter8Byte)
        assertEquals(chapter8Byte - legacyEnd, head.toByteArray(utf8).size.toLong())
    }

    @Test
    fun `cursor is idempotent for repeated lookups`() {
        val block = "abc第一段\r\n第二章：标题\r\n正文"
        val cursor = TxtBlockByteCursor(block, 100L, utf8)
        val first = cursor.byteOffsetOf(4)
        assertEquals(100L + block.substring(0, 4).toByteArray(utf8).size, first)
        assertEquals(first, cursor.byteOffsetOf(4))
        assertEquals(first, cursor.byteOffsetOf(2)) // 不允许回退
        val second = cursor.byteOffsetOf(10)
        assertEquals(100L + block.substring(0, 10).toByteArray(utf8).size, second)
    }

    @Test
    fun `title is stripped only when the chapter starts with it`() {
        val title = "第八章：学校亵玩妹妹"
        // 标题后的换行由 getContent 的 padRegex 统一折叠成段首缩进
        assertEquals(
            "\r\n\r\n　　正文开始",
            stripLeadingChapterTitle("$title\r\n\r\n　　正文开始", title),
        )
        assertEquals(
            "\r\n\r\n　　正文开始",
            stripLeadingChapterTitle("　　$title\r\n\r\n　　正文开始", title),
        )

        // 偏移失配时标题会落在正文中间：旧实现会把标题前面的正文整段丢掉
        val shifted = "　目标已加入持续监测进程。」\r\n\r\n$title\r\n\r\n　　大概是想妹心切"
        assertEquals(shifted, stripLeadingChapterTitle(shifted, title))
        assertTrue(titleBuriedInsideBody(shifted, title))
    }

    @Test
    fun `buried title is not reported for a normal chapter`() {
        val title = "第七章： 妈妈主动"
        val content = "$title\r\n\r\n　　正常正文"
        assertFalse(titleBuriedInsideBody(content, title))
        assertFalse(titleBuriedInsideBody("　　正常正文", title))
    }
}
