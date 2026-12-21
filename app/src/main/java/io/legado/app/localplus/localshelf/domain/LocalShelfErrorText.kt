package io.legado.app.localplus.localshelf.domain

import io.legado.app.R

/**
 * 错误码到文案资源的映射。
 *
 * 这里是纯 JVM 对象（只读取 R 的常量），可在本地单测中直接验证所有码都有对应文案。
 * 未知码返回 null，由界面层决定回退到原始文本。
 */
object LocalShelfErrorText {

    fun resourceOf(codeOrRaw: String?): Int? = when (codeOrRaw) {
        LocalShelfErrorCode.SOURCE_UNREADABLE ->
            R.string.localplus_local_shelf_err_source_unreadable

        LocalShelfErrorCode.DIR_UNREADABLE ->
            R.string.localplus_local_shelf_err_dir_unreadable

        LocalShelfErrorCode.DIR_FORBIDDEN ->
            R.string.localplus_local_shelf_err_dir_forbidden

        LocalShelfErrorCode.DIR_EMPTY_IGNORED ->
            R.string.localplus_local_shelf_err_dir_empty_ignored

        LocalShelfErrorCode.DIR_EMPTY_SUSPECT ->
            R.string.localplus_local_shelf_err_dir_empty_suspect

        LocalShelfErrorCode.SCAN_FAILED ->
            R.string.localplus_local_shelf_err_scan_failed

        LocalShelfErrorCode.PARTIAL_SCAN_FAILURE ->
            R.string.localplus_local_shelf_err_partial_scan

        LocalShelfErrorCode.ENTRY_MISSING ->
            R.string.localplus_local_shelf_err_entry_missing

        LocalShelfErrorCode.DIR_MISSING ->
            R.string.localplus_local_shelf_err_dir_missing

        LocalShelfErrorCode.NO_OPENABLE_BOOK ->
            R.string.localplus_local_shelf_err_no_openable_book

        LocalShelfErrorCode.NO_BOOKS_DIR ->
            R.string.localplus_local_shelf_err_no_books_dir

        LocalShelfErrorCode.ARCHIVE_NO_BOOKS ->
            R.string.localplus_local_shelf_err_archive_no_books

        LocalShelfErrorCode.ARCHIVE_READ_FAILED ->
            R.string.localplus_local_shelf_err_archive_read_failed

        LocalShelfErrorCode.DELETE_FILE_FAILED ->
            R.string.localplus_local_shelf_err_delete_file_failed

        LocalShelfErrorCode.DIR_ENTRY_RELINK ->
            R.string.localplus_local_shelf_err_dir_entry_relink

        LocalShelfErrorCode.RELINK_OUTSIDE_SOURCE ->
            R.string.localplus_local_shelf_relink_outside_source

        LocalShelfErrorCode.RELINK_TARGET_MISSING ->
            R.string.localplus_local_shelf_err_relink_target_missing

        LocalShelfErrorCode.RELINK_PICK_FILE ->
            R.string.localplus_local_shelf_err_relink_pick_file

        LocalShelfErrorCode.RELINK_PICK_MANGA_DIR ->
            R.string.localplus_local_shelf_err_relink_pick_manga_dir

        LocalShelfErrorCode.RELINK_TARGET_OCCUPIED ->
            R.string.localplus_local_shelf_err_relink_target_occupied

        LocalShelfErrorCode.RELINK_TARGET_CONFLICT ->
            R.string.localplus_local_shelf_err_relink_target_conflict

        else -> null
    }

    /** 优先使用显式错误码；未知异常退回其 localizedMessage 再尝试匹配。 */
    fun resourceOf(error: Throwable): Int? =
        (error as? LocalShelfFailure)?.let { resourceOf(it.code) }
            ?: resourceOf(error.localizedMessage)
}
