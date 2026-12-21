package io.legado.app.help.book.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.charset.Charset
import kotlin.random.Random

class TextFileProbeTest {

    private val chinese = "第一章 测试内容，包含中文标点和换行。\n".repeat(64)

    @Test
    fun `utf8 bom is detected`() {
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
            "第一章 测试".toByteArray(Charsets.UTF_8)

        val result = TextFileProbe.probe(bytes)

        assertEquals(TextFileKind.TEXT, result.kind)
        assertEquals("UTF-8", result.charset)
        assertEquals(100, result.confidence)
    }

    @Test
    fun `utf8 bom with high character diversity stays text`() {
        val diverse = String(CharArray(96) { (0x4E00 + it).toChar() })
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
            diverse.toByteArray(Charsets.UTF_8)

        val result = TextFileProbe.probe(bytes)

        assertEquals(TextFileKind.TEXT, result.kind)
        assertEquals("UTF-8", result.charset)
    }

    @Test
    fun `plain ascii is treated as utf8`() {
        val bytes = "hello world\n".repeat(32).toByteArray(Charsets.UTF_8)

        val result = TextFileProbe.probe(bytes)

        assertEquals(TextFileKind.TEXT, result.kind)
        assertEquals("UTF-8", result.charset)
        assertEquals(100, result.confidence)
    }

    @Test
    fun `gb18030 chinese is detected`() {
        val bytes = chinese.toByteArray(Charset.forName("GB18030"))

        val result = TextFileProbe.probe(bytes)

        assertEquals(TextFileKind.TEXT, result.kind)
        assertEquals("GB18030", result.charset)
    }

    @Test
    fun `utf16le with bom is detected`() {
        val bytes = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) +
            chinese.toByteArray(Charsets.UTF_16LE)

        val result = TextFileProbe.probe(bytes)

        assertEquals(TextFileKind.TEXT, result.kind)
        assertEquals("UTF-16LE", result.charset)
    }

    @Test
    fun `utf16be with bom is detected`() {
        val bytes = byteArrayOf(0xFE.toByte(), 0xFF.toByte()) +
            chinese.toByteArray(Charsets.UTF_16BE)

        val result = TextFileProbe.probe(bytes)

        assertEquals(TextFileKind.TEXT, result.kind)
        assertEquals("UTF-16BE", result.charset)
    }

    @Test
    fun `utf16le without bom is detected by cjk ratio`() {
        val bytes = chinese.toByteArray(Charsets.UTF_16LE)

        val result = TextFileProbe.probe(bytes)

        assertEquals(TextFileKind.TEXT, result.kind)
        assertEquals("UTF-16LE", result.charset)
    }

    @Test
    fun `utf16be without bom is detected by cjk ratio`() {
        val bytes = chinese.toByteArray(Charsets.UTF_16BE)

        val result = TextFileProbe.probe(bytes)

        assertEquals(TextFileKind.TEXT, result.kind)
        assertEquals("UTF-16BE", result.charset)
    }

    @Test
    fun `bom does not rescue random binary data`() {
        val bytes = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + Random(11).nextBytes(8192)

        val result = TextFileProbe.probe(bytes)

        assertEquals(TextFileKind.BINARY_OR_ENCRYPTED, result.kind)
    }

    @Test
    fun `bom with only control characters is rejected`() {
        val bytes = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + ByteArray(4096)

        val result = TextFileProbe.probe(bytes)

        assertEquals(TextFileKind.BINARY_OR_ENCRYPTED, result.kind)
    }

    @Test
    fun `utf16 ascii without bom stays text`() {
        val bytes = "hello world\n".repeat(64).toByteArray(Charsets.UTF_16LE)

        val result = TextFileProbe.probe(bytes)

        assertEquals(TextFileKind.TEXT, result.kind)
        assertEquals("UTF-16LE", result.charset)
    }

    @Test
    fun `odd length input does not crash`() {
        val bytes = byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0x41)

        val result = TextFileProbe.probe(bytes)

        assertTrue(result.kind == TextFileKind.TEXT || result.kind == TextFileKind.BINARY_OR_ENCRYPTED)
    }

    @Test
    fun `random bytes are rejected as binary or encrypted`() {
        val bytes = Random(7).nextBytes(8192)

        val result = TextFileProbe.probe(bytes)

        assertEquals(TextFileKind.BINARY_OR_ENCRYPTED, result.kind)
        assertTrue(result.reason.contains("entropy"))
    }

    @Test
    fun `archive magic is rejected`() {
        val bytes = byteArrayOf(0x50, 0x4B, 0x03, 0x04) + ByteArray(1024)

        val result = TextFileProbe.probe(bytes)

        assertEquals(TextFileKind.BINARY_OR_ENCRYPTED, result.kind)
    }

    @Test
    fun `undecodable bytes are rejected as unknown`() {
        val bytes = ByteArray(4096) { 0xFF.toByte() }

        val result = TextFileProbe.probe(bytes)

        assertEquals(TextFileKind.UNKNOWN, result.kind)
        assertTrue(result.kind.isRejectedAsText())
    }

    @Test
    fun `binary and encrypted kinds are rejected as text`() {
        assertTrue(TextFileKind.BINARY_OR_ENCRYPTED.isRejectedAsText())
        assertTrue(TextFileKind.UNKNOWN.isRejectedAsText())
        assertEquals(false, TextFileKind.TEXT.isRejectedAsText())
        assertEquals(false, TextFileKind.EMPTY.isRejectedAsText())
    }

    @Test
    fun `empty file is reported as empty`() {
        val result = TextFileProbe.probe(ByteArray(0))

        assertEquals(TextFileKind.EMPTY, result.kind)
    }

    @Test
    fun `read sample does not depend on available`() {
        val input = ByteArrayInputStream("abcdef".toByteArray())

        val sample = TextFileProbe.readSample(input, 4)

        assertEquals("abcd", String(sample))
    }
}
