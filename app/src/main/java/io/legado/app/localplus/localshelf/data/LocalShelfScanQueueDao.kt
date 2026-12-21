package io.legado.app.localplus.localshelf.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
abstract class LocalShelfScanQueueDao {

    /**
     * 新发现的目录入队。冲突时保留已有行：恢复扫描时不能把本次已完成（done）的子目录
     * 重新降级为 pending，否则会重复扫描整棵子树。
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun enqueueAll(entries: List<LocalShelfScanQueueEntry>)

    @Query(
        """
        SELECT * FROM local_scan_queue
        WHERE sourceId = :sourceId AND status IN ('pending', 'scanning')
        ORDER BY depth ASC, path ASC
        """
    )
    abstract suspend fun loadResumable(sourceId: String): List<LocalShelfScanQueueEntry>

    @Query("SELECT * FROM local_scan_queue WHERE sourceId = :sourceId ORDER BY depth ASC, path ASC")
    abstract suspend fun listAll(sourceId: String): List<LocalShelfScanQueueEntry>

    @Query(
        """
        UPDATE local_scan_queue SET status = :status, updatedAt = :at
        WHERE sourceId = :sourceId AND path = :path
        """
    )
    abstract suspend fun updateStatus(sourceId: String, path: String, status: String, at: Long): Int

    @Query("DELETE FROM local_scan_queue WHERE sourceId = :sourceId")
    abstract suspend fun clearSource(sourceId: String): Int
}
