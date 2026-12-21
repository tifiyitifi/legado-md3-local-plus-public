package io.legado.app.localplus.localshelf.domain

/**
 * 本地书库使用的稳定错误码。
 *
 * 数据层只记录这些码，不持有界面文案；界面通过 [LocalShelfErrorText] 映射为
 * 当前语言的字符串。这样扫描失败信息既能显示在状态栏/toast，也不会把中文写进代码。
 */
object LocalShelfErrorCode {
    const val SOURCE_UNREADABLE = "SOURCE_UNREADABLE"
    const val DIR_UNREADABLE = "DIR_UNREADABLE"
    const val DIR_FORBIDDEN = "DIR_FORBIDDEN"
    const val DIR_EMPTY_IGNORED = "DIR_EMPTY_IGNORED"
    const val DIR_EMPTY_SUSPECT = "DIR_EMPTY_SUSPECT"
    const val SCAN_FAILED = "SCAN_FAILED"
    const val PARTIAL_SCAN_FAILURE = "PARTIAL_SCAN_FAILURE"

    const val ENTRY_MISSING = "ENTRY_MISSING"
    const val DIR_MISSING = "DIR_MISSING"
    const val NO_OPENABLE_BOOK = "NO_OPENABLE_BOOK"
    const val NO_BOOKS_DIR = "NO_BOOKS_DIR"
    const val ARCHIVE_NO_BOOKS = "ARCHIVE_NO_BOOKS"
    const val ARCHIVE_READ_FAILED = "ARCHIVE_READ_FAILED"
    const val DELETE_FILE_FAILED = "DELETE_FILE_FAILED"
    const val DIR_ENTRY_RELINK = "DIR_ENTRY_RELINK"
    const val RELINK_OUTSIDE_SOURCE = "RELINK_OUTSIDE_SOURCE"
    const val RELINK_TARGET_MISSING = "RELINK_TARGET_MISSING"
    const val RELINK_PICK_FILE = "RELINK_PICK_FILE"
    const val RELINK_PICK_MANGA_DIR = "RELINK_PICK_MANGA_DIR"
    const val RELINK_TARGET_OCCUPIED = "RELINK_TARGET_OCCUPIED"
    const val RELINK_TARGET_CONFLICT = "RELINK_TARGET_CONFLICT"
}

/**
 * 携带稳定错误码的失败结果。
 *
 * 继承 [IllegalStateException] 是为了保持 `Result.failure` 的既有调用方式；
 * [message] 只是码本身，界面必须先经过 [LocalShelfErrorText] 映射再显示。
 */
class LocalShelfFailure(val code: String) : IllegalStateException(code)
