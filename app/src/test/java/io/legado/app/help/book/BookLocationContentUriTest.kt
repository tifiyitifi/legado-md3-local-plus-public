package io.legado.app.help.book

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SAF 路径相关断言需要真实的 [android.net.Uri] 与 DocumentsContract，因此走 Robolectric。
 * 纯字符串逻辑在 [BookLocationTest] 里已经覆盖。
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [35])
class BookLocationContentUriTest {

    private val treeUri =
        "content://com.android.externalstorage.documents/tree/primary%3ABooks/document/primary%3ABooks%2F%E7%A7%91%E5%B9%BB%2F%E4%B8%89%E4%BD%93.txt"
    private val singleUri =
        "content://com.android.externalstorage.documents/document/primary%3ABooks%2F%E7%A7%91%E5%B9%BB%2F%E4%B8%89%E4%BD%93.txt"

    @Test
    fun `tree and single document uris share the same identity`() {
        assertEquals(BookLocation.identity(treeUri), BookLocation.identity(singleUri))
    }

    @Test
    fun `different files have different identities`() {
        val other =
            "content://com.android.externalstorage.documents/document/primary%3ABooks%2F%E5%8E%86%E5%8F%B2%2F%E4%B8%89%E4%BD%93.txt"
        assertNotEquals(BookLocation.identity(treeUri), BookLocation.identity(other))
    }

    @Test
    fun `segments expose the readable saf path`() {
        assertEquals(
            listOf("Books", "科幻", "三体.txt"),
            BookLocation.segments(treeUri),
        )
        assertEquals("Books/科幻/三体.txt", BookLocation.displayPath(singleUri))
    }

    @Test
    fun `opaque download document id degrades to no path`() {
        val downloads =
            "content://com.android.providers.downloads.documents/document/msf%3A100"
        assertTrue(BookLocation.segments(downloads).isEmpty())
        // 身份仍然可用：documentId 能稳定指向同一个下载项。
        assertEquals(
            "com.android.providers.downloads.documents|msf:100",
            BookLocation.identity(downloads),
        )
    }
}
