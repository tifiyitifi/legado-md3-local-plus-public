package io.legado.app.ui.main

import io.legado.app.constant.BookType
import io.legado.app.data.entities.Book
import io.legado.app.feature.reader.core.random.RandomRoamScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 普通书架与本地书库共用同一套开书分流。 */
class BookOpenRouteTest {

    @Test
    fun `视频书进播放页且不携带封面转场`() {
        val book = Book(bookUrl = "video", type = BookType.video)

        val route = book.toMainOpenRoute(showMangaUi = false, sharedCoverKey = "cover")

        assertEquals(MainRouteVideoPlay(bookUrl = "video"), route)
    }

    @Test
    fun `音频书进听书页并保留封面转场`() {
        val book = Book(bookUrl = "audio", type = BookType.audio)

        val route = book.toMainOpenRoute(showMangaUi = false, sharedCoverKey = "cover")

        assertEquals(
            MainRouteAudioPlay(bookUrl = "audio", sharedCoverKey = "cover"),
            route,
        )
    }

    @Test
    fun `本地漫画始终进漫画阅读器`() {
        val book = Book(
            bookUrl = "manga",
            type = BookType.local or BookType.image,
            originName = "folder",
        )

        val route = book.toMainOpenRoute(showMangaUi = false)

        assertEquals(MainRouteReadManga(bookUrl = "manga"), route)
        assertNull((route as MainRouteReadManga).sharedCoverKey)
    }

    @Test
    fun `在线图片书跟随漫画 UI 开关`() {
        val book = Book(bookUrl = "online-image", type = BookType.image)

        assertEquals(
            MainRouteReadManga(bookUrl = "online-image"),
            book.toMainOpenRoute(showMangaUi = true),
        )
        assertEquals(
            MainRouteReadBook(bookUrl = "online-image"),
            book.toMainOpenRoute(showMangaUi = false),
        )
    }

    @Test
    fun `普通文本书进文本阅读器`() {
        val book = Book(bookUrl = "text", type = BookType.local or BookType.text)

        assertEquals(
            MainRouteReadBook(bookUrl = "text", sharedCoverKey = "cover"),
            book.toMainOpenRoute(showMangaUi = false, sharedCoverKey = "cover"),
        )
    }

    @Test
    fun `本地书库入口把随机范围带进文本阅读路由`() {
        val book = Book(bookUrl = "text", type = BookType.local or BookType.text)

        val route = book.toMainOpenRoute(
            showMangaUi = false,
            roamScope = RandomRoamScope.LocalShelf,
        )

        assertEquals(RandomRoamScope.LocalShelf, (route as MainRouteReadBook).roamScope)
    }

    @Test
    fun `普通书架入口默认使用书架随机范围`() {
        val book = Book(bookUrl = "text", type = BookType.local or BookType.text)

        val route = book.toMainOpenRoute(showMangaUi = false)

        assertEquals(RandomRoamScope.Bookshelf, (route as MainRouteReadBook).roamScope)
    }
}
