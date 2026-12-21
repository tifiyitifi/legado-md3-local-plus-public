package io.legado.app.localplus.localshelf.data

import io.legado.app.localplus.localshelf.domain.LocalShelfPath

/**
 * 目录聚合的共享写回。
 *
 * 扫描器自底向上写聚合、文件重定位后修正新旧父目录，都要用同一套口径：
 * 只统计 `isPresent = 1` 的直接子项，再加子目录自己的子树累计。
 */
class LocalShelfAggregates(private val dao: LocalShelfEntryDao) {

    /** 重新汇总 [path] 自己。 */
    suspend fun refresh(sourceId: String, path: String) {
        // 源根本身没有行；源 tile 的计数由 source repository 按需查。
        if (path.isEmpty()) return
        val aggregate = dao.aggregateChildren(sourceId, path)
        dao.updateAggregates(
            sourceId = sourceId,
            path = path,
            directBookCount = aggregate.bookCount.toInt(),
            directDirCount = aggregate.dirCount.toInt(),
            directItemCount = aggregate.itemCount.toInt(),
            totalBookCount = aggregate.totalBookCount.toInt(),
            totalDirCount = aggregate.totalDirCount.toInt(),
            totalItemCount = aggregate.totalItemCount.toInt(),
            totalBytes = aggregate.totalBytes,
        )
    }

    /** 从 [path] 的父目录一路汇总到源根，用于懒加载一层之后。 */
    suspend fun refreshAncestors(sourceId: String, path: String) {
        var parent = LocalShelfPath.parent(path)
        while (!parent.isNullOrEmpty()) {
            refresh(sourceId, parent)
            parent = LocalShelfPath.parent(parent)
        }
    }

    /** 从 [dirPath] 自己一路汇总到源根，用于条目换位置之后。 */
    suspend fun refreshLineage(sourceId: String, dirPath: String) {
        var current: String? = dirPath
        while (!current.isNullOrEmpty()) {
            refresh(sourceId, current)
            current = LocalShelfPath.parent(current)
        }
    }
}
