package io.legado.app.localplus.localshelf.domain

import android.webkit.MimeTypeMap

/** 本地书库长按面板里哪些动作对哪类条目可用。 */
object LocalShelfActions {

    /** 系统“用其它应用打开”对单文件和压缩包都有意义，目录没有。 */
    fun canOpenWith(kind: LocalEntryKind): Boolean =
        kind == LocalEntryKind.BOOK || kind == LocalEntryKind.ARCHIVE

    /**
     * “彻底删除文件”第一版只覆盖单个书籍文件。
     * 压缩包里可能有多本书，漫画目录是递归删除，都先不放在这里。
     */
    fun canDeleteFile(kind: LocalEntryKind): Boolean = kind == LocalEntryKind.BOOK

    /**
     * 「加入书架」只给还没物化的可读书籍（含压缩包，由选择弹层决定具体条目）。已物化的条目已经在「全部」里，重复加入会
     * 触发 LocalBook 的重新导入并丢阅读进度，因此必须隐藏。
     */
    fun canAddToShelf(kind: LocalEntryKind, hasBook: Boolean): Boolean =
        !hasBook && (
            kind == LocalEntryKind.BOOK ||
                kind == LocalEntryKind.ARCHIVE ||
                kind == LocalEntryKind.MANGA_DIR
            )

    fun mimeTypeOf(name: String): String? {
        val dot = name.lastIndexOf('.')
        if (dot < 0 || dot == name.lastIndex) return null
        return MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(name.substring(dot + 1).lowercase())
    }
}
