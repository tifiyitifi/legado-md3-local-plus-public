package io.legado.app.localplus.localshelf.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 本地书库索引行。
 *
 * 身份是 `(sourceId, path)`，其中 [path] 是源相对路径（无前导 `/`，源根为 `""`）。
 * 换设备/换根目录只改源的 location，不重写索引行。
 */
@Entity(
    tableName = "local_entries",
    indices = [
        Index(value = ["sourceId", "path"], unique = true),
        Index(value = ["sourceId", "parentPath", "kind", "sortKey"]),
        Index(value = ["sourceId", "kind", "isPresent", "sortKey"]),
        Index(value = ["sourceId", "isPresent", "path"]),
        Index(value = ["bookUrl"]),
    ],
)
data class LocalShelfEntry(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val sourceId: String,
    val path: String,
    val parentPath: String?,
    val depth: Int,
    val name: String,
    val sortKey: String,
    /** [io.legado.app.localplus.localshelf.domain.LocalEntryKind] 的 name。 */
    val kind: String,
    val format: String? = null,
    val size: Long = 0,
    val modifiedAt: Long = 0,
    val isPresent: Boolean = true,
    val lastSeenAt: Long = 0,
    val hidden: Boolean = false,
    /** 打开后物化的 Book 主键；未打开为 null。 */
    val bookUrl: String? = null,
    /** 目录扫描状态：notScan / scanning / done / error；文件为 done。 */
    val scanState: String = "notScan",
    @ColumnInfo(name = "lastScanAt")
    val lastScanAt: Long? = null,
    val directBookCount: Int = 0,
    val directDirCount: Int = 0,
    val directItemCount: Int = 0,
    val totalBookCount: Int = 0,
    val totalDirCount: Int = 0,
    val totalItemCount: Int = 0,
    val totalBytes: Long = 0,
)
