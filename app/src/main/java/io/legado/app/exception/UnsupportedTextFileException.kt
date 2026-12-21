package io.legado.app.exception

/**
 * 文件不是可识别的纯文本，通常是加密、压缩或损坏。
 *
 * 与 [EmptyFileException] 区分：文件有内容，但不能按 TXT/Markdown 解码。
 */
class UnsupportedTextFileException(msg: String) : NoStackTraceException(msg)
