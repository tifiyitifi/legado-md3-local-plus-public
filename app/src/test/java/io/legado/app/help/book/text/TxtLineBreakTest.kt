package io.legado.app.help.book.text

import org.junit.Assert.assertEquals
import org.junit.Test

class TxtLineBreakTest {

    @Test
    fun `utf8 line break is found at lf`() {
        val bytes = "A\nB".toByteArray()

        assertEquals(1, TxtLineBreak.firstLineBreakStart(bytes, 0, bytes.size, "UTF-8"))
        assertEquals(1, TxtLineBreak.lastLineBreakStart(bytes, 0, bytes.size, "UTF-8"))
    }

    @Test
    fun `utf16le line break starts at code unit boundary`() {
        val bytes = "A\nB".toByteArray(Charsets.UTF_16LE)

        assertEquals(2, TxtLineBreak.firstLineBreakStart(bytes, 0, bytes.size, "UTF-16LE"))
        assertEquals(2, TxtLineBreak.lastLineBreakStart(bytes, 0, bytes.size, "UTF-16LE"))
    }

    @Test
    fun `utf16be line break starts before the lf byte`() {
        val bytes = "A\nB".toByteArray(Charsets.UTF_16BE)

        assertEquals(2, TxtLineBreak.firstLineBreakStart(bytes, 0, bytes.size, "UTF-16BE"))
        assertEquals(2, TxtLineBreak.lastLineBreakStart(bytes, 0, bytes.size, "UTF-16BE"))
    }

    @Test
    fun `line break length follows the code unit size`() {
        assertEquals(1, TxtLineBreak.lineBreakLength("UTF-8"))
        assertEquals(1, TxtLineBreak.lineBreakLength("GB18030"))
        assertEquals(2, TxtLineBreak.lineBreakLength("UTF-16LE"))
        assertEquals(2, TxtLineBreak.lineBreakLength("UTF-16BE"))
    }

    @Test
    fun `last line break returns the final boundary`() {
        val bytes = "A\nB\nC".toByteArray(Charsets.UTF_16BE)

        assertEquals(6, TxtLineBreak.lastLineBreakStart(bytes, 0, bytes.size, "UTF-16BE"))
    }
}
