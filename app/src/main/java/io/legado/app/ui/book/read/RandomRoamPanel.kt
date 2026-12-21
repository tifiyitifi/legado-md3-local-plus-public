package io.legado.app.ui.book.read

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.legado.app.R
import io.legado.app.data.entities.Book
import io.legado.app.feature.reader.core.random.RandomRoamPadAppearance
import io.legado.app.feature.reader.core.random.RandomRoamPadLayout
import io.legado.app.feature.reader.core.random.RandomRoamScopeChoice
import io.legado.app.ui.widget.components.alert.AppAlertDialog
import kotlinx.coroutines.flow.StateFlow

/**
 * 随机漫游浮窗、历史 Sheet、设置 Sheet 和范围弹窗的宿主。
 *
 * 浮窗默认落在屏幕中心偏右下（top-left 在屏幕中心），可拖动；位置只在本进程内记住。
 * 历史/设置/范围弹窗打开时浮窗淡出，关闭后按原位淡入，避免两层浮层抢触摸。
 */
@Composable
internal fun RandomRoamPanel(
    state: RandomRoamUiState,
    book: Book?,
    readerState: ReadBookUiState,
    seekState: StateFlow<ReadSeekUiState>,
    eyeProtectionActive: Boolean,
    canShow: Boolean,
    onIntent: (ReadBookIntent) -> Unit,
    onClose: () -> Unit,
    onOpenHistory: () -> Unit,
    onCloseHistory: () -> Unit,
    onClearHistory: () -> Unit,
    onOpenSettings: () -> Unit,
    onCloseSettings: () -> Unit,
    onOpenScope: () -> Unit,
    onCloseScope: () -> Unit,
    onSelectScope: (RandomRoamScopeChoice) -> Unit,
    onSetPadLayout: (RandomRoamPadLayout) -> Unit,
    onSetPadAppearance: (RandomRoamPadAppearance) -> Unit,
    onPadPositionSettled: (Float, Float) -> Unit,
) {
    val padVisible = state.open &&
        canShow &&
        !state.historyOpen &&
        !state.settingsOpen &&
        !state.scopePickerOpen
    // 只在浮窗真正显示时收集翻页流；否则每次翻页都会重组整个面板宿主。
    val seek = if (padVisible) {
        seekState.collectAsStateWithLifecycle().value
    } else {
        ReadSeekUiState()
    }
    AnimatedVisibility(
        visible = padVisible,
        enter = fadeIn(tween(160)),
        exit = fadeOut(tween(120)),
        modifier = Modifier.fillMaxSize(),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(RandomRoamPadDefaults.Margin),
        ) {
            val freeWidth = (maxWidth - RandomRoamPadDefaults.Width).coerceAtLeast(0.dp)
            val freeHeight = (maxHeight - RandomRoamPadDefaults.Height).coerceAtLeast(0.dp)
            val defaultPosition = remember(freeWidth, freeHeight) {
                defaultPadPosition(maxWidth, maxHeight, freeWidth, freeHeight)
            }
            var position by remember(state.padX, state.padY, freeWidth, freeHeight) {
                mutableStateOf(
                    if (state.padX in 0f..1f && state.padY in 0f..1f) {
                        RandomRoamPadPosition(state.padX, state.padY)
                    } else {
                        defaultPosition
                    },
                )
            }
            LaunchedEffect(state.padX, state.padY, defaultPosition) {
                if (state.padX !in 0f..1f || state.padY !in 0f..1f) {
                    onPadPositionSettled(defaultPosition.x, defaultPosition.y)
                }
            }
            RandomRoamPad(
                state = state,
                book = book,
                readerState = readerState,
                seekState = seek,
                eyeProtectionActive = eyeProtectionActive,
                position = position,
                freeWidth = freeWidth,
                freeHeight = freeHeight,
                onPositionChange = { position = it },
                onPositionSettled = { settled ->
                    position = settled
                    onPadPositionSettled(settled.x, settled.y)
                },
                onIntent = onIntent,
                onClose = onClose,
                onOpenHistory = onOpenHistory,
                onOpenSettings = onOpenSettings,
                onOpenScope = onOpenScope,
                onResetPosition = {
                    position = defaultPosition
                    onPadPositionSettled(defaultPosition.x, defaultPosition.y)
                },
            )
        }
    }

    RandomRoamHistorySheet(
        visible = state.historyOpen,
        entries = state.entries,
        cursor = state.cursor,
        currentBookUrl = book?.bookUrl,
        busy = state.busy,
        onDismiss = onCloseHistory,
        onJump = { index ->
            onCloseHistory()
            onIntent(
                ReadBookIntent.RandomJump(
                    target = RandomJumpTarget.RoamJumpTo,
                    historyIndex = index,
                ),
            )
        },
        onClear = onClearHistory,
    )

    RandomRoamPadSettingsSheet(
        show = state.settingsOpen,
        layout = state.padLayout,
        appearance = state.padAppearance,
        scope = state.scope,
        scopeEnabled = !state.busy,
        readerState = readerState,
        book = book,
        bookDirectory = state.bookDirectory,
        bookDirectoryResolved = state.bookDirectoryResolved,
        onDismiss = onCloseSettings,
        onSaveLayout = onSetPadLayout,
        onSaveAppearance = onSetPadAppearance,
        onSelectScope = onSelectScope,
    )

    AppAlertDialog(
        show = state.scopePickerOpen,
        onDismissRequest = onCloseScope,
        title = stringResource(R.string.random_roam_scope_title),
        onDismiss = onCloseScope,
        content = {
            RandomRoamScopeOptions(
                current = state.scope,
                currentDirectory = state.bookDirectory,
                currentDirectoryResolved = state.bookDirectoryResolved,
                enabled = !state.busy,
                onSelect = { choice ->
                    onSelectScope(choice)
                    onCloseScope()
                },
            )
        },
    )
}

/** top-left 落在屏幕中心的归一化位置：浮窗占据右下象限，单手握持时所有格子都在拇指范围。 */
private fun defaultPadPosition(
    maxWidth: Dp,
    maxHeight: Dp,
    freeWidth: Dp,
    freeHeight: Dp,
): RandomRoamPadPosition {
    val x = if (freeWidth > 0.dp) {
        (maxWidth.value / 2f) / freeWidth.value
    } else {
        0f
    }
    val y = if (freeHeight > 0.dp) {
        (maxHeight.value / 2f) / freeHeight.value
    } else {
        0f
    }
    return RandomRoamPadPosition(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
}
