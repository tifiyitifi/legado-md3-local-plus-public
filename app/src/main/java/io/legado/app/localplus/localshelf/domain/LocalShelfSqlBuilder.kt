package io.legado.app.localplus.localshelf.domain

import io.legado.app.utils.SearchTokens

/**
 * 本地书库查询的纯 SQL 构造器。
 *
 * 视图/递归/搜索/排序全部下推到 SQLite；只有一个小型稳定排序尾（path）保证翻页不漂移。
 * 不引入 Paging 3：大库按 100 条一页 LIMIT/OFFSET，小库由 ViewModel 直接取全量。
 */
data class LocalShelfQuery(
    val sql: String,
    val args: List<Any?>,
)

data class LocalShelfQuerySpec(
    val mode: LocalShelfMode,
    val sourceIds: List<String>,
    val sourceId: String? = null,
    val path: String = "",
    val includeSubdirs: Boolean = false,
    val showFolders: Boolean = true,
    val includeMissing: Boolean = false,
    val searchKey: String = "",
    val sort: LocalShelfSort = LocalShelfSort.NAME,
    val sortDescending: Boolean = false,
    val page: Int = 0,
    val pageSize: Int = 100,
)

object LocalShelfSqlBuilder {

    private const val TABLE = "local_entries"

    fun count(spec: LocalShelfQuerySpec): LocalShelfQuery {
        val where = where(spec)
        return LocalShelfQuery(
            sql = "SELECT COUNT(*) AS cnt FROM $TABLE${where.first}",
            args = where.second,
        )
    }

    fun page(spec: LocalShelfQuerySpec): LocalShelfQuery {
        require(spec.pageSize > 0) { "pageSize must be positive" }
        require(spec.page >= 0) { "page must be >= 0" }
        val where = where(spec)
        val order = orderBy(spec)
        val offset = spec.page * spec.pageSize
        return LocalShelfQuery(
            sql = "SELECT * FROM $TABLE${where.first} ORDER BY $order LIMIT ? OFFSET ?",
            args = where.second + listOf(spec.pageSize, offset),
        )
    }

    private fun where(spec: LocalShelfQuerySpec): Pair<String, List<Any?>> {
        val clauses = ArrayList<String>()
        val args = ArrayList<Any?>()

        clauses.add("hidden = 0")
        if (!spec.includeMissing) {
            clauses.add("isPresent = 1")
        }

        if (spec.mode == LocalShelfMode.PATH) {
            val sourceId = spec.sourceId
            if (sourceId.isNullOrBlank()) {
                // 路径视图根层展示的是「源」而不是索引行，这里返回空结果。
                clauses.add("0")
            } else {
                clauses.add("sourceId = ?")
                args.add(sourceId)
            }
        } else {
            if (spec.sourceIds.isEmpty()) {
                clauses.add("0")
            } else {
                clauses.add("sourceId IN (${placeholders(spec.sourceIds.size)})")
                args.addAll(spec.sourceIds)
            }
        }

        when (spec.mode) {
            LocalShelfMode.BOOKS -> {
                val books = "kind IN ('BOOK', 'ARCHIVE', 'MANGA_DIR')"
                if (spec.showFolders) {
                    clauses.add("($books OR kind = 'DIR')")
                } else {
                    clauses.add(books)
                }
            }

            LocalShelfMode.DIRS -> clauses.add("kind IN ('DIR', 'MANGA_DIR')")
            LocalShelfMode.PATH -> Unit
        }

        if (spec.mode == LocalShelfMode.PATH) {
            appendPathScope(spec, clauses, args)
        }

        // 搜索同时匹配文件名与源内相对路径：同名书靠目录区分，只搜 name 会让
        // "按目录名找书"失效。路径是源相对路径（不含源根显示名），源根不在索引里。
        SearchTokens.of(spec.searchKey).forEach { token ->
            clauses.add("(name LIKE ? ESCAPE '\\' OR path LIKE ? ESCAPE '\\')")
            val pattern = "%${escapeLike(token)}%"
            args.add(pattern)
            args.add(pattern)
        }

        return " WHERE ${clauses.joinToString(" AND ")}" to args
    }

    private fun appendPathScope(
        spec: LocalShelfQuerySpec,
        clauses: MutableList<String>,
        args: MutableList<Any?>,
    ) {
        val path = LocalShelfPath.normalize(spec.path)
        if (path.isEmpty()) {
            if (!spec.includeSubdirs) {
                clauses.add("(parentPath IS NULL OR parentPath = '')")
            }
            // includeSubdirs 且源根：不限制路径 = 整个源。
            return
        }
        if (spec.includeSubdirs) {
            val escaped = LocalShelfPath.likePrefix(path)
            clauses.add("path LIKE ? ESCAPE '\\'")
            args.add("$escaped/%")
        } else {
            clauses.add("parentPath = ?")
            args.add(path)
        }
    }

    private fun orderBy(spec: LocalShelfQuerySpec): String {
        val direction = if (spec.sortDescending) "DESC" else "ASC"
        val sortColumn = when (spec.sort) {
            LocalShelfSort.NAME -> "sortKey"
            // 目录行的大小在聚合列 totalBytes，size 对目录没有意义；
            // 未绑定书的漫画目录在界面上同样是目录卡片，口径必须一致。
            LocalShelfSort.SIZE ->
                "CASE WHEN kind = 'DIR' OR (kind = 'MANGA_DIR' AND COALESCE(bookUrl, '') = '') " +
                    "THEN totalBytes ELSE size END"
            LocalShelfSort.MODIFIED -> "modifiedAt"
        }
        val folderFirst = when (spec.mode) {
            LocalShelfMode.BOOKS -> if (spec.showFolders) "CASE WHEN kind = 'DIR' THEN 0 ELSE 1 END ASC, " else ""
            LocalShelfMode.DIRS -> ""
            LocalShelfMode.PATH -> "CASE WHEN kind = 'DIR' THEN 0 ELSE 1 END ASC, "
        }
        // path 永远升序做稳定尾，避免同名/同大小的行在翻页时换位。
        return "$folderFirst$sortColumn $direction, path ASC"
    }

    private fun placeholders(count: Int): String = List(count) { "?" }.joinToString(",")

    internal fun escapeLike(value: String): String = value
        .replace("\\", "\\\\")
        .replace("%", "\\%")
        .replace("_", "\\_")
}
