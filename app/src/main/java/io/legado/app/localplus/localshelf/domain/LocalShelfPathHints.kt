package io.legado.app.localplus.localshelf.domain

/**
 * 本地书库位置提示的显示判定。
 *
 * 提示本身由 [io.legado.app.help.book.BookLocation] 计算；这里只决定一条提示该不该
 * 出现在界面上。按目录浏览时面包屑已经表达了当前目录，直接子项再重复一行源名只是噪音，
 * 但同名冲突的区分提示和进入子目录后的父目录提示仍然有用。
 */
object LocalShelfPathHints {

    /**
     * @param inPathMode 是否在按目录浏览（PATH 模式）
     * @param relativePath 条目相对当前浏览目录的路径；ROOT 模式传空串
     * @param distinguishes 提示是否真的能区分同名条目
     */
    fun shouldShow(
        inPathMode: Boolean,
        relativePath: String,
        distinguishes: Boolean,
    ): Boolean {
        if (distinguishes) return true
        if (!inPathMode) return true
        return relativePath.substringBeforeLast('/', "").isNotBlank()
    }
}
