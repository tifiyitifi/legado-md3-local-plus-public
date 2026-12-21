package io.legado.app.localplus.localshelf.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalShelfSqlBuilderTest {

    private fun spec(
        mode: LocalShelfMode = LocalShelfMode.BOOKS,
        sourceIds: List<String> = listOf("s1"),
        sourceId: String? = "s1",
        path: String = "",
        includeSubdirs: Boolean = false,
        showFolders: Boolean = true,
        searchKey: String = "",
        sort: LocalShelfSort = LocalShelfSort.NAME,
        sortDescending: Boolean = false,
        includeMissing: Boolean = false,
        page: Int = 0,
        pageSize: Int = 100,
    ) = LocalShelfQuerySpec(
        mode = mode,
        sourceIds = sourceIds,
        sourceId = sourceId,
        path = path,
        includeSubdirs = includeSubdirs,
        showFolders = showFolders,
        includeMissing = includeMissing,
        searchKey = searchKey,
        sort = sort,
        sortDescending = sortDescending,
        page = page,
        pageSize = pageSize,
    )

    @Test
    fun booksViewIncludesFoldersFirst() {
        val query = LocalShelfSqlBuilder.page(spec(mode = LocalShelfMode.BOOKS, showFolders = true))
        assertTrue(query.sql.contains("kind IN ('BOOK', 'ARCHIVE', 'MANGA_DIR')"))
        assertTrue(query.sql.contains("kind = 'DIR'"))
        assertTrue(query.sql.contains("CASE WHEN kind = 'DIR' THEN 0 ELSE 1 END ASC"))
        assertTrue(query.sql.contains("sortKey ASC"))
        assertTrue(query.sql.endsWith("LIMIT ? OFFSET ?"))
    }

    @Test
    fun booksViewCanHideFolders() {
        val query = LocalShelfSqlBuilder.page(spec(showFolders = false))
        assertFalse(query.sql.contains("OR kind = 'DIR'"))
        assertFalse(query.sql.contains("CASE WHEN kind = 'DIR'"))
    }

    @Test
    fun dirsViewIncludesMangaDirs() {
        val query = LocalShelfSqlBuilder.page(spec(mode = LocalShelfMode.DIRS))
        assertTrue(query.sql.contains("kind IN ('DIR', 'MANGA_DIR')"))
        assertFalse(query.sql.contains("CASE WHEN kind = 'DIR'"))
    }

    @Test
    fun pageTwoOffsetsByPageSize() {
        val query = LocalShelfSqlBuilder.page(spec(page = 2, pageSize = 100))
        assertEquals(listOf(100, 200), query.args.takeLast(2))
    }

    @Test
    fun pathViewRootUsesParentNull() {
        val query = LocalShelfSqlBuilder.page(
            spec(mode = LocalShelfMode.PATH, path = "", includeSubdirs = false),
        )
        assertTrue(query.sql.contains("(parentPath IS NULL OR parentPath = '')"))
    }

    @Test
    fun pathViewNonRecursiveUsesParent() {
        val query = LocalShelfSqlBuilder.page(
            spec(mode = LocalShelfMode.PATH, path = "SciFi", includeSubdirs = false),
        )
        assertTrue(query.sql.contains("parentPath = ?"))
        assertTrue(query.args.contains("SciFi"))
    }

    @Test
    fun pathViewRecursiveUsesPrefix() {
        val query = LocalShelfSqlBuilder.page(
            spec(mode = LocalShelfMode.PATH, path = "SciFi", includeSubdirs = true),
        )
        assertTrue(query.sql.contains("path LIKE ?"))
        assertTrue(query.args.contains("SciFi/%"))
    }

    @Test
    fun pathViewRootRecursiveSeesWholeSource() {
        val query = LocalShelfSqlBuilder.page(
            spec(mode = LocalShelfMode.PATH, path = "", includeSubdirs = true),
        )
        assertFalse(query.sql.contains("parentPath IS NULL"))
        assertFalse(query.sql.contains("path LIKE ?"))
        assertTrue(query.args.contains("s1"))
    }

    @Test
    fun searchEscapesWildcards() {
        val query = LocalShelfSqlBuilder.page(spec(searchKey = "50%_off"))
        assertTrue(query.sql.contains("name LIKE ? ESCAPE '\\'"))
        assertTrue(query.args.contains("%50\\%\\_off%"))
    }

    @Test
    fun searchAlsoMatchesTheSourceRelativePath() {
        val query = LocalShelfSqlBuilder.page(spec(searchKey = "科幻"))
        assertTrue(query.sql.contains("(name LIKE ? ESCAPE '\\' OR path LIKE ? ESCAPE '\\')"))
        assertEquals(2, query.args.count { it == "%科幻%" })
    }

    @Test
    fun searchSplitsWhitespaceIntoAllRequiredTokens() {
        val query = LocalShelfSqlBuilder.page(spec(searchKey = " 我的  系统\u3000 "))
        assertEquals(2, query.sql.split("name LIKE ?").size - 1)
        assertTrue(query.args.contains("%我的%"))
        assertTrue(query.args.contains("%系统%"))
    }

    @Test
    fun whitespaceOnlySearchDoesNotFilter() {
        val query = LocalShelfSqlBuilder.page(spec(searchKey = " \t\n\u3000\u00A0 "))
        assertFalse(query.sql.contains("name LIKE"))
    }

    @Test
    fun searchEscapesWildcardsPerToken() {
        val query = LocalShelfSqlBuilder.page(spec(searchKey = "50% 系统"))
        assertTrue(query.args.contains("%50\\%%"))
        assertTrue(query.args.contains("%系统%"))
    }

    @Test
    fun multiTokenCountUsesTheSameFilters() {
        val spec = spec(searchKey = "我的 系统")
        val count = LocalShelfSqlBuilder.count(spec)
        val page = LocalShelfSqlBuilder.page(spec)
        assertEquals(count.args, page.args.dropLast(2))
    }

    @Test
    fun emptySourcesReturnNoRows() {
        val query = LocalShelfSqlBuilder.page(spec(sourceIds = emptyList()))
        assertTrue(query.sql.contains(" AND 0"))
    }

    @Test
    fun pathModeWithoutSourceReturnsNoRows() {
        val query = LocalShelfSqlBuilder.page(spec(mode = LocalShelfMode.PATH, sourceId = null))
        assertTrue(query.sql.contains(" AND 0"))
    }

    @Test
    fun countUsesTheSameFilters() {
        val spec = spec(searchKey = "三体")
        val count = LocalShelfSqlBuilder.count(spec)
        val page = LocalShelfSqlBuilder.page(spec)
        assertTrue(count.sql.startsWith("SELECT COUNT(*) AS cnt FROM local_entries WHERE "))
        assertTrue(count.sql.contains("hidden = 0"))
        assertTrue(count.sql.contains("isPresent = 1"))
        assertEquals(count.args, page.args.dropLast(2))
    }

    @Test
    fun sizeSortUsesFolderAggregateAndDescending() {
        val query = LocalShelfSqlBuilder.page(
            spec(sort = LocalShelfSort.SIZE, sortDescending = true),
        )
        // 目录和未绑定书的漫画目录的大小都在 totalBytes，不能用 size 列。
        assertTrue(
            query.sql.contains(
                "CASE WHEN kind = 'DIR' OR (kind = 'MANGA_DIR' AND COALESCE(bookUrl, '') = '') " +
                    "THEN totalBytes ELSE size END DESC, path ASC",
            ),
        )
    }

    @Test
    fun missingRowsAreHiddenByDefaultAndVisibleOnDemand() {
        val hidden = LocalShelfSqlBuilder.page(spec())
        assertTrue(hidden.sql.contains("isPresent = 1"))

        val shown = LocalShelfSqlBuilder.page(spec(includeMissing = true))
        assertFalse(shown.sql.contains("isPresent = 1"))

        val shownCount = LocalShelfSqlBuilder.count(spec(includeMissing = true))
        assertFalse(shownCount.sql.contains("isPresent = 1"))
    }
}
