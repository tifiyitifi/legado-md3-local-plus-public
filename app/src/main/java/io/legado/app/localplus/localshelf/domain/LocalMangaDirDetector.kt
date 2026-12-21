package io.legado.app.localplus.localshelf.domain

/**
 * 扫描时判断一个目录是否应作为「漫画目录」这本书。
 *
 * 第一版只认扁平图片目录：直接有图片、没有书籍/压缩文件、也没有子目录。
 * 章节子目录所在的根目录本身不是漫画目录，它的子目录也不应各自变成一本书，
 * 因此用 [parentIsChapterContainer] 把这种结构排除掉；整章漫画仍可通过长按
 * 「作为漫画打开」手动打开。
 */
object LocalMangaDirDetector {

    fun isMangaDirectory(
        directImages: Int,
        directBookFiles: Int,
        directArchiveFiles: Int,
        directSubdirs: Int,
        parentKind: LocalEntryKind?,
        parentIsChapterContainer: Boolean,
        alreadyHasBook: Boolean,
    ): Boolean =
        directImages > 0 &&
            directBookFiles == 0 &&
            directArchiveFiles == 0 &&
            directSubdirs == 0 &&
            parentKind != LocalEntryKind.MANGA_DIR &&
            !parentIsChapterContainer &&
            !alreadyHasBook

    /**
     * 一个目录本身不是扁平漫画目录，但只含子目录时，可能是「章节容器」。
     * 扫描父目录时先记下这个判断，子目录就不会被误识别成一本本漫画。
     */
    fun isChapterContainer(
        directImages: Int,
        directBookFiles: Int,
        directArchiveFiles: Int,
        directSubdirs: Int,
    ): Boolean =
        directSubdirs > 0 &&
            directImages == 0 &&
            directBookFiles == 0 &&
            directArchiveFiles == 0
}
