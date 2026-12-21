package io.legado.app.help.book.text

import java.io.InputStream

/**
 * UTF-8 BOM 前缀读取。
 *
 * content provider 的流可能短读；旧实现只调用一次 `read(.., 3)`，读到 1–2 字节时会把
 * BOM 后半段当成正文，后续块全部错位。这里循环读满 3 字节，并由调用方确认实际读满。
 */
object TxtBom {

    const val UTF8_LENGTH = 3

    fun readPrefix(input: InputStream, target: ByteArray): Int {
        if (target.size < UTF8_LENGTH) return 0
        var read = 0
        while (read < UTF8_LENGTH) {
            val count = input.read(target, read, UTF8_LENGTH - read)
            if (count <= 0) break
            read += count
        }
        return read
    }

    fun isUtf8Bom(bytes: ByteArray, readLength: Int): Boolean =
        readLength == UTF8_LENGTH &&
            bytes.size >= UTF8_LENGTH &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
}
