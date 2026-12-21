package io.legado.app.localplus.localshelf.data

import androidx.room.Entity
import androidx.room.Index
import io.legado.app.localplus.localshelf.domain.LocalShelfScanQueueStatus

/**
 * 持久化扫描队列：每个源相对目录一行。
 *
 * 身份是 `(sourceId, path)`；`path` 为 `""` 时代表源根。队列只是断点续扫的提示，
 * 索引库本身仍是可重建缓存，结构变化允许破坏性迁移。
 */
@Entity(
    tableName = "local_scan_queue",
    primaryKeys = ["sourceId", "path"],
    indices = [Index(value = ["sourceId", "status"])],
)
data class LocalShelfScanQueueEntry(
    val sourceId: String,
    val path: String,
    val depth: Int,
    val status: String = LocalShelfScanQueueStatus.PENDING,
    val updatedAt: Long = 0,
)
