package io.legado.app.localplus.toc

import io.legado.app.help.book.text.TxtLineBreak
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.charset.Charset
import kotlin.math.min

/**
 * 轻量稀疏采样：头部 + 均匀分布的若干窗口。
 *
 * 目标是在不把整本书解码成 String 的前提下，看到全书各段的标题形态。
 * 窗口边界会对齐到换行符，避免截断多字节字符。
 */
internal object TxtTocSampler {

    const val WINDOW_COUNT = 8
    const val WINDOW_SIZE = 96 * 1024
    private const val SMALL_FILE_LIMIT = 2 * 1024 * 1024

    /**
     * @param head 调用方已经读出的文件头（从 0 开始）
     * @param stream 与 [head] 同一个流，位置在 head 之后
     * @param totalBytes 文件总字节数；未知时传 0
     */
    fun sample(
        head: ByteArray,
        stream: InputStream,
        charset: Charset,
        totalBytes: Long,
    ): List<TxtTocSampleWindow> {
        val total = if (totalBytes > 0) totalBytes else head.size.toLong()
        if (total <= SMALL_FILE_LIMIT) {
            val restLength = (total - head.size).coerceAtLeast(0L).toInt()
            val rest = readUpTo(stream, restLength)
            val all = ByteArray(head.size + rest.size)
            head.copyInto(all, 0)
            rest.copyInto(all, head.size)
            return listOfNotNull(decodeWindow(0, 0, all, charset))
        }

        val result = ArrayList<TxtTocSampleWindow>(WINDOW_COUNT + 1)
        decodeWindow(0, 0, head, charset)?.let { result.add(it) }

        var position = head.size.toLong()
        val remaining = total - head.size
        val maxStart = (total - WINDOW_SIZE).coerceAtLeast(head.size.toLong())
        // UTF-16 的窗口必须落在代码单元边界；否则 String 会把高低字节拆开，所有窗口都错位。
        val unit = TxtLineBreak.lineBreakLength(charset.name())

        for (i in 0 until WINDOW_COUNT) {
            val center = head.size + (remaining * (i + 0.5) / WINDOW_COUNT).toLong()
            val start = alignUp(
                (center - WINDOW_SIZE / 2).coerceIn(head.size.toLong(), maxStart),
                unit,
            )
            if (start < position || start >= total) continue
            skipFully(stream, start - position)
            val bytes = readUpTo(stream, WINDOW_SIZE)
            position = start + bytes.size
            decodeWindow(result.size, start, bytes, charset)?.let { result.add(it) }
        }
        return result
    }

    private fun decodeWindow(
        index: Int,
        baseOffset: Long,
        bytes: ByteArray,
        charset: Charset,
    ): TxtTocSampleWindow? {
        if (bytes.isEmpty()) return null
        val charsetName = charset.name()
        val newlineLength = TxtLineBreak.lineBreakLength(charsetName)
        val start: Int
        val end: Int
        if (index == 0) {
            start = 0
            val lastNewline = TxtLineBreak.lastLineBreakStart(bytes, 0, bytes.size, charsetName)
            end = if (lastNewline > 0) {
                (lastNewline + newlineLength).coerceAtMost(bytes.size)
            } else {
                bytes.size
            }
        } else {
            val firstNewline = TxtLineBreak.firstLineBreakStart(bytes, 0, bytes.size, charsetName)
            if (firstNewline < 0) return null
            start = firstNewline + newlineLength
            val lastNewline = TxtLineBreak.lastLineBreakStart(bytes, 0, bytes.size, charsetName)
            if (lastNewline < start) return null
            end = (lastNewline + newlineLength).coerceAtMost(bytes.size)
        }
        if (end <= start) return null
        val decoded = String(bytes, start, end - start, charset)
        // 文件头若带 BOM，解码后会留下 U+FEFF，导致首行「目录」匹配不到 TOC_HEADER。
        // 只在第一个窗口剥离，并把 baseOffset 推进 BOM 的字节数，保持偏移语义一致。
        val text = if (index == 0) decoded.removePrefix("\uFEFF") else decoded
        if (text.isBlank()) return null
        val bomBytes = if (text.length != decoded.length) bomByteLength(charset) else 0
        return TxtTocSampleWindow(
            index = index,
            baseOffsetBytes = baseOffset + start + bomBytes,
            text = text,
            lineCount = countLines(text),
        )
    }

    private fun alignUp(value: Long, unit: Int): Long =
        if (unit <= 1) value else ((value + unit - 1) / unit) * unit

    private fun bomByteLength(charset: Charset): Int = when {
        charset.name().startsWith("UTF-32", ignoreCase = true) -> 4
        charset.name().startsWith("UTF-16", ignoreCase = true) -> 2
        charset.name().equals("UTF-8", ignoreCase = true) -> 3
        else -> 0
    }

    private fun countLines(text: String): Int {
        if (text.isEmpty()) return 0
        var lines = 1
        for (ch in text) {
            if (ch == '\n') lines++
        }
        if (text.endsWith('\n')) lines--
        return lines.coerceAtLeast(1)
    }

    private fun skipFully(stream: InputStream, count: Long) {
        var remaining = count
        val buffer = ByteArray(8 * 1024)
        while (remaining > 0) {
            val skipped = stream.skip(remaining)
            if (skipped > 0) {
                remaining -= skipped
                continue
            }
            val read = stream.read(buffer, 0, min(buffer.size.toLong(), remaining).toInt())
            if (read <= 0) return
            remaining -= read
        }
    }

    private fun readUpTo(stream: InputStream, max: Int): ByteArray {
        if (max <= 0) return ByteArray(0)
        val out = ByteArrayOutputStream(min(max, 64 * 1024))
        val buffer = ByteArray(32 * 1024)
        var remaining = max
        while (remaining > 0) {
            val read = stream.read(buffer, 0, min(buffer.size, remaining))
            if (read <= 0) break
            out.write(buffer, 0, read)
            remaining -= read
        }
        return out.toByteArray()
    }
}
