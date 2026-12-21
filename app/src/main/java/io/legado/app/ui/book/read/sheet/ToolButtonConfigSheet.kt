package io.legado.app.ui.book.read.sheet

import androidx.compose.runtime.Composable
import io.legado.app.ui.book.read.ChapterNavPlacement
import io.legado.app.ui.book.read.ReadBookButtonConfigItem
import io.legado.app.ui.book.read.ReadBookIntent
import io.legado.app.ui.book.read.SavedBottomBarPreset

@Composable
fun ToolButtonConfigSheet(
    show: Boolean,
    items: List<ReadBookButtonConfigItem>,
    customIcons: Map<String, String>,
    chapterNav: ChapterNavPlacement,
    progressSlotIds: List<String>,
    presets: List<SavedBottomBarPreset>,
    onDismissRequest: () -> Unit,
    onIntent: (ReadBookIntent) -> Unit,
) {
    BottomBarConfigSheet(
        show = show,
        items = items,
        customIcons = customIcons,
        chapterNav = chapterNav,
        progressSlotIds = progressSlotIds,
        presets = presets,
        onDismissRequest = onDismissRequest,
        onIntent = onIntent,
    )
}
