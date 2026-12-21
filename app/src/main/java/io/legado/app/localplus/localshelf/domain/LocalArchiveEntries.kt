package io.legado.app.localplus.localshelf.domain

import io.legado.app.constant.AppPattern

/** 压缩包内候选书籍的纯筛选逻辑，便于在不解压的情况下单测。 */
object LocalArchiveEntries {

    /**
     * 从压缩包条目名里挑出可作为书籍打开的文件。
     *
     * 条目名可能含目录前缀（`卷一/01.txt`），`bookFileRegex` 本身允许前缀。
     * 去重后按不区分大小写的文件名稳定排序，保证同一压缩包的选择顺序不变。
     */
    fun bookNames(names: List<String>): List<String> =
        names.filter { it.matches(AppPattern.bookFileRegex) }
            .distinct()
            .sortedWith(String.CASE_INSENSITIVE_ORDER)
}
