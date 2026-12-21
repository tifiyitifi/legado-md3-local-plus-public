package io.legado.app.localplus.localshelf.domain

import io.legado.app.constant.AppPattern

object LocalEntryClassifier {

    fun classify(name: String, isDir: Boolean): LocalEntryKind? {
        if (isDir) return LocalEntryKind.DIR
        if (name.matches(AppPattern.bookFileRegex)) return LocalEntryKind.BOOK
        if (name.matches(AppPattern.archiveFileRegex)) return LocalEntryKind.ARCHIVE
        return null
    }

    fun format(name: String): String? {
        val dot = name.lastIndexOf('.')
        if (dot < 0 || dot == name.lastIndex) return null
        return name.substring(dot + 1).uppercase()
    }

    fun displayName(name: String, isDir: Boolean): String {
        if (isDir) return name
        return name.substringBeforeLast('.', name)
    }
}
