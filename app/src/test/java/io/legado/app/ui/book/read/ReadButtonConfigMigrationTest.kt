package io.legado.app.ui.book.read

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadButtonConfigMigrationTest {

    @Test
    fun `fresh install keeps v3 defaults and writes nothing`() {
        val migration = planToolButtonConfigMigration(
            hasStoredToolButtons = false,
            hasChapterNav = false,
            hasProgressSlot = false,
        )

        assertNull(migration.chapterNav)
        assertNull(migration.progressSlotIds)
    }

    @Test
    fun `legacy config gets inline navigation and an empty progress slot`() {
        val migration = planToolButtonConfigMigration(
            hasStoredToolButtons = true,
            hasChapterNav = false,
            hasProgressSlot = false,
        )

        assertEquals(ChapterNavPlacement.Inline, migration.chapterNav)
        assertEquals(emptyList<String>(), migration.progressSlotIds)
    }

    @Test
    fun `existing keys are never overwritten`() {
        val migration = planToolButtonConfigMigration(
            hasStoredToolButtons = true,
            hasChapterNav = true,
            hasProgressSlot = true,
        )

        assertNull(migration.chapterNav)
        assertNull(migration.progressSlotIds)
    }

    @Test
    fun `only the missing key is migrated`() {
        val migration = planToolButtonConfigMigration(
            hasStoredToolButtons = true,
            hasChapterNav = true,
            hasProgressSlot = false,
        )

        assertNull(migration.chapterNav)
        assertEquals(emptyList<String>(), migration.progressSlotIds)
    }

    @Test
    fun `legacy random buttons merge into one enabled roam button`() {
        val normalized = normalizeButtonConfigForIds(
            listOf(
                ReadBookButtonConfigItem("search", enabled = true),
                ReadBookButtonConfigItem("random_book_position", enabled = false),
                ReadBookButtonConfigItem("random_shelf_book", enabled = true),
            )
        )

        assertEquals(1, normalized.count { it.id == "random_roam" })
        val roam = normalized.single { it.id == "random_roam" }
        assertTrue("任一旧随机按钮启用，合并后的漫游按钮就应启用", roam.enabled)
        assertTrue(normalized.none { it.id == "random_book_position" || it.id == "random_shelf_book" })
    }

    @Test
    fun `both legacy random buttons keep their first position and enable the roam button`() {
        val normalized = normalizeButtonConfigForIds(
            listOf(
                ReadBookButtonConfigItem("catalog", enabled = true),
                ReadBookButtonConfigItem("random_shelf_book", enabled = false),
                ReadBookButtonConfigItem("random_book_position", enabled = true),
                ReadBookButtonConfigItem("search", enabled = true),
            )
        )

        assertEquals("catalog", normalized[0].id)
        assertEquals("random_roam", normalized[1].id)
        assertTrue(normalized.single { it.id == "random_roam" }.enabled)
        assertEquals(1, normalized.count { it.id == "random_roam" })
    }

    @Test
    fun `disabled legacy random buttons migrate to a disabled roam button`() {
        val normalized = normalizeButtonConfigForIds(
            listOf(
                ReadBookButtonConfigItem("random_book_position", enabled = false),
                ReadBookButtonConfigItem("random_shelf_book", enabled = false),
            )
        )

        assertEquals(1, normalized.count { it.id == "random_roam" })
        assertTrue(normalized.single { it.id == "random_roam" }.enabled.not())
    }
}
