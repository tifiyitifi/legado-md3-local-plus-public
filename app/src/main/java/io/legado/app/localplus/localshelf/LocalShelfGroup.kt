package io.legado.app.localplus.localshelf

import io.legado.app.data.entities.BookGroup
import io.legado.app.ui.main.bookshelf.BookGroupUi

/**
 * 本地书库在书架分组标签栏里的虚拟分组。
 *
 * 它不是 `book_groups` 里的一行：索引由 `local_shelf.db` 维护，打开后才物化 `Book`。
 * 因此这里只负责 UI 分组列表的注入与选中索引映射，任何书籍查询都必须在进入 DAO 前短路。
 */
object LocalShelfGroup {

    /**
     * 保留的虚拟分组 ID。
     *
     * 书架用户分组的 ID 是位掩码，负数会被 `group & :group` 当成掩码命中；因此
     * `BookshelfViewModel` 不能把这个 ID 传给 `BookDao`。选一个远离现有一切系统分组的值，
     * 并由 [isLocalShelf] 统一判定。
     */
    const val Id: Long = -9001L

    fun isLocalShelf(groupId: Long): Boolean = groupId == Id

    fun toBookGroupUi(name: String): BookGroupUi = BookGroupUi(
        groupId = Id,
        groupName = name,
        cover = null,
        order = Int.MAX_VALUE,
        enableRefresh = false,
        show = true,
        bookSort = -1,
        isPrivate = false,
    )
}

/** 把虚拟分组注入书架分组列表；已存在时保持原样，避免重复标签。 */
object LocalShelfGroupInjection {

    fun inject(groups: List<BookGroupUi>, localGroup: BookGroupUi): List<BookGroupUi> {
        if (groups.any { it.groupId == localGroup.groupId }) return groups
        val allIndex = groups.indexOfFirst { it.groupId == BookGroup.IdAll }
        if (allIndex < 0) return groups + localGroup
        return buildList(groups.size + 1) {
            addAll(groups.take(allIndex + 1))
            add(localGroup)
            addAll(groups.drop(allIndex + 1))
        }
    }

    /**
     * 选中分组在注入后列表里的下标。
     *
     * 持久化的 [selectedGroupId] 可能因为功能关闭、数据恢复而找不到；此时退回「全部」，
     * 不能停在空白页。
     */
    fun selectedIndex(groups: List<BookGroupUi>, selectedGroupId: Long): Int {
        val index = groups.indexOfFirst { it.groupId == selectedGroupId }
        if (index >= 0) return index
        return groups.indexOfFirst { it.groupId == BookGroup.IdAll }.coerceAtLeast(0)
    }
}
