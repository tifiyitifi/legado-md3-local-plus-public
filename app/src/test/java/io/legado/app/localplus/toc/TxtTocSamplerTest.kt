package io.legado.app.localplus.toc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.charset.Charset

class TxtTocSamplerTest {

    @Test
    fun `small file returns a single window`() {
        val text = "第1章 标题\n正文内容。\n第2章 标题\n正文内容。\n"
        val bytes = text.toByteArray(Charsets.UTF_8)
        val stream = ByteArrayInputStream(bytes)
        val head = ByteArray(32)
        val count = stream.read(head)
        val windows = TxtTocSampler.sample(
            head = head.copyOf(count),
            stream = stream,
            charset = Charsets.UTF_8,
            totalBytes = bytes.size.toLong(),
        )
        assertEquals(1, windows.size)
        assertTrue(windows.first().text.contains("第1章"))
    }

    @Test
    fun `utf8 bom is stripped from the first window`() {
        val body = "目录\n第1章 标题\n正文内容。\n"
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
            body.toByteArray(Charsets.UTF_8)
        val windows = TxtTocSampler.sample(
            head = bytes,
            stream = ByteArrayInputStream(bytes),
            charset = Charsets.UTF_8,
            totalBytes = bytes.size.toLong(),
        )
        assertEquals(1, windows.size)
        assertFalse(windows.first().text.startsWith('\uFEFF'))
        assertTrue(windows.first().text.startsWith("目录"))
    }

    @Test
    fun `large file samples multiple windows across the whole file`() {
        val line = "第N章 标题\n" + "正文内容。".repeat(100) + "\n"
        val text = buildString {
            repeat(2000) { index ->
                append(line.replace("N", (index + 1).toString()))
            }
        }
        val bytes = text.toByteArray(Charsets.UTF_8)
        assertTrue("fixture should exceed the small-file limit", bytes.size > 2 * 1024 * 1024)

        val stream = ByteArrayInputStream(bytes)
        val head = ByteArray(512_000)
        var read = 0
        while (read < head.size) {
            val count = stream.read(head, read, head.size - read)
            if (count <= 0) break
            read += count
        }
        val windows = TxtTocSampler.sample(
            head = head.copyOf(read),
            stream = stream,
            charset = Charsets.UTF_8,
            totalBytes = bytes.size.toLong(),
        )
        assertTrue("expected more than one sampled window", windows.size >= 2)
        assertTrue(windows.all { it.text.isNotBlank() })
        assertTrue(windows.all { it.lineCount > 0 })
    }

    @Test
    fun `utf16le windows start on code unit boundaries`() {
        assertUtf16Windows(Charsets.UTF_16LE, "UTF-16LE")
    }

    @Test
    fun `utf16be windows start on code unit boundaries`() {
        assertUtf16Windows(Charsets.UTF_16BE, "UTF-16BE")
    }

    private fun assertUtf16Windows(charset: Charset, charsetName: String) {
        val line = "第N章 标题\n" + "正文内容。".repeat(10) + "\n"
        val text = buildString {
            repeat(25_000) { index ->
                append(line.replace("N", (index + 1).toString()))
            }
        }
        val bytes = text.toByteArray(charset)
        assertTrue("fixture should exceed the small-file limit", bytes.size > 2 * 1024 * 1024)

        val stream = ByteArrayInputStream(bytes)
        // 生产环境的头块可能因短读停在奇数字节，窗口对齐必须自己处理。
        val head = ByteArray(512_001)
        var read = 0
        while (read < head.size) {
            val count = stream.read(head, read, head.size - read)
            if (count <= 0) break
            read += count
        }
        val windows = TxtTocSampler.sample(
            head = head.copyOf(read),
            stream = stream,
            charset = charset,
            totalBytes = bytes.size.toLong(),
        )

        assertTrue("expected more than one sampled window", windows.size >= 2)
        windows.forEach { window ->
            assertEquals(
                "$charsetName window ${window.index} is misaligned",
                0L,
                window.baseOffsetBytes % 2,
            )
            assertTrue(
                "$charsetName window ${window.index} starts mid line: ${window.text.take(4)}",
                window.text.startsWith("第"),
            )
            assertFalse(window.text.contains('\uFFFD'))
        }
    }
}
