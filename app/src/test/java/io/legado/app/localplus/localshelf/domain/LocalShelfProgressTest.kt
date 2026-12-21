package io.legado.app.localplus.localshelf.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 本地书库「未读」判定：导入后 durChapterTime 是当前时间，不能拿它当进度依据。
 */
class LocalShelfProgressTest {

    @Test
    fun `刚物化但没有翻页的书算未读`() {
        assertFalse(hasLocalShelfReadingProgress(durChapterIndex = 0, durChapterPos = 0))
    }

    @Test
    fun `章节索引前进后算已读`() {
        assertTrue(hasLocalShelfReadingProgress(durChapterIndex = 3, durChapterPos = 0))
    }

    @Test
    fun `第一章内正文位置前进后算已读`() {
        assertTrue(hasLocalShelfReadingProgress(durChapterIndex = 0, durChapterPos = 120))
    }
}
