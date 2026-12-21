package io.legado.app.localplus.toc

import androidx.documentfile.provider.DocumentFile
import io.legado.app.data.appDb
import io.legado.app.data.entities.Book
import io.legado.app.help.book.getLocalUri
import io.legado.app.model.localBook.LocalBook
import io.legado.app.utils.EncodingDetect
import splitties.init.appCtx
import java.io.File
import java.io.InputStream
import java.nio.charset.Charset
import java.util.concurrent.ConcurrentHashMap

/**
 * Book/文件层桥接：读取文件头、稀疏采样、取启用的目录规则，调用纯算法 [TxtTocDetector]。
 *
 * 该对象是 Local+ 与上游 `TextFile` 之间唯一的集成点。
 */
internal object TxtTocBookDetector {

    private const val HEAD_BUFFER_SIZE = 512_000

    /** 派生规则不在数据库中，卷规则用内存缓存供 TextFile 查询。 */
    private val volumeRuleCache = ConcurrentHashMap<String, String>()

    fun volumeRuleFor(chapterRule: String): String? = volumeRuleCache[chapterRule]

    fun detect(
        book: Book,
        presets: List<TxtTocCandidateRule>? = null,
    ): TxtTocDetection? = runCatching {
        LocalBook.getBookInputStream(book).use { stream ->
            val head = readHead(stream)
            if (head.isEmpty()) return@use null
            val charsetName = book.charset?.takeIf { it.isNotBlank() }
                ?: EncodingDetect.getEncode(head).also { book.charset = it }
            val charset = book.fileCharset()
            val totalBytes = localByteLength(book)
                ?: (head.size + stream.available()).toLong()
            val estimatedTotalChars = if (totalBytes > 0) {
                (totalBytes / bytesPerChar(charset)).toInt()
            } else {
                0
            }
            val rules = presets ?: appDb.txtTocRuleDao.enabled.map {
                TxtTocCandidateRule(
                    id = it.id.toString(),
                    name = it.name,
                    chapterRule = it.chapterRule,
                    volumeRule = it.volumeRule,
                )
            }
            val windows = TxtTocSampler.sample(head, stream, charset, totalBytes)
            TxtTocDetector.detect(windows, rules, estimatedTotalChars)
        }
    }.getOrNull()

    fun rememberVolumeRule(chapterRule: String, volumeRule: String?) {
        if (volumeRule.isNullOrBlank()) return
        volumeRuleCache[chapterRule] = volumeRule
    }

    private fun readHead(stream: InputStream): ByteArray {
        val buffer = ByteArray(HEAD_BUFFER_SIZE)
        var length = 0
        while (length < buffer.size) {
            val read = stream.read(buffer, length, buffer.size - length)
            if (read <= 0) break
            length += read
        }
        return if (length == 0) ByteArray(0) else buffer.copyOf(length)
    }

    private fun localByteLength(book: Book): Long? = runCatching {
        val uri = book.getLocalUri()
        when (uri.scheme?.lowercase()) {
            "file" -> uri.path?.let { path ->
                File(path).takeIf { it.exists() }?.length()
            }

            "content" -> DocumentFile.fromSingleUri(appCtx, uri)?.length()
            else -> null
        }
    }.getOrNull()

    private fun bytesPerChar(charset: Charset): Long {
        val name = charset.name().uppercase()
        return when {
            name.contains("UTF-8") -> 3L
            name.startsWith("GB") -> 2L
            name.contains("UTF-16") -> 2L
            else -> 1L
        }
    }
}
