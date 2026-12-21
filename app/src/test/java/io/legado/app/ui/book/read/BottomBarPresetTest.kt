package io.legado.app.ui.book.read

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BottomBarPresetTest {

    @Test
    fun `blank stored config matches the default v3 preset`() {
        // 与 ReadButtonConfigDelegate.loadButtonConfig 的空配置分支同形：
        // 整个按钮池按池顺序落盘，启用项是默认集合。
        val items = ReadMenuActionIds.map { id ->
            ReadBookButtonConfigItem(id, enabled = id in DefaultBottomBarEnabledIds)
        }

        val enabledIds = enabledBottomBarIds(items)

        assertEquals(DefaultBottomBarEnabledIds, enabledIds)
        assertEquals(
            BuiltInBottomBarPreset.V3,
            (matchBottomBarPreset(
                enabledIds,
                ChapterNavPlacement.Catalog,
                DefaultProgressSlotIds,
            ) as BottomBarPresetMatch.BuiltIn).preset,
        )
    }

    @Test
    fun `classic ids with inline arrows still match v1`() {
        val match = matchBottomBarPreset(
            enabledIds = ClassicBottomBarEnabledIds,
            chapterNav = ChapterNavPlacement.Inline,
            progressSlotIds = emptyList(),
            savedPresets = emptyList(),
        )

        assertEquals(
            BuiltInBottomBarPreset.V1,
            (match as BottomBarPresetMatch.BuiltIn).preset,
        )
    }

    @Test
    fun `classic ids with catalog arrows select v2`() {
        val match = matchBottomBarPreset(
            enabledIds = ClassicBottomBarEnabledIds,
            chapterNav = ChapterNavPlacement.Catalog,
            progressSlotIds = emptyList(),
            savedPresets = emptyList(),
        )

        assertEquals(
            BuiltInBottomBarPreset.V2,
            (match as BottomBarPresetMatch.BuiltIn).preset,
        )
    }

    @Test
    fun `any button change falls back to custom`() {
        val changed = DefaultBottomBarEnabledIds + "addBookmark"

        assertNull(
            matchBottomBarPreset(changed, ChapterNavPlacement.Inline, emptyList())
        )
        assertNull(
            matchBottomBarPreset(
                DefaultBottomBarEnabledIds,
                ChapterNavPlacement.Hidden,
                DefaultProgressSlotIds,
            )
        )
    }

    @Test
    fun `moving the docked setting back to the icon row makes the layout custom`() {
        // 同一套图标行，但设置不再停靠 → 与 v3 不同
        assertNull(
            matchBottomBarPreset(
                enabledIds = DefaultBottomBarEnabledIds,
                chapterNav = ChapterNavPlacement.Catalog,
                progressSlotIds = emptyList(),
            )
        )
    }

    @Test
    fun `enabled order is what identifies a preset`() {
        val reversed = DefaultBottomBarEnabledIds.reversed()
        val items = buttonConfigForEnabledIds(reversed)

        assertEquals(reversed, enabledBottomBarIds(items))
        assertNull(
            matchBottomBarPreset(
                reversed,
                ChapterNavPlacement.Inline,
                DefaultProgressSlotIds,
            )
        )
    }

    @Test
    fun `random roam and merged manage are part of the default layout`() {
        val items = buttonConfigForEnabledIds(DefaultBottomBarEnabledIds)

        assertTrue(items.single { it.id == "random_roam" }.enabled)
        assertTrue(items.single { it.id == "book_manage" }.enabled)
        assertTrue(items.single { it.id == "setting" }.enabled.not())
        assertTrue(
            items.none { it.id == "random_book_position" || it.id == "random_shelf_book" }
        )
    }

    @Test
    fun `legacy random buttons in a saved preset merge into random roam`() {
        val normalized = normalizeSavedPresets(
            listOf(
                SavedBottomBarPreset(
                    id = "p1",
                    enabledIds = listOf("search", "random_book_position", "random_shelf_book"),
                )
            )
        )

        assertEquals(listOf("search", "random_roam"), normalized.single().enabledIds)
    }

    @Test
    fun `applying a preset keeps unknown buttons disabled at the end`() {
        val items = buttonConfigForEnabledIds(listOf("search", "catalog"))

        assertEquals(listOf("search", "catalog"), enabledBottomBarIds(items))
        assertEquals(
            ReadMenuActionIds.size,
            items.size,
        )
        assertTrue(items.drop(2).none { it.enabled })
    }

    @Test
    fun `saved preset is matched after the built-ins`() {
        val saved = SavedBottomBarPreset(
            id = "p1",
            name = "Mine",
            chapterNavValue = ChapterNavPlacement.Catalog.value,
            enabledIds = listOf("search", "catalog"),
        )

        val match = matchBottomBarPreset(
            enabledIds = saved.enabledIds,
            chapterNav = ChapterNavPlacement.Catalog,
            progressSlotIds = emptyList(),
            savedPresets = listOf(saved),
        )

        assertEquals(saved, (match as BottomBarPresetMatch.Saved).preset)
    }

    @Test
    fun `preset pool round-trips through the stored payload`() {
        val presets = listOf(
            SavedBottomBarPreset(
                id = "p1",
                name = "Mine",
                chapterNavValue = ChapterNavPlacement.Catalog.value,
                enabledIds = listOf("search", "catalog"),
            ),
            SavedBottomBarPreset(
                id = "p2",
                name = "Mine 2",
                chapterNavValue = ChapterNavPlacement.Hidden.value,
                enabledIds = listOf("setting"),
            ),
        )

        val decoded = decodeBottomBarPresets(encodeBottomBarPresets(presets))

        assertEquals(presets, decoded)
    }

    @Test
    fun `malformed or unknown-version payload reads as empty`() {
        assertEquals(emptyList<SavedBottomBarPreset>(), decodeBottomBarPresets(null))
        assertEquals(emptyList<SavedBottomBarPreset>(), decodeBottomBarPresets(""))
        assertEquals(emptyList<SavedBottomBarPreset>(), decodeBottomBarPresets("not json"))
        assertEquals(
            emptyList<SavedBottomBarPreset>(),
            decodeBottomBarPresets("""{"version":99,"presets":[]}"""),
        )
    }

    @Test
    fun `normalization drops built-in ids, duplicates and unknown buttons`() {
        val normalized = normalizeSavedPresets(
            listOf(
                SavedBottomBarPreset("v1", "shadow", enabledIds = listOf("search")),
                SavedBottomBarPreset("p1", "  Mine  ", enabledIds = listOf("search", "search", "nope")),
                SavedBottomBarPreset("p1", "duplicate", enabledIds = listOf("catalog")),
                SavedBottomBarPreset(" ", "blank id", enabledIds = listOf("catalog")),
            )
        )

        assertEquals(1, normalized.size)
        val preset = normalized.single()
        assertEquals("p1", preset.id)
        assertEquals("Mine", preset.name)
        assertEquals(listOf("search"), preset.enabledIds)
    }

    @Test
    fun `unknown chapter nav value falls back to inline`() {
        assertEquals(
            ChapterNavPlacement.Inline,
            ChapterNavPlacement.fromValue("whatever"),
        )
    }

    @Test
    fun `legacy bottom nav value maps to catalog arrows`() {
        assertEquals(
            ChapterNavPlacement.Catalog,
            ChapterNavPlacement.fromValue("bottom"),
        )
        assertEquals(
            ChapterNavPlacement.Catalog,
            SavedBottomBarPreset(
                id = "p",
                chapterNavValue = "bottom",
            ).chapterNav,
        )
    }

    @Test
    fun `default preset uses the merged manage button and the progress slot`() {
        assertTrue(DefaultBottomBarEnabledIds.contains("book_manage"))
        assertTrue(DefaultBottomBarEnabledIds.contains("random_roam"))
        assertTrue(DefaultBottomBarEnabledIds.none { it == "remove_from_shelf" || it == "delete_book" })
        assertTrue(DefaultBottomBarEnabledIds.none { it == "auto_page" || it == "read_aloud" })
        assertEquals(listOf("setting"), DefaultProgressSlotIds)
    }
}
