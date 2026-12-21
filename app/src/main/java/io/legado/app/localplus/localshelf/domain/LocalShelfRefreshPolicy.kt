package io.legado.app.localplus.localshelf.domain

/**
 * 本地书库刷新策略。
 *
 * 扫描进度和源状态更新会反复触发刷新：查询规格没变时保留已加载的分页，
 * 不把用户带回第一页；切目录、改排序或改筛选才从第一页重新读。
 */
object LocalShelfRefreshPolicy {

    fun shouldPreservePage(
        lastLoaded: LocalShelfQuerySpec?,
        current: LocalShelfQuerySpec,
    ): Boolean = lastLoaded == current

    fun pagesToLoad(currentPage: Int, preservePage: Boolean): Int =
        if (preservePage) currentPage + 1 else 1
}
