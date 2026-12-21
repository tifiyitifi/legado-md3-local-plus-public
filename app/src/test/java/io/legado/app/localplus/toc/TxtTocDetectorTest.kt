package io.legado.app.localplus.toc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TxtTocDetectorTest {

    private val filler = buildString {
        repeat(30) {
            appendLine("这是一段正文内容，用来模拟真实小说段落。".repeat(10))
        }
    }

    private fun window(index: Int, text: String): TxtTocSampleWindow =
        TxtTocSampleWindow(index, 0, text, text.count { it == '\n' } + 1)

    @Test
    fun `detects bracketed headings without preset rules`() {
        val text = buildString {
            for (chapter in 1..5) {
                appendLine("【第${chapter}章】标题${chapter}")
                appendLine(filler)
            }
        }
        val detection = TxtTocDetector.detect(
            windows = listOf(window(0, text)),
            presetRules = emptyList(),
            estimatedTotalChars = text.length,
        )
        assertNotNull(detection)
        assertEquals(TxtTocSource.DERIVED, detection!!.source)
        assertTrue(detection.estimatedChapterCount >= 5)
    }

    @Test
    fun `detects english roman headings with preset rule`() {
        val text = buildString {
            for (chapter in listOf("IV", "V", "VI", "VII")) {
                appendLine("Chapter $chapter - Title")
                appendLine(filler)
            }
        }
        val detection = TxtTocDetector.detect(
            windows = listOf(window(0, text)),
            presetRules = listOf(
                TxtTocCandidateRule(
                    id = "preset-en",
                    name = "English",
                    chapterRule = "^(?:[Cc]hapter)\\s+[IVXLCDMivxlcdm]+.*$",
                )
            ),
            estimatedTotalChars = text.length,
        )
        assertNotNull(detection)
        assertEquals(TxtTocSource.PRESET, detection!!.source)
    }

    @Test
    fun `uses table of contents titles when present`() {
        val text = buildString {
            appendLine("目录")
            for (chapter in 1..4) appendLine("第${chapter}章 标题${chapter}")
            appendLine()
            for (chapter in 1..4) {
                appendLine("第${chapter}章 标题${chapter}")
                appendLine(filler)
            }
        }
        val detection = TxtTocDetector.detect(
            windows = listOf(window(0, text)),
            presetRules = emptyList(),
            estimatedTotalChars = text.length,
        )
        assertNotNull(detection)
        assertEquals(TxtTocSource.TOC, detection!!.source)
        assertEquals(4, detection.tocTitlesTotal)
        assertEquals(4, detection.tocTitlesMatched)
        assertEquals(4, detection.estimatedChapterCount)
    }

    @Test
    fun `rejects prose that only contains incidental numbers`() {
        val text = buildString {
            for (chapter in 1..5) {
                appendLine("他数到第${chapter}个数，然后继续往前走，发现前方还有很长的路。")
                appendLine(filler)
            }
        }
        val detection = TxtTocDetector.detect(
            windows = listOf(window(0, text)),
            presetRules = listOf(
                TxtTocCandidateRule(
                    id = "too-wide",
                    name = "Wide",
                    chapterRule = "第\\d+",
                )
            ),
            estimatedTotalChars = text.length,
        )
        assertNull(detection)
    }

    @Test
    fun `returns null for empty windows`() {
        assertNull(TxtTocDetector.detect(emptyList(), emptyList(), 0))
    }

    @Test
    fun `sub splitter recovers missed headings`() {
        val text = buildString {
            appendLine("第1章 开端")
            appendLine(filler)
            appendLine("第2章 转折")
            appendLine(filler)
            appendLine("第3章 收束")
            appendLine(filler)
        }
        val segments = TxtTocSubSplitter.split(
            text = text,
            rules = listOf("^第\\d+章.*$"),
        )
        assertNotNull(segments)
        assertEquals(3, segments!!.size)
        assertEquals(0, segments.first().startChar)
        assertEquals(text.length, segments.last().endChar)
    }
}
