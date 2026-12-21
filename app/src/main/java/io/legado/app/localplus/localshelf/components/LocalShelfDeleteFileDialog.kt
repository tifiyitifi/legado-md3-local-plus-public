package io.legado.app.localplus.localshelf.components

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.legado.app.R
import io.legado.app.localplus.localshelf.domain.LocalShelfItem

/**
 * 彻底删除源文件的确认框。
 *
 * 这里会动磁盘文件，不能和“仅移除索引”共用文案；取消后一切保持不变。
 */
@Composable
fun LocalShelfDeleteFileDialog(
    target: LocalShelfItem?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (target == null) return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.localplus_local_shelf_delete_file_title)) },
        text = {
            Text(
                stringResource(
                    R.string.localplus_local_shelf_delete_file_message,
                    target.displayName,
                ),
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.localplus_local_shelf_delete_file_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}
