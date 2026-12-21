package io.legado.app.localplus.localshelf.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.legado.app.R
import io.legado.app.localplus.localshelf.LocalShelfIntent
import io.legado.app.localplus.localshelf.LocalShelfUiState
import io.legado.app.localplus.localshelf.domain.LocalShelfMode
import io.legado.app.localplus.localshelf.domain.LocalShelfSort
import io.legado.app.ui.theme.LegadoTheme
import io.legado.app.ui.widget.components.divider.PillHeaderDivider
import io.legado.app.ui.widget.components.settingItem.CompactDropdownSettingItem
import io.legado.app.ui.widget.components.settingItem.CompactSwitchSettingItem

/**
 * 「本地书库」标签在布局设置面板里的专属分节：视图、筛选与排序。
 *
 * 这些值原本散落在更多菜单里，各自是一条独立动作；收进面板后同一时刻只有一组选择，
 * 菜单只保留来源、扫描、清理和帮助等真正的动作。视图决定内容组织（书籍/文件夹/路径），
 * 与下面的网格/列表布局是两个维度，因此分节展示而不是合成一个下拉。
 */
@Composable
fun LocalShelfConfigSection(
    state: LocalShelfUiState,
    onIntent: (LocalShelfIntent) -> Unit,
) {
    PillHeaderDivider(title = stringResource(R.string.view))

    CompactDropdownSettingItem(
        title = stringResource(R.string.localplus_local_shelf_view_mode),
        selectedValue = state.mode.name,
        displayEntries = arrayOf(
            stringResource(R.string.localplus_local_shelf_view_books),
            stringResource(R.string.localplus_local_shelf_view_folders),
            stringResource(R.string.localplus_local_shelf_view_path),
        ),
        entryValues = arrayOf(
            LocalShelfMode.BOOKS.name,
            LocalShelfMode.DIRS.name,
            LocalShelfMode.PATH.name,
        ),
        onValueChange = { value ->
            LocalShelfMode.values().firstOrNull { it.name == value }?.let { mode ->
                onIntent(LocalShelfIntent.SetMode(mode))
            }
        },
    )

    // 「显示文件夹」只影响书籍视图：文件夹/路径视图本来就以目录为骨架。
    if (state.mode == LocalShelfMode.BOOKS) {
        CompactSwitchSettingItem(
            title = stringResource(R.string.localplus_local_shelf_show_folders),
            checked = state.showFolders,
            color = LegadoTheme.colorScheme.surface,
            onCheckedChange = { onIntent(LocalShelfIntent.SetShowFolders(it)) },
        )
    }

    // 「包含子目录」只在路径视图生效：其它视图由查询本身决定层级。
    if (state.mode == LocalShelfMode.PATH) {
        CompactSwitchSettingItem(
            title = stringResource(R.string.localplus_local_shelf_include_subdirs),
            checked = state.includeSubdirs,
            color = LegadoTheme.colorScheme.surface,
            onCheckedChange = { onIntent(LocalShelfIntent.SetIncludeSubdirs(it)) },
        )
    }

    CompactSwitchSettingItem(
        title = stringResource(R.string.localplus_local_shelf_show_missing),
        checked = state.includeMissing,
        color = LegadoTheme.colorScheme.surface,
        onCheckedChange = { onIntent(LocalShelfIntent.SetIncludeMissing(it)) },
    )

    PillHeaderDivider(title = stringResource(R.string.sort))

    CompactDropdownSettingItem(
        title = stringResource(R.string.sort),
        selectedValue = state.sort.name,
        displayEntries = arrayOf(
            stringResource(R.string.localplus_local_shelf_sort_name),
            stringResource(R.string.localplus_local_shelf_sort_size),
            stringResource(R.string.localplus_local_shelf_sort_time),
        ),
        entryValues = arrayOf(
            LocalShelfSort.NAME.name,
            LocalShelfSort.SIZE.name,
            LocalShelfSort.MODIFIED.name,
        ),
        onValueChange = { value ->
            LocalShelfSort.values().firstOrNull { it.name == value }?.let { sort ->
                onIntent(LocalShelfIntent.SetSort(sort, state.sortDescending))
            }
        },
    )

    CompactSwitchSettingItem(
        title = stringResource(R.string.localplus_local_shelf_sort_descending),
        checked = state.sortDescending,
        color = LegadoTheme.colorScheme.surface,
        onCheckedChange = { descending ->
            onIntent(LocalShelfIntent.SetSort(state.sort, descending))
        },
    )
}
