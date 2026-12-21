package io.legado.app.localplus.toc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChapterOrdinalTest {

    @Test
    fun `parses arabic fullwidth and chinese numerals`() {
        assertEquals(12, ChapterOrdinal.parseNumber("12"))
        assertEquals(12, ChapterOrdinal.parseNumber("１２"))
        assertEquals(12, ChapterOrdinal.parseNumber("十二"))
        assertEquals(103, ChapterOrdinal.parseNumber("一百零三"))
        assertEquals(2000, ChapterOrdinal.parseNumber("两千"))
        assertEquals(10000, ChapterOrdinal.parseNumber("一万"))
        assertEquals(120, ChapterOrdinal.parseNumber("壹佰贰拾"))
        assertNull(ChapterOrdinal.parseNumber("标题"))
    }

    @Test
    fun `extracts ordinal from common headings`() {
        assertEquals(12, ChapterOrdinal.extract("第12章 归途"))
        assertEquals(12, ChapterOrdinal.extract("第十二章 归途"))
        assertEquals(12, ChapterOrdinal.extract("【第十二章】归途"))
        assertEquals(4, ChapterOrdinal.extract("Chapter IV - Awakening"))
        assertEquals(3, ChapterOrdinal.extract("Part 3"))
        assertNull(ChapterOrdinal.extract("正文内容"))
    }

    @Test
    fun `parses roman numerals`() {
        assertEquals(4, ChapterOrdinal.romanToInt("IV"))
        assertEquals(9, ChapterOrdinal.romanToInt("IX"))
        assertEquals(2024, ChapterOrdinal.romanToInt("MMXXIV"))
    }
}
