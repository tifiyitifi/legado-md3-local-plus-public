package io.legado.app.localplus.localshelf.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.sqlite.db.SupportSQLiteQuery

/**
 * `NOT IN (:emptyList)` 在 SQLite 里会得到 NULL（整条 WHERE 恒假），因此没有排除项时
 * 传这个哨兵值；任何真实 bookUrl 都不会包含 NUL。
 */
internal const val NO_EXCLUDED_BOOK_URL = "\u0000"

data class LocalShelfAggregate(
    val itemCount: Long = 0,
    val bookCount: Long = 0,
    val dirCount: Long = 0,
    val totalBookCount: Long = 0,
    val totalDirCount: Long = 0,
    val totalItemCount: Long = 0,
    val totalBytes: Long = 0,
)

@Dao
abstract class LocalShelfEntryDao {

    @RawQuery
    abstract suspend fun queryEntries(query: SupportSQLiteQuery): List<LocalShelfEntry>

    @RawQuery
    abstract suspend fun queryCount(query: SupportSQLiteQuery): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertAll(entries: List<LocalShelfEntry>)

    @Query("SELECT * FROM local_entries WHERE sourceId = :sourceId AND parentPath = :parentPath ORDER BY path")
    abstract suspend fun listChildren(sourceId: String, parentPath: String): List<LocalShelfEntry>

    @Query("SELECT * FROM local_entries WHERE sourceId = :sourceId AND (parentPath IS NULL OR parentPath = '') ORDER BY path")
    abstract suspend fun listRootChildren(sourceId: String): List<LocalShelfEntry>

    @Query("SELECT * FROM local_entries WHERE sourceId = :sourceId AND parentPath = :parentPath AND isPresent = 1 ORDER BY path")
    abstract suspend fun listPresentChildren(sourceId: String, parentPath: String): List<LocalShelfEntry>

    @Query("SELECT * FROM local_entries WHERE sourceId = :sourceId AND (parentPath IS NULL OR parentPath = '') AND isPresent = 1 ORDER BY path")
    abstract suspend fun listPresentRootChildren(sourceId: String): List<LocalShelfEntry>

    @Query("SELECT * FROM local_entries WHERE sourceId = :sourceId AND path = :path LIMIT 1")
    abstract suspend fun findByPath(sourceId: String, path: String): LocalShelfEntry?

    @Query("SELECT * FROM local_entries WHERE bookUrl = :bookUrl")
    abstract suspend fun findByBookUrl(bookUrl: String): List<LocalShelfEntry>

    @Query("SELECT * FROM local_entries WHERE sourceId = :sourceId ORDER BY path")
    abstract suspend fun listAll(sourceId: String): List<LocalShelfEntry>

    /**
     * 随机漫游候选：只取启用源里仍存在、非 PDF 的文本书。
     *
     * 多本压缩包（ARCHIVE）和漫画目录（MANGA_DIR）不参与文本阅读器随机；[excludeBookUrl]
     * 用于排除当前正在读的书，[excludedBookUrls] 用于本地+书架并集去重（已上架的本地书
     * 不再从本地池重复抽取）。未物化的行 [LocalShelfEntry.bookUrl] 为空，不会被误排。
     * 调用方无排除项时传 [NO_EXCLUDED_BOOK_URL]，避免空 `NOT IN` 让查询恒假。
     * 传入 [directorySourceId] / [directoryPath] 时只取该源目录；[directoryRecursive] 为 true
     * 时包含子目录，否则只取直接文件。
     */
    @Query(
        """
        SELECT * FROM local_entries
        WHERE hidden = 0
          AND isPresent = 1
          AND kind = 'BOOK'
          AND (format IS NULL OR format != 'PDF')
          AND sourceId IN (:sourceIds)
          AND (:excludeBookUrl IS NULL OR :excludeBookUrl = '' OR bookUrl IS NULL OR bookUrl != :excludeBookUrl)
          AND (bookUrl IS NULL OR bookUrl NOT IN (:excludedBookUrls))
          AND (
            :directorySourceId IS NULL OR (
              sourceId = :directorySourceId
              AND (
                :directoryPath IS NULL
                OR (:directoryRecursive = 1 AND path LIKE :directoryPrefix ESCAPE '\')
                OR (:directoryRecursive = 0 AND COALESCE(parentPath, '') = :directoryPath)
              )
            )
          )
        ORDER BY RANDOM()
        LIMIT :limit
        """
    )
    abstract suspend fun randomBookCandidates(
        sourceIds: List<String>,
        excludeBookUrl: String?,
        excludedBookUrls: List<String>,
        directorySourceId: String?,
        directoryPath: String?,
        directoryRecursive: Boolean,
        directoryPrefix: String?,
        limit: Int,
    ): List<LocalShelfEntry>

    /** [randomBookCandidates] 的计数版本，用于本地+书架按池大小加权。 */
    @Query(
        """
        SELECT COUNT(*) FROM local_entries
        WHERE hidden = 0
          AND isPresent = 1
          AND kind = 'BOOK'
          AND (format IS NULL OR format != 'PDF')
          AND sourceId IN (:sourceIds)
          AND (:excludeBookUrl IS NULL OR :excludeBookUrl = '' OR bookUrl IS NULL OR bookUrl != :excludeBookUrl)
          AND (bookUrl IS NULL OR bookUrl NOT IN (:excludedBookUrls))
          AND (
            :directorySourceId IS NULL OR (
              sourceId = :directorySourceId
              AND (
                :directoryPath IS NULL
                OR (:directoryRecursive = 1 AND path LIKE :directoryPrefix ESCAPE '\')
                OR (:directoryRecursive = 0 AND COALESCE(parentPath, '') = :directoryPath)
              )
            )
          )
        """
    )
    abstract suspend fun countRandomBookCandidates(
        sourceIds: List<String>,
        excludeBookUrl: String?,
        excludedBookUrls: List<String>,
        directorySourceId: String?,
        directoryPath: String?,
        directoryRecursive: Boolean,
        directoryPrefix: String?,
    ): Int

    /**
     * 大排除集合的确定性扫描页。
     *
     * 排除集合超过 SQL 绑定预算时不能把整个 `NOT IN` 塞进查询；改为按 `id` 分页读取
     * 轻量候选行，在 Kotlin 侧过滤并按蓄水池抽样。过滤条件与 [randomBookCandidates]
     * 一致，只是不再把 exclusion 参数带进 SQL。
     */
    @Query(
        """
        SELECT * FROM local_entries
        WHERE hidden = 0
          AND isPresent = 1
          AND kind = 'BOOK'
          AND (format IS NULL OR format != 'PDF')
          AND sourceId IN (:sourceIds)
          AND (:excludeBookUrl IS NULL OR :excludeBookUrl = '' OR bookUrl IS NULL OR bookUrl != :excludeBookUrl)
          AND (
            :directorySourceId IS NULL OR (
              sourceId = :directorySourceId
              AND (
                :directoryPath IS NULL
                OR (:directoryRecursive = 1 AND path LIKE :directoryPrefix ESCAPE '\')
                OR (:directoryRecursive = 0 AND COALESCE(parentPath, '') = :directoryPath)
              )
            )
          )
        ORDER BY id
        LIMIT :limit OFFSET :offset
        """
    )
    abstract suspend fun randomBookCandidatePage(
        sourceIds: List<String>,
        excludeBookUrl: String?,
        directorySourceId: String?,
        directoryPath: String?,
        directoryRecursive: Boolean,
        directoryPrefix: String?,
        limit: Int,
        offset: Int,
    ): List<LocalShelfEntry>

    /**
     * 统计 [bookUrls] 命中的候选行，用于从总数里扣掉“已上架”的本地索引行。
     *
     * 过滤条件必须与 [countRandomBookCandidates] 一致；按 500 条分块调用，避免超过
     * SQLite 的绑定参数上限。
     */
    @Query(
        """
        SELECT COUNT(*) FROM local_entries
        WHERE hidden = 0
          AND isPresent = 1
          AND kind = 'BOOK'
          AND (format IS NULL OR format != 'PDF')
          AND sourceId IN (:sourceIds)
          AND (:excludeBookUrl IS NULL OR :excludeBookUrl = '' OR bookUrl IS NULL OR bookUrl != :excludeBookUrl)
          AND bookUrl IN (:bookUrls)
          AND (
            :directorySourceId IS NULL OR (
              sourceId = :directorySourceId
              AND (
                :directoryPath IS NULL
                OR (:directoryRecursive = 1 AND path LIKE :directoryPrefix ESCAPE '\')
                OR (:directoryRecursive = 0 AND COALESCE(parentPath, '') = :directoryPath)
              )
            )
          )
        """
    )
    abstract suspend fun countRandomBookCandidatesByBookUrls(
        sourceIds: List<String>,
        excludeBookUrl: String?,
        bookUrls: List<String>,
        directorySourceId: String?,
        directoryPath: String?,
        directoryRecursive: Boolean,
        directoryPrefix: String?,
    ): Int

    @Query("UPDATE local_entries SET isPresent = 0 WHERE sourceId = :sourceId AND path IN (:paths)")
    abstract suspend fun markAbsent(sourceId: String, paths: List<String>)

    @Query("UPDATE local_entries SET isPresent = 0 WHERE sourceId = :sourceId AND path LIKE :pattern ESCAPE '\\'")
    abstract suspend fun markSubtreeAbsent(sourceId: String, pattern: String)

    @Query("UPDATE local_entries SET isPresent = 1, lastSeenAt = :seenAt WHERE sourceId = :sourceId AND path = :path")
    abstract suspend fun markPresent(sourceId: String, path: String, seenAt: Long)

    @Query("UPDATE local_entries SET bookUrl = :bookUrl WHERE sourceId = :sourceId AND path = :path")
    abstract suspend fun updateBookUrl(sourceId: String, path: String, bookUrl: String?)

    @Query("UPDATE local_entries SET kind = :kind WHERE sourceId = :sourceId AND path = :path")
    abstract suspend fun updateKind(sourceId: String, path: String, kind: String)

    @Query("UPDATE local_entries SET hidden = :hidden WHERE sourceId = :sourceId AND path = :path")
    abstract suspend fun updateHidden(sourceId: String, path: String, hidden: Boolean)

    @Query("UPDATE local_entries SET scanState = :state, lastScanAt = :at WHERE sourceId = :sourceId AND path = :path")
    abstract suspend fun updateDirScanState(sourceId: String, path: String, state: String, at: Long)

    @Query(
        """
        UPDATE local_entries SET
            directBookCount = :directBookCount,
            directDirCount = :directDirCount,
            directItemCount = :directItemCount,
            totalBookCount = :totalBookCount,
            totalDirCount = :totalDirCount,
            totalItemCount = :totalItemCount,
            totalBytes = :totalBytes
        WHERE sourceId = :sourceId AND path = :path
        """
    )
    abstract suspend fun updateAggregates(
        sourceId: String,
        path: String,
        directBookCount: Int,
        directDirCount: Int,
        directItemCount: Int,
        totalBookCount: Int,
        totalDirCount: Int,
        totalItemCount: Int,
        totalBytes: Long,
    )

    @Query("SELECT COUNT(*) FROM local_entries WHERE sourceId = :sourceId AND isPresent = 1")
    abstract suspend fun countPresent(sourceId: String): Int

    @Query("SELECT COUNT(*) FROM local_entries WHERE sourceId = :sourceId AND isPresent = 1 AND kind = 'DIR'")
    abstract suspend fun countDirs(sourceId: String): Int

    @Query("SELECT COUNT(*) FROM local_entries WHERE sourceId = :sourceId AND isPresent = 1 AND kind IN ('BOOK', 'ARCHIVE', 'MANGA_DIR')")
    abstract suspend fun countBooks(sourceId: String): Int

    @Query(
        """
        SELECT
            COUNT(*) AS itemCount,
            COALESCE(SUM(CASE WHEN kind = 'DIR' THEN 0 ELSE 1 END), 0) AS bookCount,
            COALESCE(SUM(CASE WHEN kind = 'DIR' THEN 1 ELSE 0 END), 0) AS dirCount,
            COALESCE(SUM(CASE WHEN kind = 'DIR' THEN totalBookCount ELSE 1 END), 0) AS totalBookCount,
            COALESCE(SUM(CASE WHEN kind = 'DIR' THEN totalDirCount + 1 ELSE 0 END), 0) AS totalDirCount,
            COALESCE(SUM(CASE WHEN kind = 'DIR' THEN totalItemCount + 1 ELSE 1 END), 0) AS totalItemCount,
            COALESCE(SUM(CASE WHEN kind IN ('DIR', 'MANGA_DIR') THEN totalBytes ELSE size END), 0) AS totalBytes
        FROM local_entries
        WHERE sourceId = :sourceId
          AND COALESCE(parentPath, '') = :parentPath
          AND isPresent = 1
        """
    )
    abstract suspend fun aggregateChildren(sourceId: String, parentPath: String): LocalShelfAggregate

    @Query("DELETE FROM local_entries WHERE sourceId = :sourceId")
    abstract suspend fun deleteBySource(sourceId: String)

    @Query("DELETE FROM local_entries WHERE sourceId = :sourceId AND depth > :depth")
    abstract suspend fun deleteDeeperThan(sourceId: String, depth: Int)

    @Query("DELETE FROM local_entries WHERE sourceId = :sourceId AND isPresent = 0")
    abstract suspend fun deleteAbsent(sourceId: String)

    @Query("SELECT COUNT(*) FROM local_entries WHERE isPresent = 0")
    abstract suspend fun countAllAbsent(): Int

    @Query("DELETE FROM local_entries WHERE isPresent = 0")
    abstract suspend fun deleteAllAbsent(): Int

    @Query("DELETE FROM local_entries WHERE sourceId = :sourceId AND path = :path")
    abstract suspend fun deleteByPath(sourceId: String, path: String)
}
