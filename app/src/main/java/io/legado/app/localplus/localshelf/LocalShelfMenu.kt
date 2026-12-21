package io.legado.app.localplus.localshelf

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.legado.app.R
import io.legado.app.ui.widget.components.menu.AppAction
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

/**
 * 「本地书库」标签的更多菜单。
 *
 * 只保留动作型条目：视图、筛选与排序已经收进「布局设置」面板，这里不再重复入口。
 * 动作 ID 统一带 `local_shelf_` 前缀，避免和书架原有菜单项冲突；处理逻辑保持纯函数，
 * 由 [io.legado.app.ui.main.bookshelf.BookshelfScreen] 在本地标签下优先分发。
 */
object LocalShelfMenuIds {
    const val ADD_SOURCE = "local_shelf_add_source"
    const val SOURCES = "local_shelf_sources"
    const val LOG = "local_shelf_log"
    const val RESCAN = "local_shelf_rescan"
    const val RESCAN_ALL = "local_shelf_rescan_all"
    const val CLEANUP_MISSING = "local_shelf_cleanup_missing"
    const val HELP = "local_shelf_help"
}

@Composable
fun localShelfMenuActions(state: LocalShelfUiState): ImmutableList<AppAction> {
    val rescanSourceId = state.currentSourceId
        ?: state.sources.singleOrNull { it.enabled }?.id
    return buildList {
        add(
            AppAction(
                id = LocalShelfMenuIds.ADD_SOURCE,
                label = stringResource(R.string.localplus_local_shelf_add),
                icon = Icons.Default.CreateNewFolder,
            )
        )
        add(
            AppAction(
                id = LocalShelfMenuIds.SOURCES,
                label = stringResource(R.string.localplus_local_shelf_sources),
                icon = Icons.Default.FolderOpen,
            )
        )
        add(
            AppAction(
                id = LocalShelfMenuIds.RESCAN,
                label = stringResource(R.string.localplus_local_shelf_rescan),
                enabled = rescanSourceId != null,
                dividerBefore = true,
                icon = Icons.Default.Refresh,
            )
        )
        add(
            AppAction(
                id = LocalShelfMenuIds.RESCAN_ALL,
                label = stringResource(R.string.localplus_local_shelf_rescan_all),
                enabled = state.enabledSourceCount > 0,
                icon = Icons.Default.Refresh,
            )
        )
        add(
            AppAction(
                id = LocalShelfMenuIds.CLEANUP_MISSING,
                label = stringResource(R.string.localplus_local_shelf_cleanup_missing),
                icon = Icons.Default.Delete,
            )
        )
        add(
            AppAction(
                id = LocalShelfMenuIds.LOG,
                label = stringResource(R.string.log),
                icon = Icons.Default.History,
            )
        )
        add(
            AppAction(
                id = LocalShelfMenuIds.HELP,
                label = stringResource(R.string.localplus_local_shelf_help_open),
                dividerBefore = true,
                icon = Icons.Default.Info,
            )
        )
    }.toImmutableList()
}

fun handleLocalShelfMenuAction(
    id: String,
    state: LocalShelfUiState,
    onIntent: (LocalShelfIntent) -> Unit,
    onOpenLog: () -> Unit,
): Boolean = when (id) {
    LocalShelfMenuIds.ADD_SOURCE -> {
        onIntent(LocalShelfIntent.ShowAddDialog(true))
        true
    }

    LocalShelfMenuIds.SOURCES -> {
        onIntent(LocalShelfIntent.ShowSourcesSheet(true))
        true
    }

    LocalShelfMenuIds.LOG -> {
        onOpenLog()
        true
    }

    LocalShelfMenuIds.RESCAN -> {
        (state.currentSourceId ?: state.sources.singleOrNull { it.enabled }?.id)
            ?.let { onIntent(LocalShelfIntent.RescanSource(it)) }
        true
    }

    LocalShelfMenuIds.RESCAN_ALL -> {
        onIntent(LocalShelfIntent.ScanAllSources)
        true
    }

    LocalShelfMenuIds.CLEANUP_MISSING -> {
        onIntent(LocalShelfIntent.RequestCleanupMissing)
        true
    }

    LocalShelfMenuIds.HELP -> {
        onIntent(LocalShelfIntent.ShowHelp(true))
        true
    }

    else -> false
}
