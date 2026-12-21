package io.legado.app.ui.book.read

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BottomBarButtonLayoutTest {

    private fun button(id: String) = ToolButtonDef(
        id = id,
        icon = Icons.Default.Search,
        description = id,
        customIconPath = null,
        onClick = {},
    )

    // 页 → 行 → 按钮组 → 按钮 id
    private fun ids(pages: List<List<List<List<ToolButtonDef>>>>) =
        pages.map { rows -> rows.map { groups -> groups.map { group -> group.map { it.id } } } }

    @Test
    fun `non cluster layout keeps the configured rows and pages`() {
        val buttons = listOf("a", "b", "c", "d", "e").map(::button)

        assertEquals(
            listOf(
                listOf(
                    listOf(listOf("a"), listOf("b"), listOf("c")),
                    listOf(listOf("d"), listOf("e")),
                ),
            ),
            ids(buildToolButtonPages(buttons, perRow = 3, rowCount = 2, clusterCatalogNav = false)),
        )
    }

    @Test
    fun `catalog cluster never splits across rows`() {
        val buttons = listOf(
            "search", "auto_page", "prev_chapter", "catalog", "next_chapter",
            "read_aloud", "setting",
        ).map(::button)

        val pages = buildToolButtonPages(
            buttons = buttons,
            perRow = 5,
            rowCount = 1,
            clusterCatalogNav = true,
        )

        // 第 1 行：search + auto_page + 三连组（5 格）；第 2 行：剩下的两个按钮
        assertEquals(
            listOf(
                listOf(
                    listOf(listOf("search"), listOf("auto_page"), listOf("prev_chapter", "catalog", "next_chapter")),
                ),
                listOf(listOf(listOf("read_aloud"), listOf("setting"))),
            ),
            ids(pages),
        )
    }

    @Test
    fun `catalog cluster fits one row when there is room`() {
        val buttons = listOf(
            "search", "prev_chapter", "catalog", "next_chapter",
            "random_roam", "book_manage",
        ).map(::button)

        val pages = buildToolButtonPages(
            buttons = buttons,
            perRow = 6,
            rowCount = 1,
            clusterCatalogNav = true,
        )

        assertEquals(1, pages.size)
        assertEquals(1, pages.single().size)
        assertEquals(
            listOf(
                "search", "prev_chapter", "catalog", "next_chapter",
                "random_roam", "book_manage",
            ),
            pages.single().single().flatten().map { it.id },
        )
    }

    @Test
    fun `missing catalog falls back to flat layout`() {
        val buttons = listOf("search", "setting").map(::button)

        val pages = buildToolButtonPages(buttons, 5, 1, clusterCatalogNav = true)

        assertEquals(listOf(listOf(listOf(listOf("search"), listOf("setting")))), ids(pages))
        assertTrue(pages.single().single().none { it.size > 1 })
    }
}
