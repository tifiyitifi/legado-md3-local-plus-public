package io.legado.app.ui.main.bookshelf

import androidx.compose.runtime.Stable
import io.legado.app.localplus.localshelf.LocalShelfGroup

/** 普通书架搜索状态；进入本地书库前暂存，离开时恢复。 */
@Stable
data class BookshelfSearchSnapshot(
    val searchMode: Boolean = false,
    val searchKey: String = "",
)

@Stable
data class BookshelfSearchHandoffResult(
    val searchMode: Boolean,
    val searchKey: String,
    val saved: BookshelfSearchSnapshot,
)

/**
 * 本地书库标签与普通分组共用 pager，但搜索状态必须分开。
 *
 * 进入本地标签时暂存普通书架的搜索模式与关键字并清空，离开时原样恢复；
 * 普通分组之间切换保持既有行为。
 */
object BookshelfSearchHandoff {

    fun onGroupChange(
        fromGroupId: Long,
        toGroupId: Long,
        searchMode: Boolean,
        searchKey: String,
        saved: BookshelfSearchSnapshot,
    ): BookshelfSearchHandoffResult {
        val fromLocal = LocalShelfGroup.isLocalShelf(fromGroupId)
        val toLocal = LocalShelfGroup.isLocalShelf(toGroupId)
        return when {
            toLocal && !fromLocal -> BookshelfSearchHandoffResult(
                searchMode = false,
                searchKey = "",
                saved = BookshelfSearchSnapshot(searchMode = searchMode, searchKey = searchKey),
            )

            !toLocal && fromLocal -> BookshelfSearchHandoffResult(
                searchMode = saved.searchMode,
                searchKey = saved.searchKey,
                saved = saved,
            )

            else -> BookshelfSearchHandoffResult(
                searchMode = searchMode,
                searchKey = searchKey,
                saved = saved,
            )
        }
    }
}
