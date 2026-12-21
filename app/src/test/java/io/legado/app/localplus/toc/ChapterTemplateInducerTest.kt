package io.legado.app.localplus.toc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterTemplateInducerTest {

    @Test
    fun `induces bracketed chinese heading template`() {
        val result = ChapterTemplateInducer.induce(
            listOf("【第1章】归途", "【第2章】风云", "【第3章】初入")
        )
        assertNotNull(result)
        val regex = Regex(result!!.chapterRule, RegexOption.MULTILINE)
        assertTrue(regex.matches("【第4章】再会"))
        assertTrue(regex.matches("【第１２章】再会"))
    }

    @Test
    fun `induces english chapter template`() {
        val result = ChapterTemplateInducer.induce(
            listOf("Chapter 1 - Start", "Chapter 2 - Storm", "Chapter 3 - Return")
        )
        assertNotNull(result)
        val regex = Regex(result!!.chapterRule, RegexOption.MULTILINE)
        assertTrue(regex.matches("Chapter 4 - Later"))
        assertTrue(regex.matches("Chapter 12 - End"))
    }

    @Test
    fun `does not induce below minimum occurrences`() {
        assertNull(ChapterTemplateInducer.induce(listOf("【第1章】归途", "【第2章】风云")))
    }

    @Test
    fun `skeleton ignores digits but keeps prefix and unit`() {
        assertEquals("第" to "章", ChapterTemplateInducer.skeletonKey("第12章 归途"))
        assertEquals("【第" to "章】", ChapterTemplateInducer.skeletonKey("【第12章】归途"))
    }
}
