package io.legado.app.ui.book.import.local

import io.legado.app.utils.FileDoc

data class ImportBook(
    val file: FileDoc,
    /**
     * 是否已在书架。由 ViewModel 按文件位置身份判定，不能在这里退回文件名：
     * 同名文件在不同目录是两本书。
     */
    val isOnBookShelf: Boolean = false
) {
    val name get() = file.name
    val isDir get() = file.isDir
    val size get() = file.size
    val lastModified get() = file.lastModified
    val selectionId get() = file.toString()
}
