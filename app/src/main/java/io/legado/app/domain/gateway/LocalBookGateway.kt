package io.legado.app.domain.gateway

interface LocalBookGateway {
    /**
     * 删除本地书籍记录；[deleteOriginal] 为 true 时返回原文件是否确实删除成功。
     * 书籍记录不存在时视为成功（没有可删的文件）。
     */
    suspend fun deleteBook(bookUrl: String, deleteOriginal: Boolean): Boolean
}
