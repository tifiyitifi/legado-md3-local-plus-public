package io.legado.app.domain.gateway

/**
 * 本地书库索引与书籍主表之间的同步契约。
 *
 * 阅读器/书架删除书籍时只认识 Book 主键，不知道本地书库索引库；通过这个窄接口
 * 同步「已物化」状态，避免删除后本地书库仍显示旧封面、进度或「移出书架」动作。
 */
interface LocalShelfBookIndexGateway {

    /** [bookUrl] 是否由本地书库索引物化而来。 */
    suspend fun isIndexedBook(bookUrl: String): Boolean

    /**
     * 书籍记录移除后同步本地书库索引。
     *
     * [deleteOriginal] 为 false 时只把索引行退回「未打开」（清空 bookUrl）。
     * 为 true 时，单文件条目和 [sourceIsBookUrl]（本地漫画压缩包/漫画目录，
     * bookUrl 就是源文件）删除索引行；普通压缩包解压出的书只清空 bookUrl，
     * 因为压缩包本身仍在磁盘上。
     */
    suspend fun onBookRemoved(
        bookUrl: String,
        deleteOriginal: Boolean,
        sourceIsBookUrl: Boolean,
    )
}
