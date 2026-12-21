package io.legado.app.localplus.localshelf.data

import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.net.toUri
import io.legado.app.localplus.localshelf.domain.LocalShelfPath
import io.legado.app.localplus.localshelf.domain.LocalShelfSource
import io.legado.app.localplus.localshelf.domain.LocalSourceKind
import io.legado.app.utils.FileDoc
import io.legado.app.utils.list
import io.legado.app.utils.treeChildren
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import splitties.init.appCtx
import java.io.File

/**
 * 本地书库的 FileDoc 解析。
 *
 * SAF tree 下的子项用现有的 `FileDoc.list()`（内部走 treeChildren 的 ContentResolver 查询），
 * 只有 provider 不支持时才退回 DocumentFile.listFiles()。
 */
object LocalShelfSaf {

    /**
     * 给用户看的源根目录。`TREE_URI` 的 `content://...` 对读者没有意义，
     * 这里转成 `内部存储/Books` 这类可读形式；解析不了就退回源的显示名。
     */
    fun readableRoot(
        location: String,
        kind: LocalSourceKind,
        fallbackName: String = "",
    ): String = when (kind) {
        LocalSourceKind.FILE_PATH -> location.trimEnd('/', '\\')
        LocalSourceKind.TREE_URI -> runCatching {
            val docId = DocumentsContract.getTreeDocumentId(location.toUri())
            displayDocId(docId).ifBlank { fallbackName.ifBlank { location } }
        }.getOrDefault(fallbackName.ifBlank { location })
    }

    fun readableRoot(source: LocalShelfSource): String =
        readableRoot(source.location, source.kind, source.displayName)

    /**
     * 源根 + 源相对路径，给范围预览用。
     *
     * 例如 `内部存储/Books` + `novels/a` → `内部存储/Books/novels/a`；路径为空时只返回源根。
     */
    fun readablePath(root: String, relativePath: String): String {
        val rootPart = root.trim().trimEnd('/', '\\')
        val relative = LocalShelfPath.normalize(relativePath)
        return when {
            rootPart.isEmpty() -> relative
            relative.isEmpty() -> rootPart
            else -> "$rootPart/$relative"
        }
    }

    /** `primary:Books/Novels` → `Books/Novels`。无 provider 前缀时原样返回。 */
    internal fun displayDocId(docId: String): String {
        val raw = docId.substringAfter(':', docId)
        return raw.trim('/').replace(':', '/')
    }

    fun normalizeTreeUri(uri: Uri): Uri {
        if (uri.scheme != "content") return uri
        return runCatching {
            DocumentsContract.buildTreeDocumentUri(
                uri.authority,
                DocumentsContract.getTreeDocumentId(uri),
            )
        }.recoverCatching {
            DocumentsContract.buildTreeDocumentUri(
                uri.authority,
                DocumentsContract.getDocumentId(uri),
            )
        }.getOrDefault(uri)
    }

    fun root(source: LocalShelfSource): FileDoc? = runCatching {
        when (source.kind) {
            LocalSourceKind.TREE_URI -> FileDoc.fromUri(Uri.parse(source.location), true)
            LocalSourceKind.FILE_PATH -> {
                val file = File(source.location)
                if (file.isDirectory) FileDoc.fromFile(file) else null
            }
        }
    }.getOrNull()

    fun resolve(source: LocalShelfSource, relativePath: String): FileDoc? {
        val root = root(source) ?: return null
        val segments = LocalShelfPath.segments(relativePath)
        if (segments.isEmpty()) return root
        var current: FileDoc = root
        for (segment in segments) {
            val children = list(current) ?: return null
            current = children.firstOrNull { it.name == segment } ?: return null
        }
        return current
    }

    /**
     * 列出目录直接子项；失败返回 null（调用方必须把它当作失败，而不是空目录）。
     */
    fun list(dir: FileDoc): List<FileDoc>? {
        if (!dir.isDir) return null
        val direct = runCatching { dir.list() }.getOrNull()
        if (direct != null) return direct
        return runCatching {
            dir.asDocumentFile()?.listFiles()?.map { FileDoc.fromDocumentFile(it) }
        }.getOrNull()
    }

    /**
     * 扫描器专用列目录。SAF 查询返回 null cursor 时 [FileDoc.list] 会静默给出空列表，
     * 这样“读取失败”和“真的是空目录”就无法区分，曾导致整源索引被标成失效。
     * 这里要求 provider 必须返回 cursor，失败一律返回 null。
     */
    fun listStrict(dir: FileDoc): List<FileDoc>? {
        if (!dir.isDir) return null
        if (dir.isContentScheme) {
            val documentId = runCatching { DocumentsContract.getDocumentId(dir.uri) }.getOrNull()
            if (documentId != null) {
                val direct = runCatching {
                    treeChildren(appCtx, dir.uri, documentId, requireCursor = true)
                }.getOrNull()
                if (direct != null) return direct
            }
            return runCatching {
                dir.asDocumentFile()?.listFiles()?.map { FileDoc.fromDocumentFile(it) }
            }.getOrNull()
        }
        return runCatching { dir.list() }.getOrNull()
    }

    /** 彻底删除单个文件；目录删除需要递归，不在这里提供。 */
    fun deleteFile(doc: FileDoc): Boolean = runCatching {
        if (doc.isContentScheme) {
            doc.asDocumentFile()?.delete() == true
        } else {
            doc.asFile()?.delete() == true
        }
    }.getOrDefault(false)

    /** 持久化读取授权是否仍然覆盖该源；仅用于给出更准确的错误信息。 */
    fun hasPersistedReadPermission(source: LocalShelfSource): Boolean {
        return when (source.kind) {
            LocalSourceKind.TREE_URI -> {
                val location = Uri.parse(source.location)
                appCtx.contentResolver.persistedUriPermissions.any { permission ->
                    permission.isReadPermission && permission.uri == location
                }
            }
            LocalSourceKind.FILE_PATH -> runCatching {
                File(source.location).canRead()
            }.getOrDefault(false)
        }
    }

    /**
     * 求 [target] 在 [source] 内的源相对路径；不在源内或无法解析时返回 null。
     *
     * 先按 document id 前缀推算（外部存储/下载等 provider 的 id 就是路径），
     * 再用 [resolve] 复核；不满足该形状的 provider 退回有界遍历。
     * 只支持 SAF tree 源：纯文件路径源拿不到 content URI 与本地路径的对应关系。
     */
    suspend fun relativePathOf(source: LocalShelfSource, target: Uri): String? {
        if (source.kind != LocalSourceKind.TREE_URI) return null
        val root = root(source) ?: return null
        val rootId = documentId(root.uri) ?: return null
        val targetId = documentId(target) ?: return null

        LocalShelfPath.fromDocumentId(rootId, targetId)?.let { candidate ->
            val resolved = resolve(source, candidate)
            if (resolved != null && documentId(resolved.uri) == targetId) {
                return candidate
            }
        }

        val queue = ArrayDeque<Pair<FileDoc, String>>()
        queue.addLast(root to "")
        var visited = 0
        while (queue.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val (dir, relative) = queue.removeFirst()
            if (visited++ >= MAX_TRAVERSE_DIRS) return null
            val children = list(dir) ?: continue
            for (child in children) {
                val childPath = LocalShelfPath.join(relative, child.name)
                if (documentId(child.uri) == targetId) return childPath
                if (child.isDir && isTraversableDir(child.name)) {
                    queue.addLast(child to childPath)
                }
            }
        }
        return null
    }

    private fun documentId(uri: Uri): String? {
        if (uri.scheme != "content") return null
        return runCatching { DocumentsContract.getDocumentId(uri) }
            .recoverCatching { DocumentsContract.getTreeDocumentId(uri) }
            .getOrNull()
    }

    private fun isTraversableDir(name: String): Boolean =
        name.isNotBlank() && !name.startsWith(".") && name != "Android"

    /** 遍历上限：只用于用户主动触发的单文件重定位，超过就放弃而不是卡住。 */
    private const val MAX_TRAVERSE_DIRS = 2000
}
