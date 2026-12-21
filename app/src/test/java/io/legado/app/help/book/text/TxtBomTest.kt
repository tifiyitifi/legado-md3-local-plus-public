package io.legado.app.help.book.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.InputStream

class TxtBomTest {

    @Test
    fun `prefix is read fully across short reads`() {
        val input = ChunkedInputStream(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
        val target = ByteArray(8)

        val read = TxtBom.readPrefix(input, target)

        assertEquals(3, read)
        assertTrue(TxtBom.isUtf8Bom(target, read))
    }

    @Test
    fun `short file is not treated as a complete bom`() {
        val input = ChunkedInputStream(byteArrayOf(0xEF.toByte(), 0xBB.toByte()))
        val target = ByteArray(8)

        val read = TxtBom.readPrefix(input, target)

        assertEquals(2, read)
        assertFalse(TxtBom.isUtf8Bom(target, read))
    }

    /** 每次最多返回 1 字节，模拟 content provider 的短读。 */
    private class ChunkedInputStream(private val source: ByteArray) : InputStream() {
        private var position = 0
        override fun read(): Int =
            if (position < source.size) source[position++].toInt() and 0xFF else -1

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (position >= source.size) return -1
            if (length <= 0) return 0
            buffer[offset] = source[position++]
            return 1
        }
    }
}
