package io.legado.app.utils

/**
 * 把搜索框输入按空白拆成关键词。
 *
 * 语义由调用方决定：本地书库和普通书架都要求所有关键词命中，关键词之间顺序无关。
 * 覆盖普通空格、Tab、换行、全角空格 U+3000 以及 NBSP 等 Unicode 空白/分隔符。
 */
object SearchTokens {

    fun of(query: String): List<String> {
        val tokens = ArrayList<String>()
        val current = StringBuilder()

        fun flush() {
            if (current.isNotEmpty()) {
                tokens.add(current.toString())
                current.clear()
            }
        }

        for (ch in query) {
            if (ch.isWhitespace() || Character.isSpaceChar(ch)) {
                flush()
            } else {
                current.append(ch)
            }
        }
        flush()
        return tokens.distinct()
    }
}
