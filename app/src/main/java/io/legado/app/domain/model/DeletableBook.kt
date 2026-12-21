package io.legado.app.domain.model

data class DeletableBook(
    val bookUrl: String,
    val origin: String,
    val isLocal: Boolean,
    /** `bookUrl` 本身就是源文件/目录（本地漫画压缩包或漫画目录）。 */
    val sourceIsBookUrl: Boolean = false,
)
