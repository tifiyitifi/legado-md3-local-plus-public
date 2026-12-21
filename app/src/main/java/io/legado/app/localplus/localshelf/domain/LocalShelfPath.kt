package io.legado.app.localplus.localshelf.domain

/**
 * 本地书库的路径工具。
 *
 * 索引里的路径是「源相对路径」：无前导 `/`，段之间用 `/`，源根是空串。
 * 这样换设备/换根目录时只需替换源的 location，索引与阅读进度都还在。
 */
object LocalShelfPath {

    fun normalize(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val segments = raw
            .replace('\\', '/')
            .split('/')
            .filter { it.isNotBlank() && it != "." && it != ".." }
        return segments.joinToString("/")
    }

    fun join(parent: String, name: String): String {
        val p = normalize(parent)
        val n = normalize(name)
        return when {
            p.isEmpty() -> n
            n.isEmpty() -> p
            else -> "$p/$n"
        }
    }

    fun parent(path: String): String? {
        val normalized = normalize(path)
        if (normalized.isEmpty()) return null
        val index = normalized.lastIndexOf('/')
        return if (index <= 0) "" else normalized.substring(0, index)
    }

    /** 目录行的 `parentPath`：源根的直接子项为 null。 */
    fun parentPath(path: String): String? = parent(path)?.takeIf { it.isNotEmpty() }

    fun name(path: String): String {
        val normalized = normalize(path)
        return normalized.substringAfterLast('/')
    }

    fun depth(path: String): Int {
        val normalized = normalize(path)
        return if (normalized.isEmpty()) 0 else normalized.count { it == '/' } + 1
    }

    fun segments(path: String): List<String> {
        val normalized = normalize(path)
        return if (normalized.isEmpty()) emptyList() else normalized.split('/')
    }

    fun isUnder(path: String, prefix: String): Boolean {
        val p = normalize(path)
        val root = normalize(prefix)
        if (root.isEmpty()) return p.isNotEmpty()
        return p == root || p.startsWith("$root/")
    }

    /**
     * SQL LIKE 的子树前缀。调用方必须再拼 `ESCAPE '\'`。
     */
    fun likePrefix(path: String): String {
        val normalized = normalize(path)
        if (normalized.isEmpty()) return ""
        return normalized
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")
    }

    /**
     * 从 SAF document id 推算源相对路径。
     *
     * 多数 provider（外部存储、下载）的 document id 就是 `treeDocId` 加子路径，
     * 因此可以直接裁掉前缀；不满足这个形状时返回 null，由调用方退回遍历源目录。
     */
    fun fromDocumentId(treeDocumentId: String, documentId: String): String? {
        if (treeDocumentId.isBlank()) return null
        if (documentId == treeDocumentId) return ""
        val prefix = treeDocumentId.trimEnd('/') + "/"
        if (!documentId.startsWith(prefix)) return null
        val relative = documentId.removePrefix(prefix)
        if (relative.isBlank()) return ""
        return normalize(relative)
    }
}
