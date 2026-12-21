package io.legado.app.ui.book.read

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector
import io.legado.app.R
import io.legado.app.data.entities.Book
import io.legado.app.feature.reader.core.random.RandomRoamPadAction
import io.legado.app.feature.reader.core.random.RandomRoamScope
import io.legado.app.feature.reader.core.random.RandomRoamStop

/** 浮窗动作在编辑器里的展示信息。 */
@Immutable
internal data class RandomRoamPadActionInfo(
    val action: RandomRoamPadAction,
    val icon: ImageVector,
    val label: String,
    val subtitle: String? = null,
)

/** 浮窗动作在运行时的点击定义。 */
internal data class RandomRoamPadActionDef(
    val icon: ImageVector,
    val label: String,
    val contentDescription: String,
    val enabled: Boolean,
    val active: Boolean = false,
    val onClick: () -> Unit,
    /** 阅读菜单动作的长按二级入口（目前仅朗读设置）。 */
    val onLongClick: (() -> Unit)? = null,
    val longClickLabel: String? = null,
)

/**
 * 浮窗可用的阅读菜单动作。
 *
 * 只筛一小批适合放在浮窗里的动作；全部按钮池会带来长按二级菜单和更多书型分支，
 * 当前产品需求用不到。
 */
internal val RandomRoamPadReaderMenuIds = listOf(
    "delete_book",
    "remove_from_shelf",
    "catalog",
    "search",
    "theme",
    "addBookmark",
    "setting",
    "prev_chapter",
    "next_chapter",
    "auto_page",
    "read_aloud",
)

internal fun randomRoamScopeLabel(context: Context, scope: RandomRoamScope): String =
    context.getString(
        when (scope) {
            RandomRoamScope.Bookshelf -> R.string.random_roam_shelf
            RandomRoamScope.LocalShelf -> R.string.random_roam_local
            RandomRoamScope.LocalAndBookshelf -> R.string.random_roam_combined
            is RandomRoamScope.LocalDirectory -> R.string.random_roam_directory
        },
    )

/** 无障碍描述用的范围文案；目录范围带上抓取时的可读路径。 */
internal fun randomRoamScopeDescription(context: Context, scope: RandomRoamScope): String =
    when (scope) {
        is RandomRoamScope.LocalDirectory -> {
            val path = scope.displayPath.ifBlank { scope.path }
            if (path.isBlank()) {
                context.getString(R.string.random_roam_directory)
            } else {
                context.getString(R.string.random_roam_directory_with_path, path)
            }
        }

        else -> randomRoamScopeLabel(context, scope)
    }

internal fun RandomRoamStop.displayTitle(context: Context): String =
    chapterTitle.ifBlank {
        context.getString(R.string.random_roam_chapter_format, chapterIndex + 1)
    }

/** 编辑器里的完整动作目录；阅读菜单动作只保留精选池。 */
internal fun buildRandomRoamPadActionCatalog(
    context: Context,
    readerState: ReadBookUiState,
    eyeProtectionActive: Boolean,
    scope: RandomRoamScope,
): List<RandomRoamPadActionInfo> {
    val menuDefs = buildAllReadMenuActionDefs(
        context = context,
        state = readerState,
        eyeProtectionActive = eyeProtectionActive,
        onIntent = {},
    )
    val builtIns = listOf(
        RandomRoamPadActionInfo(
            action = RandomRoamPadAction.ThisBook,
            icon = Icons.Default.Casino,
            label = context.getString(R.string.random_roam_book),
        ),
        RandomRoamPadActionInfo(
            action = RandomRoamPadAction.ShelfRandom,
            icon = Icons.Default.CollectionsBookmark,
            label = randomRoamScopeLabel(context, scope),
        ),
        RandomRoamPadActionInfo(
            action = RandomRoamPadAction.Close,
            icon = Icons.Default.Close,
            label = context.getString(R.string.random_roam_close),
        ),
        RandomRoamPadActionInfo(
            action = RandomRoamPadAction.Previous,
            icon = Icons.AutoMirrored.Filled.ArrowBack,
            label = context.getString(R.string.random_roam_previous),
        ),
        RandomRoamPadActionInfo(
            action = RandomRoamPadAction.Next,
            icon = Icons.AutoMirrored.Filled.ArrowForward,
            label = context.getString(R.string.random_roam_next),
        ),
        RandomRoamPadActionInfo(
            action = RandomRoamPadAction.History,
            icon = Icons.Default.History,
            label = context.getString(R.string.random_roam_history),
        ),
        RandomRoamPadActionInfo(
            action = RandomRoamPadAction.Settings,
            icon = Icons.Default.Settings,
            label = context.getString(R.string.random_roam_settings),
        ),
        RandomRoamPadActionInfo(
            action = RandomRoamPadAction.Scope,
            icon = Icons.Default.Tune,
            label = context.getString(R.string.random_roam_scope),
        ),
        RandomRoamPadActionInfo(
            action = RandomRoamPadAction.DirectBlock,
            icon = Icons.Default.VisibilityOff,
            label = context.getString(R.string.random_roam_manual_fade),
        ),
    )
    val menus = RandomRoamPadReaderMenuIds.mapNotNull { id ->
        val def = menuDefs[id] ?: return@mapNotNull null
        RandomRoamPadActionInfo(
            action = RandomRoamPadAction.ReaderMenu(id),
            icon = def.icon,
            label = def.label,
            subtitle = readMenuActionScopeLabelRes(id)?.let(context::getString),
        )
    }
    return builtIns + menus
}

/** 运行时动作表：内置动作与阅读菜单动作统一成同一份点击定义。 */
internal fun buildRandomRoamPadActionDefs(
    context: Context,
    readerState: ReadBookUiState,
    eyeProtectionActive: Boolean,
    roamState: RandomRoamUiState,
    book: Book?,
    onIntent: (ReadBookIntent) -> Unit,
    onClose: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenScope: () -> Unit,
    onDirectBlock: () -> Unit,
): Map<RandomRoamPadAction, RandomRoamPadActionDef> {
    val menuDefs = buildAllReadMenuActionDefs(
        context = context,
        state = readerState,
        eyeProtectionActive = eyeProtectionActive,
        onIntent = onIntent,
    )
    val shelfLabel = randomRoamScopeLabel(context, roamState.scope)
    val scopeDescription = randomRoamScopeDescription(context, roamState.scope)
    val previous = roamState.previous?.displayTitle(context)
    val next = roamState.next?.displayTitle(context)
    val canTraverse = roamState.canTraverse && !roamState.busy
    val bookScopeAvailable = book.supportsRandomInBook()
    val result = LinkedHashMap<RandomRoamPadAction, RandomRoamPadActionDef>()
    result[RandomRoamPadAction.ThisBook] = RandomRoamPadActionDef(
        icon = Icons.Default.Casino,
        label = context.getString(R.string.random_roam_book),
        contentDescription = context.getString(
            if (bookScopeAvailable) R.string.random_roam_book
            else R.string.random_roam_book_unsupported,
        ),
        enabled = bookScopeAvailable && !roamState.busy,
        onClick = { onIntent(ReadBookIntent.RandomJump(RandomJumpTarget.RoamBook)) },
    )
    result[RandomRoamPadAction.ShelfRandom] = RandomRoamPadActionDef(
        icon = Icons.Default.CollectionsBookmark,
        label = shelfLabel,
        contentDescription = scopeDescription,
        enabled = !roamState.busy,
        onClick = { onIntent(ReadBookIntent.RandomJump(RandomJumpTarget.RoamShelf)) },
    )
    result[RandomRoamPadAction.Close] = RandomRoamPadActionDef(
        icon = Icons.Default.Close,
        label = context.getString(R.string.random_roam_close),
        contentDescription = context.getString(R.string.random_roam_close),
        // 跳转中关闭会让跨书交接在目标页重新打开浮窗；忙时先禁用，等跳转结束。
        enabled = !roamState.busy,
        onClick = onClose,
    )
    result[RandomRoamPadAction.Previous] = RandomRoamPadActionDef(
        icon = Icons.AutoMirrored.Filled.ArrowBack,
        label = context.getString(R.string.random_roam_previous),
        contentDescription = if (previous != null) {
            context.getString(R.string.random_roam_previous_target, previous)
        } else {
            context.getString(R.string.random_roam_previous)
        },
        enabled = canTraverse,
        onClick = { onIntent(ReadBookIntent.RandomJump(RandomJumpTarget.RoamPrevious)) },
    )
    result[RandomRoamPadAction.Next] = RandomRoamPadActionDef(
        icon = Icons.AutoMirrored.Filled.ArrowForward,
        label = context.getString(R.string.random_roam_next),
        contentDescription = if (next != null) {
            context.getString(R.string.random_roam_next_target, next)
        } else {
            context.getString(R.string.random_roam_next)
        },
        enabled = canTraverse,
        onClick = { onIntent(ReadBookIntent.RandomJump(RandomJumpTarget.RoamNext)) },
    )
    result[RandomRoamPadAction.History] = RandomRoamPadActionDef(
        icon = Icons.Default.History,
        label = context.getString(R.string.random_roam_history),
        contentDescription = context.getString(
            R.string.random_roam_history_count,
            roamState.entries.size,
        ),
        enabled = !roamState.busy,
        onClick = onOpenHistory,
    )
    result[RandomRoamPadAction.Settings] = RandomRoamPadActionDef(
        icon = Icons.Default.Settings,
        label = context.getString(R.string.random_roam_settings),
        contentDescription = context.getString(R.string.random_roam_settings),
        enabled = !roamState.busy,
        onClick = onOpenSettings,
    )
    result[RandomRoamPadAction.Scope] = RandomRoamPadActionDef(
        icon = Icons.Default.Tune,
        label = context.getString(R.string.random_roam_scope),
        contentDescription = context.getString(R.string.random_roam_scope_current, scopeDescription),
        enabled = !roamState.busy,
        onClick = onOpenScope,
    )
    result[RandomRoamPadAction.DirectBlock] = RandomRoamPadActionDef(
        icon = Icons.Default.VisibilityOff,
        label = context.getString(R.string.random_roam_manual_fade),
        contentDescription = context.getString(R.string.random_roam_manual_fade),
        enabled = true,
        onClick = onDirectBlock,
    )
    RandomRoamPadReaderMenuIds.forEach { id ->
        val def = menuDefs[id] ?: return@forEach
        result[RandomRoamPadAction.ReaderMenu(id)] = RandomRoamPadActionDef(
            icon = def.icon,
            label = def.label,
            contentDescription = def.label,
            enabled = def.applicable && !roamState.busy,
            active = def.isActive,
            onClick = def.onClick,
            onLongClick = def.onLongClick,
            longClickLabel = def.onLongClick?.let {
                context.getString(R.string.random_roam_long_press_read_aloud)
            },
        )
    }
    return result
}
