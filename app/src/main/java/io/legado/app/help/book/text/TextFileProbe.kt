package io.legado.app.help.book.text

import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.Locale
import kotlin.math.ln
import kotlin.math.min

/**
 * 本地文本文件的编码与可读性探测。
 *
 * 这里刻意不依赖 Android 和 ICU：先用字节统计排除加密/压缩/二进制文件，再做严格解码。
 * 加密文件（熵接近 8、几乎没有中文）过去会被 ICU 以低置信度猜成 UTF-16LE，最终在阅读器
 * 里显示成整本乱码；调用方必须先看 [TextProbeResult.kind]，不能只取 charset。
 */
enum class TextFileKind {
    TEXT,
    EMPTY,
    BINARY_OR_ENCRYPTED,
    UNKNOWN,
}

data class TextProbeResult(
    val charset: String?,
    val confidence: Int,
    val kind: TextFileKind,
    val reason: String,
)

/** 无法按文本读取：确定是二进制/加密，或没有任何编码能完整解码。 */
fun TextFileKind.isRejectedAsText(): Boolean =
    this == TextFileKind.BINARY_OR_ENCRYPTED || this == TextFileKind.UNKNOWN

object TextFileProbe {

    const val DEFAULT_SAMPLE_SIZE = 64 * 1024

    private const val ANALYSIS_LIMIT = 64 * 1024
    private const val ENTROPY_THRESHOLD = 7.5
    private const val CONTROL_RATIO_THRESHOLD = 0.05
    private const val NUL_RATIO_THRESHOLD = 0.02
    private const val UTF16_CJK_RATIO_THRESHOLD = 0.25
    private const val UTF16_REPLACEMENT_RATIO_THRESHOLD = 0.05
    private const val UTF16_ZERO_RATIO_THRESHOLD = 0.30
    private const val UTF16_OTHER_ZERO_RATIO_THRESHOLD = 0.05
    private const val UTF16_TEXT_ENTROPY_THRESHOLD = 11.5
    private const val UTF16_TEXT_DISTINCT_RATIO_THRESHOLD = 0.9
    private const val MAX_TRAILING_TRIM = 4

    private val gb18030: Charset = Charset.forName("GB18030")

    private val archiveMagics = arrayOf(
        intArrayOf(0x50, 0x4B, 0x03, 0x04), // zip / epub
        intArrayOf(0x52, 0x61, 0x72, 0x21), // rar
        intArrayOf(0x37, 0x7A, 0xBC, 0xAF, 0x27, 0x1C), // 7z
        intArrayOf(0x1F, 0x8B), // gzip
        intArrayOf(0x42, 0x5A, 0x68), // bzip2
        intArrayOf(0xFD, 0x37, 0x7A, 0x58, 0x5A, 0x00), // xz
        intArrayOf(0x25, 0x50, 0x44, 0x46), // pdf
        intArrayOf(0x89, 0x50, 0x4E, 0x47), // png
        intArrayOf(0xFF, 0xD8, 0xFF), // jpeg
    )

    /**
     * 从流里读取最多 [limit] 字节。调用方负责关闭流；这里不依赖 available()，
     * 因为 content provider 的流经常返回 0。
     */
    fun readSample(input: InputStream, limit: Int = DEFAULT_SAMPLE_SIZE): ByteArray {
        if (limit <= 0) return ByteArray(0)
        val buffer = ByteArray(limit)
        var read = 0
        while (read < limit) {
            val count = input.read(buffer, read, limit - read)
            if (count <= 0) break
            read += count
        }
        return if (read == limit) buffer else buffer.copyOf(read)
    }

    fun probe(bytes: ByteArray): TextProbeResult {
        if (bytes.isEmpty()) {
            return TextProbeResult(null, 0, TextFileKind.EMPTY, "empty")
        }
        val sample = if (bytes.size > ANALYSIS_LIMIT) bytes.copyOf(ANALYSIS_LIMIT) else bytes
        val stats = ByteStats.of(sample)
        if (isArchiveMagic(sample)) {
            return TextProbeResult(null, 0, TextFileKind.BINARY_OR_ENCRYPTED, "archive magic")
        }

        // BOM 不能直接免检：BOM + 随机数据过去会被当成整本可读文本。
        detectBom(sample)?.let { bom ->
            val charset = runCatching { Charset.forName(bom.charset) }.getOrNull()
            if (charset != null) {
                val text = if (bom.length < sample.size) {
                    String(sample, bom.length, sample.size - bom.length, charset)
                } else {
                    ""
                }
                val plausible = when (charset.name().uppercase(Locale.ROOT)) {
                    // UTF-16 随机字节会解出大量不同的代码单元，保留字符熵检查。
                    "UTF-16", "UTF-16LE", "UTF-16BE" -> isPlausibleUtf16Text(text)
                    // UTF-8/UTF-32 的合法性已经由严格解码和替换字符/控制字符检查覆盖；
                    // 不能把 UTF-16 的“低多样性”要求套到合法的高多样性 UTF-8 文本上。
                    else -> isPlausibleDecodedText(text)
                }
                if (!plausible) {
                    return TextProbeResult(
                        null,
                        0,
                        TextFileKind.BINARY_OR_ENCRYPTED,
                        stats.describe(),
                    )
                }
            }
            // 极少数 BOM 编码（例如 UTF-32）当前 JVM 不提供 Charset，保留旧的信任 BOM 行为。
            return TextProbeResult(bom.charset, 100, TextFileKind.TEXT, "bom")
        }

        // 无 BOM 的 UTF-16 含大量 0 字节，必须在通用二进制统计之前识别；
        // 识别本身已校验替换字符、CJK 比例或零字节奇偶性。
        detectUtf16WithoutBom(sample)?.let { return it }

        if (stats.looksBinary()) {
            return TextProbeResult(null, 0, TextFileKind.BINARY_OR_ENCRYPTED, stats.describe())
        }

        decodeStrict(sample, Charsets.UTF_8)?.let { text ->
            val confidence = if (text.isBlank()) 15 else 100
            return TextProbeResult(
                "UTF-8",
                confidence,
                TextFileKind.TEXT,
                if (text.isBlank()) "ascii" else "utf8",
            )
        }

        decodeStrict(sample, gb18030)?.let { text ->
            if (text.isNotBlank()) {
                return TextProbeResult(
                    "GB18030",
                    90,
                    TextFileKind.TEXT,
                    "gb18030 ${stats.describe()}",
                )
            }
        }

        return TextProbeResult(null, 0, TextFileKind.UNKNOWN, stats.describe())
    }

    private data class Bom(val charset: String, val length: Int)

    private fun detectBom(bytes: ByteArray): Bom? {
        if (bytes.size >= 4) {
            if (bytes.u(0) == 0xFF && bytes.u(1) == 0xFE &&
                bytes.u(2) == 0x00 && bytes.u(3) == 0x00
            ) {
                return Bom("UTF-32LE", 4)
            }
            if (bytes.u(0) == 0x00 && bytes.u(1) == 0x00 &&
                bytes.u(2) == 0xFE && bytes.u(3) == 0xFF
            ) {
                return Bom("UTF-32BE", 4)
            }
        }
        if (bytes.size >= 3 &&
            bytes.u(0) == 0xEF && bytes.u(1) == 0xBB && bytes.u(2) == 0xBF
        ) {
            return Bom("UTF-8", 3)
        }
        if (bytes.size >= 2) {
            if (bytes.u(0) == 0xFF && bytes.u(1) == 0xFE) {
                return Bom("UTF-16LE", 2)
            }
            if (bytes.u(0) == 0xFE && bytes.u(1) == 0xFF) {
                return Bom("UTF-16BE", 2)
            }
        }
        return null
    }

    private fun detectUtf16WithoutBom(bytes: ByteArray): TextProbeResult? {
        if (bytes.size < 8 || bytes.size % 2 != 0) return null
        val units = bytes.size / 2
        var evenZeros = 0
        var oddZeros = 0
        for (index in 0 until units) {
            if (bytes.u(index * 2) == 0x00) evenZeros++
            if (bytes.u(index * 2 + 1) == 0x00) oddZeros++
        }
        val evenZeroRatio = evenZeros.toDouble() / units
        val oddZeroRatio = oddZeros.toDouble() / units
        if (oddZeroRatio >= UTF16_ZERO_RATIO_THRESHOLD &&
            evenZeroRatio <= UTF16_OTHER_ZERO_RATIO_THRESHOLD
        ) {
            val text = String(bytes, Charsets.UTF_16LE)
            if (isPlausibleUtf16Text(text)) {
                return TextProbeResult("UTF-16LE", 80, TextFileKind.TEXT, "utf16le zero parity")
            }
        }
        if (evenZeroRatio >= UTF16_ZERO_RATIO_THRESHOLD &&
            oddZeroRatio <= UTF16_OTHER_ZERO_RATIO_THRESHOLD
        ) {
            val text = String(bytes, Charsets.UTF_16BE)
            if (isPlausibleUtf16Text(text)) {
                return TextProbeResult("UTF-16BE", 80, TextFileKind.TEXT, "utf16be zero parity")
            }
        }

        val leText = String(bytes, Charsets.UTF_16LE)
        val beText = String(bytes, Charsets.UTF_16BE)
        val leCjk = cjkRatio(leText)
        val beCjk = cjkRatio(beText)
        val leBad = replacementRatio(leText)
        val beBad = replacementRatio(beText)
        return when {
            leCjk >= UTF16_CJK_RATIO_THRESHOLD &&
                leBad <= UTF16_REPLACEMENT_RATIO_THRESHOLD &&
                leCjk > beCjk * 2 -> {
                TextProbeResult("UTF-16LE", 70, TextFileKind.TEXT, "utf16le cjk")
            }

            beCjk >= UTF16_CJK_RATIO_THRESHOLD &&
                beBad <= UTF16_REPLACEMENT_RATIO_THRESHOLD &&
                beCjk > leCjk * 2 -> {
                TextProbeResult("UTF-16BE", 70, TextFileKind.TEXT, "utf16be cjk")
            }

            else -> null
        }
    }

    /**
     * UTF-16 文本的字节熵天然偏高（每个字符拆成两个字节），不能直接套用字节熵阈值。
     * 这里对解码后的字符计算熵：正常文本字符分布集中，随机二进制接近 log2(sample)。
     */
    private fun isPlausibleUtf16Text(text: String): Boolean {
        if (text.isEmpty()) return false
        if (replacementRatio(text) > UTF16_REPLACEMENT_RATIO_THRESHOLD) return false
        if (controlRatio(text) > CONTROL_RATIO_THRESHOLD) return false
        val counts = IntArray(Char.MAX_VALUE.code + 1)
        for (char in text) counts[char.code]++
        val distinct = counts.count { it != 0 }
        // 随机二进制几乎每个代码单元都不同；短样本（例如 BOM + 一行标题）不适用这个比例。
        if (text.length >= 64 &&
            distinct.toDouble() / text.length >= UTF16_TEXT_DISTINCT_RATIO_THRESHOLD
        ) {
            return false
        }
        return charEntropy(text) < UTF16_TEXT_ENTROPY_THRESHOLD
    }

    /** UTF-8/UTF-32 的 BOM 文本：只排除无法解码、控制字符过多的内容。 */
    private fun isPlausibleDecodedText(text: String): Boolean {
        if (text.isEmpty()) return true
        if (replacementRatio(text) > UTF16_REPLACEMENT_RATIO_THRESHOLD) return false
        return controlRatio(text) <= CONTROL_RATIO_THRESHOLD
    }

    private fun controlRatio(text: String): Double {
        if (text.isEmpty()) return 0.0
        var controls = 0
        for (char in text) {
            if (char.code < 0x20 && char != '\n' && char != '\r' && char != '\t') {
                controls++
            }
        }
        return controls.toDouble() / text.length
    }

    private fun charEntropy(text: String): Double {
        val counts = IntArray(Char.MAX_VALUE.code + 1)
        for (char in text) counts[char.code]++
        var entropy = 0.0
        for (count in counts) {
            if (count == 0) continue
            val probability = count.toDouble() / text.length
            entropy -= probability * (ln(probability) / ln(2.0))
        }
        return entropy
    }

    private fun decodeStrict(bytes: ByteArray, charset: Charset): String? {
        val maxTrim = min(MAX_TRAILING_TRIM, (bytes.size - 1).coerceAtLeast(0))
        for (trim in 0..maxTrim) {
            val decoder = charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            try {
                return decoder.decode(ByteBuffer.wrap(bytes, 0, bytes.size - trim)).toString()
            } catch (_: CharacterCodingException) {
                // 末尾可能只是被样本边界截断的多字节序列，继续向前裁 1 字节重试。
            }
        }
        return null
    }

    private fun cjkRatio(text: String): Double {
        if (text.isEmpty()) return 0.0
        var counted = 0
        var cjk = 0
        for (char in text) {
            if (char.isWhitespace()) continue
            counted++
            if (char.isCjk()) cjk++
        }
        return if (counted == 0) 0.0 else cjk.toDouble() / counted
    }

    private fun replacementRatio(text: String): Double {
        if (text.isEmpty()) return 1.0
        var bad = 0
        for (char in text) {
            if (char == '\uFFFD') {
                bad++
            } else if (char.isISOControl() && char != '\n' && char != '\r' && char != '\t') {
                bad++
            }
        }
        return bad.toDouble() / text.length
    }

    private fun Char.isCjk(): Boolean =
        this in '\u3400'..'\u4DBF' ||
            this in '\u4E00'..'\u9FFF' ||
            this in '\uF900'..'\uFAFF'

    private fun isArchiveMagic(bytes: ByteArray): Boolean {
        return archiveMagics.any { magic ->
            bytes.size >= magic.size && magic.indices.all { bytes.u(it) == magic[it] }
        }
    }

    private fun ByteArray.u(index: Int): Int = this[index].toInt() and 0xFF

    private data class ByteStats(
        val entropy: Double,
        val controlRatio: Double,
        val nulRatio: Double,
    ) {

        fun looksBinary(): Boolean {
            return entropy >= ENTROPY_THRESHOLD ||
                controlRatio >= CONTROL_RATIO_THRESHOLD ||
                nulRatio >= NUL_RATIO_THRESHOLD
        }

        fun describe(): String {
            return String.format(
                Locale.US,
                "entropy=%.2f control=%.3f nul=%.3f",
                entropy,
                controlRatio,
                nulRatio,
            )
        }

        companion object {
            fun of(bytes: ByteArray): ByteStats {
                if (bytes.isEmpty()) {
                    return ByteStats(0.0, 0.0, 0.0)
                }
                val counts = IntArray(256)
                var control = 0
                var nul = 0
                for (byte in bytes) {
                    val value = byte.toInt() and 0xFF
                    counts[value]++
                    if (value == 0) {
                        nul++
                    } else if (value < 0x09 || value in 0x0E..0x1F) {
                        control++
                    }
                }
                var entropy = 0.0
                for (count in counts) {
                    if (count == 0) continue
                    val probability = count.toDouble() / bytes.size
                    entropy -= probability * (ln(probability) / ln(2.0))
                }
                return ByteStats(
                    entropy = entropy,
                    controlRatio = control.toDouble() / bytes.size,
                    nulRatio = nul.toDouble() / bytes.size,
                )
            }
        }
    }
}
