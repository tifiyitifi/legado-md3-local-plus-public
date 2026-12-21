package io.legado.app.localplus.localshelf.domain

import java.util.UUID

/** 本地书库的展示视图。 */
enum class LocalShelfMode {
    BOOKS,
    DIRS,
    PATH,
}

enum class LocalShelfSort {
    NAME,
    SIZE,
    MODIFIED,
}

/** 索引条目的类型；[SOURCE] 只用于路径视图根层的源 tile，不落库。 */
enum class LocalEntryKind {
    DIR,
    BOOK,
    ARCHIVE,
    MANGA_DIR,
    SOURCE,
}

enum class LocalSourceKind {
    TREE_URI,
    FILE_PATH,
}

enum class LocalScanStatus {
    IDLE,
    SCANNING,
    DONE,
    ERROR,
}

/**
 * 用户保存的本地路径。
 *
 * [scanRecursive] 只控制后台索引范围；路径视图懒加载子目录时仍可只列一层。
 */
data class LocalShelfSource(
    val id: String = UUID.randomUUID().toString(),
    val displayName: String = "",
    val location: String = "",
    val kind: LocalSourceKind = LocalSourceKind.TREE_URI,
    val scanRecursive: Boolean = true,
    val enabled: Boolean = true,
    val addedAt: Long = System.currentTimeMillis(),
    val lastScanAt: Long? = null,
    val lastScanStatus: LocalScanStatus = LocalScanStatus.IDLE,
    val lastError: String? = null,
    /** 上一次完整扫描的目录数；用于进度分母与 ETA。 */
    val lastDirCount: Int? = null,
    /**
     * 源根上一次成功列出为空、但索引仍有子项。
     *
     * 第一次空结果只记为可疑；下一次仍为空且权限有效时才把旧索引标为失效，
     * 避免 SAF provider 抖动清空整层索引。目录行把同样信息记在 `scanState`。
     */
    val emptyRootScanSuspect: Boolean = false,
)

/** `local_entries.scanState` 在目录行上的取值（文件行固定为 [DONE]）。 */
object LocalShelfDirScanState {
    const val NOT_SCAN = "notScan"
    const val DONE = "done"
    const val EMPTY_SUSPECT = "emptySuspect"
}

/** 一个本地源在 UI 上的只读快照。 */
data class LocalShelfSourceUi(
    val id: String,
    val displayName: String,
    val location: String,
    val kind: LocalSourceKind,
    val scanRecursive: Boolean,
    val enabled: Boolean,
    val lastScanAt: Long?,
    val status: LocalScanStatus,
    val error: String?,
    val bookCount: Int = 0,
    val dirCount: Int = 0,
)

/** 打开过的书籍信息；未打开过的条目为 null。 */
data class LocalShelfBookInfo(
    val bookUrl: String,
    val name: String,
    val author: String,
    val coverUrl: String?,
    val progressText: String?,
    val progressFraction: Float,
    /** 已物化但从未真正读过：此时不应渲染空进度条。 */
    val isUnread: Boolean = false,
)

/**
 * 是否已经有真实阅读进度。
 *
 * 不能用 [io.legado.app.data.entities.Book.durChapterTime]：它的默认值是当前时间，
 * 新导入的书也会带着一个非零时间。章节索引和正文位置在用户真正翻页前保持 0。
 */
internal fun hasLocalShelfReadingProgress(
    durChapterIndex: Int,
    durChapterPos: Int,
): Boolean = durChapterIndex > 0 || durChapterPos > 0

/** 本地书库的一行：书籍、文件夹或路径视图根层的源。 */
data class LocalShelfItem(
    val key: String,
    val sourceId: String?,
    val sourceName: String,
    val path: String,
    val name: String,
    val displayName: String,
    val kind: LocalEntryKind,
    val format: String?,
    val size: Long,
    val modifiedAt: Long,
    val isPresent: Boolean,
    val bookCount: Int,
    val dirCount: Int,
    /** 源的展示根目录；与 [path] 拼起来给用户看，不暴露 content:// URI。 */
    val sourceRoot: String = "",
    /** 目录行的汇总字节数；文件行用 [size]。 */
    val totalBytes: Long = 0,
    val book: LocalShelfBookInfo? = null,
    /**
     * 同名条目之间的区分路径；null 表示当前列表里没有同名冲突。
     *
     * 由 ViewModel 在装配列表后统一计算（[io.legado.app.help.book.BookLocation]），
     * 数据层不参与，也不落库。
     */
    val pathHint: String? = null,
)

data class LocalShelfPage(
    val items: List<LocalShelfItem>,
    val total: Int,
)

data class LocalShelfScanState(
    val sourceId: String? = null,
    val sourceName: String = "",
    val currentPath: String = "",
    val scannedDirs: Int = 0,
    val foundBooks: Int = 0,
    val running: Boolean = false,
    val paused: Boolean = false,
    val error: String? = null,
    /** 本轮已经发现、需要扫描的目录数（含已完成的）。 */
    val discoveredDirs: Int = 0,
    /** 预计目录总数：上一次完整扫描的目录数与本轮发现值取大。 */
    val totalEstimate: Int = 0,
    /** 本轮开始时间，用于 ETA；0 表示未知。 */
    val startedAt: Long = 0,
    /** 每写一批目录递增；ViewModel 用它触发去抖后的刷新，不必逐条通知 UI。 */
    val version: Long = 0,
)

/** 设置与源定义一起持久化，保证一次原子写入。 */
data class LocalShelfSettings(
    val sources: List<LocalShelfSource> = emptyList(),
    val mode: LocalShelfMode = LocalShelfMode.BOOKS,
    val includeSubdirs: Boolean = false,
    val showFolders: Boolean = true,
    val sort: LocalShelfSort = LocalShelfSort.NAME,
    val sortDescending: Boolean = false,
    /** 是否在视图中显示已失效（`isPresent = 0`）的条目。 */
    val includeMissing: Boolean = false,
    /** 上次路径视图停留的源与目录；仅用于恢复现场，不参与索引。 */
    val lastSourceId: String? = null,
    val lastPath: String = "",
)
