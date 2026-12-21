package io.legado.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTokensTest {

    @Test
    fun splitsOnAsciiAndUnicodeWhitespace() {
        assertEquals(
            listOf("我的", "系统"),
            SearchTokens.of("  我的 \t\n 系统  "),
        )
        assertEquals(
            listOf("我的", "系统"),
            SearchTokens.of("我的\u3000系统"),
        )
        assertEquals(
            listOf("我的", "系统"),
            SearchTokens.of("我的\u00A0系统"),
        )
    }

    @Test
    fun keepsSingleKeywordUnchanged() {
        assertEquals(listOf("我的XX系统"), SearchTokens.of("我的XX系统"))
    }

    @Test
    fun blankInputProducesNoTokens() {
        assertTrue(SearchTokens.of("").isEmpty())
        assertTrue(SearchTokens.of(" \t\n\u3000\u00A0 ").isEmpty())
    }

    @Test
    fun removesDuplicateTokensButKeepsOrder() {
        assertEquals(
            listOf("我的", "系统"),
            SearchTokens.of("我的 系统 我的"),
        )
    }
}
