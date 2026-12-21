package io.legado.app.localplus.localshelf.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Spacer
import io.legado.app.R
import io.legado.app.localplus.localshelf.domain.LocalShelfItem
import io.legado.app.ui.widget.components.modalBottomSheet.AppModalBottomSheet

/**
 * 可折叠的本地书库机制说明。
 *
 * 空状态默认展开，管理页/帮助弹层默认收起；同一组件复用，避免两处文案漂移。
 */
@Composable
fun LocalShelfMechanismHelp(
    initiallyExpanded: Boolean,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
    val expandedLabel = stringResource(R.string.localplus_local_shelf_help_expand)
    val collapsedLabel = stringResource(R.string.localplus_local_shelf_help_collapse)
    Column(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .semantics {
                    role = Role.Button
                    stateDescription = if (expanded) expandedLabel else collapsedLabel
                }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Default.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = stringResource(R.string.localplus_local_shelf_help_title),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(
                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HelpRow(R.string.localplus_local_shelf_help_read)
                HelpRow(R.string.localplus_local_shelf_help_index)
                HelpRow(R.string.localplus_local_shelf_help_remove)
                HelpRow(R.string.localplus_local_shelf_help_delete)
                HelpRow(R.string.localplus_local_shelf_help_archive)
                HelpRow(R.string.localplus_local_shelf_help_scan)
                HelpRow(R.string.localplus_local_shelf_help_known_issues)
            }
        }
    }
}

@Composable
private fun HelpRow(textRes: Int) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "•",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = stringResource(textRes),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun LocalShelfMechanismHelpSheet(
    show: Boolean,
    onDismiss: () -> Unit,
) {
    AppModalBottomSheet(
        show = show,
        onDismissRequest = onDismiss,
        title = stringResource(R.string.localplus_local_shelf_help_title),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            LocalShelfMechanismHelp(initiallyExpanded = true)
            Spacer(modifier = Modifier.height(8.dp))
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.End),
            ) {
                Text(stringResource(R.string.localplus_local_shelf_close))
            }
        }
    }
}

/**
 * 移除确认。只描述记录层的影响，明确不会删除原文件。
 */
@Composable
fun LocalShelfRemoveEntryDialog(
    item: LocalShelfItem?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (item == null) return
    val name = item.displayName.ifBlank { item.name }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.localplus_local_shelf_remove_title, name)) },
        text = {
            Text(
                stringResource(
                    if (item.book != null) {
                        R.string.localplus_local_shelf_remove_message_with_book
                    } else {
                        R.string.localplus_local_shelf_remove_message
                    }
                )
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.localplus_local_shelf_remove_from_library))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.localplus_local_shelf_cancel))
            }
        },
    )
}
