package io.legado.app.localplus.localshelf.components

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.legado.app.R

/**
 * 清理失效条目的确认框。
 *
 * 清理只删索引行，不删磁盘文件，也不删书籍记录；文案必须把这一点写清楚，
 * 因为用户在存储卡掉线后很容易误触。
 */
@Composable
fun LocalShelfCleanupDialog(
    show: Boolean,
    missingCount: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (!show) return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.localplus_local_shelf_cleanup_missing)) },
        text = {
            Text(stringResource(R.string.localplus_local_shelf_cleanup_confirm, missingCount))
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.delete))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}
