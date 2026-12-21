package io.legado.app.ui.main

import io.legado.app.feature.reader.core.random.RandomRoamScope
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class MainRouteReadBookSerializationTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `legacy enum name in saved route restores the reader scope`() {
        val oldRoute = """
            {"bookUrl":"book-a","chapterIndex":3,"roamScope":"Bookshelf"}
        """.trimIndent()

        val route = json.decodeFromString<MainRouteReadBook>(oldRoute)

        assertEquals("book-a", route.bookUrl)
        assertEquals(3, route.chapterIndex)
        assertEquals(RandomRoamScope.Bookshelf, route.roamScope)
    }

    @Test
    fun `legacy local shelf name in saved route restores the reader scope`() {
        val oldRoute = """{"roamScope":"LocalShelf"}"""

        val route = json.decodeFromString<MainRouteReadBook>(oldRoute)

        assertEquals(RandomRoamScope.LocalShelf, route.roamScope)
    }

    @Test
    fun `directory scope round trips through the route serializer`() {
        val route = MainRouteReadBook(
            bookUrl = "book-a",
            roamScope = RandomRoamScope.LocalDirectory(
                sourceId = "source-1",
                path = "novels/author",
                recursive = false,
            ),
        )

        val encoded = json.encodeToString(route)
        val decoded = json.decodeFromString<MainRouteReadBook>(encoded)

        assertEquals(route, decoded)
    }

    @Test(expected = SerializationException::class)
    fun `unknown stored scope fails as serialization error`() {
        json.decodeFromString<MainRouteReadBook>("""{"roamScope":"NotAScope"}""")
    }
}
