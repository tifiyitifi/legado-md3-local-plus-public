package io.legado.app.help.book

import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.net.toUri
import io.legado.app.constant.BookType
import io.legado.app.data.entities.Book
import io.legado.app.domain.model.BookMatchKey

/**
 * 本地书籍的文件位置：身份比对与「同名书消歧」提示的唯一实现。
 *
 * 书架的 [io.legado.app.data.entities.Book] 和本地书库的
 * [io.legado.app.localplus.localshelf.domain.LocalShelfItem] 是两个独立模型，但两边都要回答
 * 同一组问题：
 *
 * 1. 这两条记录是不是同一个文件（导入页「已在书架」、失效书接回）；
 * 2. 这批同名书各自来自哪个目录，能否用最短的路径后缀区分它们。
 *
 * 两套实现各写一遍必然漂移，因此全部收在这里。所有判定都只读字符串，不做 IO：
 * 文件可能已被外删或授权失效，探测本身不能有副作用。
 */
object BookLocation {

    /** 位置提示的显示策略。 */
    enum class LocationHintMode {
        /** 完全不显示。 */
        Off,

        /** 只在同名冲突、且提示确实能区分时显示。 */
        ConflictOnly,

        /** 每本本地书都显示：基线是父目录，冲突时自动加深。 */
        Always;

        companion object {
            fun fromStorage(value: Int): LocationHintMode =
                entries.getOrElse(value) { Always }
        }
    }

    /**
     * 一条位置提示。
     *
     * @param text 展示文本，多段用 `/` 连接。
     * @param distinguishes 是否真的把同名书区分开了；false 表示只是基线
     *   （同一目录下无法再区分，或本来就没有冲突）。角标这类单行位置用它决定
     *   要不要让位给媒体类型标签。
     */
    data class Hint(val text: String, val distinguishes: Boolean = false)

    /**
     * 参与消歧的一条候选。
     *
     * @param key 调用方用于回填提示的稳定键（书架用 bookUrl，本地书库用条目 key）。
     * @param title 用户实际看到的书名；本地书库用文件显示名，书架用 `Book.name`。
     * @param author 作者；可为空，空作者不参与作者分流。
     * @param bookUrl 书籍地址，用来推导路径；不可读时传空串。
     * @param locationLabel 优先于目录的定位标签（压缩包解压出的书只有它有意义）；可为空。
     * @param fallback 路径和定位标签都还原不出时的兜底标签（源显示名）；可为空。
     */
    data class Candidate(
        val key: String,
        val title: String,
        val author: String = "",
        val bookUrl: String = "",
        val locationLabel: String? = null,
        val fallback: String? = null,
    )

    /**
     * 同一文件的身份键：`content` URI 用 authority + documentId，普通路径用规范化路径。
     *
     * 必须用 documentId 而不是原始 URI：同一个文件从 SAF tree 列表拿到的 URI 带 `tree/` 段，
     * 从文件选择器拿到的是单文档 URI，两者字符串不同但指向同一个文档。用字符串比较会把
     * 同一本书判成「不在书架」，再导入一次就裂成两条 Book。
     *
     * @return null 表示无法建立身份（空地址）；调用方应退回其他判据。
     */
    fun identity(bookUrl: String): String? {
        if (bookUrl.isBlank()) return null
        if (isContentUri(bookUrl)) {
            val uri = bookUrl.toUri()
            val documentId = documentId(uri) ?: return null
            return "${uri.authority}|$documentId"
        }
        return splitSegments(filePath(bookUrl)).joinToString("/").takeIf { it.isNotBlank() }
    }

    /**
     * 完整路径段（含文件名），用于展示完整位置。
     *
     * 无法还原层级时返回空列表，调用方必须显式降级（只显示文件名或什么都不显示），
     * 不能伪造路径。
     */
    fun segments(bookUrl: String): List<String> {
        if (bookUrl.isBlank()) return emptyList()
        if (isContentUri(bookUrl)) {
            val documentId = documentId(bookUrl.toUri()) ?: return emptyList()
            return documentSegments(documentId)
        }
        return splitSegments(filePath(bookUrl))
    }

    /**
     * 计算位置提示（只要文本）。
     *
     * 规则见 [hintsDetailed]；这里只是去掉区分标记的便捷入口。
     */
    fun hints(
        candidates: List<Candidate>,
        mode: LocationHintMode = LocationHintMode.ConflictOnly,
    ): Map<String, String> = hintsDetailed(candidates, mode).mapValues { it.value.text }

    /**
     * 计算同名书的位置提示。
     *
     * 规则：先按规范化书名分桶（[BookMatchKey.of]，与加入书架查重、阅读记录聚合共用），
     * 桶内再按作者分流。
     *
     * - [LocationHintMode.ConflictOnly]：只有同一组里出现两条以上记录、且提示能把它们区分开时
     *   才产生提示，无冲突的书不受影响。
     * - [LocationHintMode.Always]：每本书都至少有一条基线提示（父目录）；同名冲突时自动加深
     *   后缀。同一目录下无法再区分时允许两条显示相同文本（诚实好过空白），有
     *   [Candidate.locationLabel] / [Candidate.fallback] 时优先它们。
     * - [LocationHintMode.Off]：不产生提示。
     *
     * 同一组内取「能区分所有成员的最短目录后缀」：从最后一段目录开始往上加，直到成员之间
     * 两两不同。
     *
     * @return key -> 提示；无法给出提示的 key 不出现在结果里。
     */
    fun hintsDetailed(
        candidates: List<Candidate>,
        mode: LocationHintMode = LocationHintMode.ConflictOnly,
    ): Map<String, Hint> {
        if (mode == LocationHintMode.Off || candidates.isEmpty()) return emptyMap()
        val result = HashMap<String, Hint>()

        val byName = candidates
            .filter { it.title.isNotBlank() }
            .groupBy { BookMatchKey.of(it.title) }

        byName.values.forEach { bucket ->
            conflictGroups(bucket).forEach { group ->
                if (group.size >= 2 || mode == LocationHintMode.Always) {
                    assignGroupHints(group, result, mode)
                }
            }
        }
        return result
    }

    /**
     * 桶内按作者分流。
     *
     * 不直接用 [BookMatchKey.authorCompatible] 做等价分组：它把「任一方作者为空」判为兼容，
     * 铺开成传递闭包会把不同作者的同名书并进一组。展示层面宁可少提示也不要误提示，
     * 因此只在「桶内至多一个非空作者」时整桶视为同一组，否则按作者精确分组。
     */
    private fun conflictGroups(bucket: List<Candidate>): Collection<List<Candidate>> {
        val authorKeys = bucket
            .map { BookMatchKey.of(it.author) }
            .filter { it.isNotEmpty() }
            .distinct()
        return if (authorKeys.size <= 1) {
            listOf(bucket)
        } else {
            bucket.groupBy { BookMatchKey.of(it.author) }.values
        }
    }

    private fun assignGroupHints(
        group: List<Candidate>,
        out: MutableMap<String, Hint>,
        mode: LocationHintMode,
    ) {
        if (group.size == 1) {
            val label = baselineLabel(group[0]) ?: return
            out[group[0].key] = Hint(label, distinguishes = false)
            return
        }
        val dirs = group.map { dirSegmentsOf(it.bookUrl) }
        // 只在至少两条记录能还原目录时才有「最短区分后缀」可言；
        // 剩余记录没有路径信息，必须由定位标签/兜底标签补齐，否则它的提示会与别人重合。
        val depth = dirs.filter { it.isNotEmpty() }.takeIf { it.size >= 2 }?.let(::minimalUniqueDepth)

        fun labelAt(index: Int): String? {
            val dir = dirs[index]
            return if (depth != null && dir.isNotEmpty()) {
                suffixOf(dir, depth).joinToString("/")
            } else {
                group[index].locationLabel?.takeIf { it.isNotBlank() }
                    ?: group[index].fallback?.takeIf { it.isNotBlank() }
            }
        }

        val labels = group.indices.map(::labelAt)
        // 提示必须两两不同：两条相同的提示等于没提示，还多占一行版面。
        if (labels.all { !it.isNullOrBlank() } && labels.distinct().size == labels.size) {
            group.forEachIndexed { index, candidate ->
                out[candidate.key] = Hint(labels[index]!!, distinguishes = true)
            }
            return
        }
        if (mode == LocationHintMode.Always) {
            // 同名同目录：路径本身区分不了。允许两条显示同一基线，有压缩包名/来源名时优先。
            group.forEachIndexed { index, candidate ->
                val label = labels[index]?.takeIf { it.isNotBlank() } ?: baselineLabel(candidate)
                if (!label.isNullOrBlank()) out[candidate.key] = Hint(label, distinguishes = false)
            }
            return
        }
        assignFallbacks(group, out)
    }

    /** 无冲突时的基线：压缩包名/定位标签 > 父目录名 > 来源名。 */
    private fun baselineLabel(candidate: Candidate): String? =
        candidate.locationLabel?.takeIf { it.isNotBlank() }
            ?: dirSegmentsOf(candidate.bookUrl).lastOrNull()
            ?: candidate.fallback?.takeIf { it.isNotBlank() }

    private fun assignFallbacks(group: List<Candidate>, out: MutableMap<String, Hint>) {
        // 兜底标签本身重复就没有意义：宁可不显示，也不要给出两个相同的提示。
        val labels = group.map { it.fallback?.takeIf(String::isNotBlank) }
        if (labels.any { it == null }) return
        if (labels.distinct().size != labels.size) return
        group.forEachIndexed { index, candidate ->
            out[candidate.key] = Hint(labels[index]!!, distinguishes = true)
        }
    }

    /**
     * 能区分所有成员的最短目录后缀长度。
     *
     * @return null 表示加到最长仍有两项相同。
     */
    private fun minimalUniqueDepth(dirs: List<List<String>>): Int? {
        val maxDepth = dirs.maxOfOrNull { it.size } ?: return null
        if (maxDepth == 0) return null
        for (depth in 1..maxDepth) {
            val rendered = dirs.map { suffixOf(it, depth).joinToString("/") }
            if (rendered.distinct().size == rendered.size) return depth
        }
        return null
    }

    private fun suffixOf(segments: List<String>, depth: Int): List<String> {
        if (segments.isEmpty()) return emptyList()
        val count = minOf(depth, segments.size)
        return segments.subList(segments.size - count, segments.size)
    }

    private fun dirSegmentsOf(bookUrl: String): List<String> {
        val all = segments(bookUrl)
        if (all.size <= 1) return emptyList()
        // 只折叠存储根，不改进 [segments]：详情页仍要显示完整路径。
        return trimStorageRoot(all.subList(0, all.size - 1))
    }

    /**
     * 去掉存储根前缀。
     *
     * `/storage/emulated/0/三体.txt` 的父目录是 `storage/emulated/0`，最后一段是 `0`；
     * 不折叠的话提示会变成 "0"。SAF 的 `raw:` documentId 也是同样的形状。
     */
    private fun trimStorageRoot(segments: List<String>): List<String> {
        if (segments.isEmpty()) return segments
        val rootLength = when {
            segments.size >= 3 && segments[0].equals("storage", true) &&
                segments[1].equals("emulated", true) -> 3
            segments.size >= 3 && segments[0].equals("mnt", true) &&
                segments[1].equals("media_rw", true) -> 3
            // storage/XXXX-XXXX（外置卡）、mnt/sdcard
            segments.size >= 2 && segments[0].equals("storage", true) -> 2
            segments.size >= 2 && segments[0].equals("mnt", true) -> 2
            segments[0].equals("sdcard", true) -> 1
            else -> 0
        }
        return segments.drop(rootLength).filter { it.isNotBlank() }
    }

    /**
     * SAF documentId → 可读路径段。
     *
     * `primary:Books/科幻/x.txt` → `[Books, 科幻, x.txt]`。不含 `/` 的 documentId
     * 视为不透明（如下载 provider 的 `msf:100`、或存储根目录下的单个文件），返回空列表，
     * 而不是把一串内部编号当目录名展示。
     */
    fun documentSegments(documentId: String): List<String> {
        if (documentId.isBlank()) return emptyList()
        val raw = documentId.substringAfter(':', documentId)
        if (!raw.contains('/')) return emptyList()
        return splitSegments(raw)
    }

    /** 完整可读路径（含文件名）。 */
    fun displayPath(bookUrl: String): String = segments(bookUrl).joinToString("/")

    private fun isContentUri(value: String): Boolean =
        value.startsWith("content://", ignoreCase = true)

    /**
     * `file://` 只做前缀剥离，不经过 [android.net.Uri]：
     * 纯 JVM 单测（以及不依赖 Android 的调用方）必须能解析本地路径。
     */
    private fun filePath(value: String): String =
        if (value.startsWith("file://", ignoreCase = true)) value.substring(7) else value

    private fun documentId(uri: Uri): String? = runCatching {
        DocumentsContract.getDocumentId(uri)
    }.recoverCatching {
        DocumentsContract.getTreeDocumentId(uri)
    }.getOrNull()?.takeIf { it.isNotBlank() }

    private fun splitSegments(raw: String): List<String> =
        raw.replace('\\', '/')
            .split('/')
            .filter { it.isNotBlank() && it != "." && it != ".." }
}

/**
 * 从书籍字段构造消歧候选；非本地书、WebDAV 书返回 null（它们没有可读的本地目录）。
 */
fun localLocationCandidate(
    title: String,
    author: String,
    bookUrl: String,
    origin: String,
    isLocal: Boolean,
): BookLocation.Candidate? {
    if (!isLocal || origin.startsWith(BookType.webDavTag)) return null
    return BookLocation.Candidate(
        key = bookUrl,
        title = title,
        author = author,
        bookUrl = bookUrl,
        // 压缩包解压出的书路径完全相同，只有压缩包名能区分，优先于目录。
        locationLabel = origin
            .removePrefix("${BookType.localTag}::")
            .takeIf { it != origin && it.isNotBlank() },
    )
}

/**
 * 本地书籍的位置提示（[Book] 版本）。
 *
 * 只处理本地书：WebDAV 的 bookUrl 是远端 URL，拼出来的"目录"对用户没有意义；
 * 在线书源没有本地路径。
 */
fun List<Book>.localLocationHints(
    mode: BookLocation.LocationHintMode = BookLocation.LocationHintMode.ConflictOnly,
): Map<String, String> {
    if (mode == BookLocation.LocationHintMode.Off || isEmpty()) return emptyMap()
    val candidates = mapNotNull { book ->
        localLocationCandidate(
            title = book.name,
            author = book.author,
            bookUrl = book.bookUrl,
            origin = book.origin,
            isLocal = book.isLocal,
        )
    }
    if (candidates.isEmpty()) return emptyMap()
    return BookLocation.hints(candidates, mode)
}
