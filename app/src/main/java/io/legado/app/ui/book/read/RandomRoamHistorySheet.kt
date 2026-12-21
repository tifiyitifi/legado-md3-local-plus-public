package io.legado.app.ui.book.read

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.legado.app.R
import io.legado.app.feature.reader.core.random.RandomRoamStop
import io.legado.app.ui.theme.LegadoTheme
import io.legado.app.ui.widget.components.alert.AppAlertDialog
import io.legado.app.ui.widget.components.card.TextCard
import io.legado.app.ui.widget.components.modalBottomSheet.AppModalBottomSheet
import io.legado.app.ui.widget.components.modalBottomSheet.SheetAction
import io.legado.app.ui.widget.components.text.AppText
import kotlinx.collections.immutable.ImmutableList

/**
 * 随机历史列表。
 *
 * 队列顺序是「旧 → 新」，和「上一个/下一个」的方向一致：往上翻是更早的随机，往下翻是更晚的。
 * 打开时自动滚到当前条目；点条目直接跳过去，跳完关闭本 Sheet，让浮窗继续留在阅读页上。
 */
@Composable
internal fun RandomRoamHistorySheet(
    visible: Boolean,
    entries: ImmutableList<RandomRoamStop>,
    cursor: Int,
    currentBookUrl: String?,
    busy: Boolean,
    onDismiss: () -> Unit,
    onJump: (Int) -> Unit,
    onClear: () -> Unit,
) {
    var confirmClear by remember { mutableStateOf(false) }
    LaunchedEffect(visible) {
        if (!visible) confirmClear = false
    }
    AppModalBottomSheet(
        show = visible,
        onDismissRequest = onDismiss,
        title = stringResource(R.string.random_roam_history_title),
        endSheetAction = SheetAction(
            icon = Icons.Outlined.DeleteSweep,
            contentDescription = stringResource(R.string.random_roam_clear_history),
            enabled = entries.isNotEmpty() && !busy,
            onClick = { confirmClear = true },
        ),
    ) {
        if (entries.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 32.dp),
                contentAlignment = Alignment.Center,
            ) {
                AppText(
                    text = stringResource(R.string.random_roam_history_empty),
                    style = LegadoTheme.typography.bodyMedium,
                    color = LegadoTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            val listState = rememberLazyListState()
            LaunchedEffect(visible, cursor) {
                if (visible && cursor in entries.indices) {
                    listState.scrollToItem(cursor)
                }
            }
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 8.dp),
            ) {
                itemsIndexed(
                    items = entries,
                    key = { index, stop ->
                        "${index}_${stop.bookUrl}_${stop.chapterIndex}_${stop.chapterPos}"
                    },
                ) { index, stop ->
                    RandomRoamHistoryRow(
                        index = index,
                        stop = stop,
                        selected = index == cursor,
                        currentBookUrl = currentBookUrl,
                        onClick = { onJump(index) },
                    )
                }
            }
        }
    }

    AppAlertDialog(
        show = confirmClear,
        onDismissRequest = { confirmClear = false },
        title = stringResource(R.string.random_roam_clear_history),
        text = stringResource(R.string.random_roam_clear_history_confirm),
        confirmText = stringResource(R.string.random_roam_clear_history),
        onConfirm = {
            confirmClear = false
            onClear()
        },
        dismissText = stringResource(R.string.cancel),
        onDismiss = { confirmClear = false },
    )
}

@Composable
private fun RandomRoamHistoryRow(
    index: Int,
    stop: RandomRoamStop,
    selected: Boolean,
    currentBookUrl: String?,
    onClick: () -> Unit,
) {
    val containerColor = if (selected) {
        LegadoTheme.colorScheme.secondaryContainer
    } else {
        LegadoTheme.colorScheme.surfaceContainerLow
    }
    val titleColor = if (selected) {
        LegadoTheme.colorScheme.onSecondaryContainer
    } else {
        LegadoTheme.colorScheme.onSurface
    }
    val supportingColor = if (selected) {
        LegadoTheme.colorScheme.onSecondaryContainer
    } else {
        LegadoTheme.colorScheme.onSurfaceVariant
    }
    val badgeColor = if (selected) {
        LegadoTheme.colorScheme.primary
    } else {
        LegadoTheme.colorScheme.surfaceContainerHighest
    }
    val badgeContentColor = if (selected) {
        LegadoTheme.colorScheme.onPrimary
    } else {
        LegadoTheme.colorScheme.onSurfaceVariant
    }
    val progress = if (stop.bookUrl != currentBookUrl && stop.bookName.isNotBlank()) {
        stringResource(R.string.random_roam_history_book_percent, stop.bookName, stop.percent)
    } else {
        stringResource(R.string.random_roam_percent, stop.percent)
    }
    val relativeTime = remember(stop.createdAt) {
        DateUtils.getRelativeTimeSpanString(
            stop.createdAt,
            System.currentTimeMillis(),
            DateUtils.MINUTE_IN_MILLIS,
            DateUtils.FORMAT_ABBREV_RELATIVE,
        ).toString()
    }
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(badgeColor),
                contentAlignment = Alignment.Center,
            ) {
                AppText(
                    text = "${index + 1}",
                    style = LegadoTheme.typography.labelSmallEmphasized,
                    color = badgeContentColor,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                AppText(
                    text = stop.displayTitle(),
                    style = LegadoTheme.typography.titleSmall,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                AppText(
                    text = "$progress · $relativeTime",
                    style = LegadoTheme.typography.labelSmall,
                    color = supportingColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (selected) {
                Spacer(Modifier.width(8.dp))
                TextCard(
                    text = stringResource(R.string.random_roam_current),
                    backgroundColor = badgeColor,
                    contentColor = badgeContentColor,
                )
            }
        }
    }
}
