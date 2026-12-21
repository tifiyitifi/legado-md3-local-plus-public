package io.legado.app.localplus.localshelf.data

import io.legado.app.localplus.localshelf.domain.LocalShelfPath
import java.util.concurrent.ConcurrentHashMap

/**
 * 扫描写回与删除/移除之间的窄协调。
 *
 * 删除文件、从本地书库移除条目或清空 bookUrl 时，扫描可能已经列出了目录、甚至已经算好
 * 了 diff，只是还没提交事务。没有协调时旧计划会把刚删掉的行 upsert 回来。这里不把扫描
 * 锁扩大到删除流程（扫描可能持续几分钟），而是记录“某个路径在什么时刻被删过”：
 *
 * - 扫描在开始前记录 [now]；
 * - `applyPlan` 只写回“扫描开始后才被删过”的路径，更早的删除已经反映在本次 listing 里；
 * - 删除完成后保留标记，后续新扫描的 `scanStartedAt` 更晚，不会永久阻止重新扫描加入。
 *
 * 时间使用进程内单调时钟（默认 [System.nanoTime]），避免系统时间被调整后误判。
 */
class LocalShelfIndexInvalidation(
    private val clock: () -> Long = { System.nanoTime() },
) {

    private data class Key(val sourceId: String, val path: String)

    private val markers = ConcurrentHashMap<Key, Long>()

    fun now(): Long = clock()

    /** 标记一条路径（文件或目录本身）失效。 */
    fun invalidate(sourceId: String, path: String): Long {
        val at = clock()
        markers[Key(sourceId, LocalShelfPath.normalize(path))] = at
        return at
    }

    /** 标记前缀及其整棵子树失效；目录删除/整源清理使用。 */
    fun invalidateSubtree(sourceId: String, pathPrefix: String): Long =
        invalidate(sourceId, pathPrefix)

    /** 丢弃某个源的全部标记；源从本地书库移除后调用。 */
    fun clearSource(sourceId: String) {
        markers.keys.removeAll { it.sourceId == sourceId }
    }

    /**
     * [path] 是否在本次扫描开始后被删除过。
     *
     * 子树标记按祖先匹配：删除 `novels` 后，`novels/a.epub` 也算失效；源根空串可阻止
     * 整个源在旧扫描里复活。
     */
    fun isInvalidated(sourceId: String, path: String, scanStartedAt: Long): Boolean {
        var current = LocalShelfPath.normalize(path)
        while (true) {
            val at = markers[Key(sourceId, current)] ?: 0L
            if (at > scanStartedAt) return true
            if (current.isEmpty()) return false
            current = LocalShelfPath.parent(current) ?: return false
        }
    }
}
