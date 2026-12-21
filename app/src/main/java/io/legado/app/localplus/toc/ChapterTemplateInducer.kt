package io.legado.app.localplus.toc

/**
 * 从候选短行中归纳"本书自己的标题骨架"，并反编译成一条正则。
 *
 * 例：
 * - `【第12章】归途` -> `^\s*【第\s*[数字]+\s*章】.{0,30}$`
 * - `Chapter 3 - Awakening` -> `^\s*Chapter\s*[数字]+\s*-.{0,30}$`
 */
internal object ChapterTemplateInducer {

    private const val NUM_TOKEN =
        "[0-9０-９零〇一二两三四五六七八九十百千万壹贰叁肆伍陆柒捌玖拾佰仟]+"

    private val NUM_RUN = Regex(NUM_TOKEN)
    private val SUFFIX_CHARS = "章节回卷集部篇话幕、，,:：.．-—_】）)]》〉」』\"'".toSet()

    data class Result(
        val chapterRule: String,
        val prefix: String,
        val suffix: String,
        val count: Int,
        val examples: List<String>,
    )

    data class Skeleton(
        val prefix: String,
        val number: String,
        val suffix: String,
    )

    /** 取一行的骨架：数字前 ≤12 字符 + 数字 + 数字后紧邻的 ≤4 个分隔/单位字符。 */
    fun split(line: String): Skeleton? {
        val value = line.trim()
        if (value.isEmpty()) return null
        val match = NUM_RUN.find(value) ?: return null
        val numberStart = match.range.first
        val numberEnd = match.range.last + 1
        val prefix = value.substring(0, numberStart).takeLast(12).trim()
        val rest = value.substring(numberEnd)
        val suffix = StringBuilder()
        for (ch in rest) {
            if (suffix.length >= 4) break
            if (ch.isWhitespace() || ch in SUFFIX_CHARS) suffix.append(ch) else break
        }
        return Skeleton(prefix, match.value, suffix.toString().trim())
    }

    /** 模板一致性评分使用的骨架（不含数字）。 */
    fun skeletonKey(title: String): Pair<String, String> {
        val skeleton = split(title) ?: return "__none__" to ""
        return skeleton.prefix to skeleton.suffix
    }

    fun induce(lines: List<String>, minCount: Int = 3): Result? {
        if (lines.isEmpty()) return null
        val counts = HashMap<Pair<String, String>, Int>()
        val sequences = HashMap<Pair<String, String>, MutableList<Int>>()
        val examples = HashMap<Pair<String, String>, MutableList<String>>()

        for (line in lines) {
            val skeleton = split(line) ?: continue
            val key = skeleton.prefix to skeleton.suffix
            counts[key] = (counts[key] ?: 0) + 1
            ChapterOrdinal.parseNumber(skeleton.number)?.let { number ->
                sequences.getOrPut(key) { mutableListOf() }.add(number)
            }
            val list = examples.getOrPut(key) { mutableListOf() }
            if (list.size < 5) list.add(line.trim())
        }
        if (counts.isEmpty()) return null

        val best = counts.maxByOrNull { (key, count) ->
            val seqs = sequences[key].orEmpty()
            val continuity = if (seqs.size >= 2) {
                val min = seqs.min()
                val max = seqs.max()
                val span = max - min + 1
                if (span > 0) seqs.toSet().size.toDouble() / span else 0.0
            } else {
                0.0
            }
            count * (0.4 + 0.6 * continuity)
        } ?: return null

        if (best.value < minCount) return null
        val prefix = best.key.first
        val suffix = best.key.second
        val pattern = buildString {
            append("^\\s*")
            if (prefix.isNotEmpty()) {
                append(Regex.escape(prefix))
                append("\\s*")
            }
            append(NUM_TOKEN)
            append("\\s*")
            if (suffix.isNotEmpty()) {
                append(Regex.escape(suffix))
            }
            append(".{0,30}$")
        }
        return Result(
            chapterRule = pattern,
            prefix = prefix,
            suffix = suffix,
            count = best.value,
            examples = examples[best.key].orEmpty(),
        )
    }
}
