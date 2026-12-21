package io.legado.app.localplus.localshelf.components

import android.content.ClipData
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.legado.app.R
import io.legado.app.localplus.localshelf.data.LocalShelfSaf
import io.legado.app.localplus.localshelf.domain.LocalEntryKind
import io.legado.app.localplus.localshelf.domain.LocalShelfActions
import io.legado.app.localplus.localshelf.domain.LocalShelfItem
import io.legado.app.ui.widget.components.modalBottomSheet.AppModalBottomSheet
import kotlinx.coroutines.launch

/**
 * 条目长按操作面板。
 *
 * 只放「不能靠单击完成」的动作：加入书架但不开书、失效条目重新定位、删除索引、把目录当漫画打开。
 * 打开书籍本身仍是单击，避免面板变成第二套主入口。
 */
@Composable
fun LocalShelfItemActionSheet(
    item: LocalShelfItem?,
    onDismiss: () -> Unit,
    onOpenAsManga: (LocalShelfItem) -> Unit,
    onAddToShelf: (LocalShelfItem) -> Unit,
    onOpenWith: (LocalShelfItem) -> Unit,
    onRelink: (LocalShelfItem) -> Unit,
    onRemoveFromShelf: (LocalShelfItem) -> Unit,
    onRemoveEntry: (LocalShelfItem) -> Unit,
    onDeleteFile: (LocalShelfItem) -> Unit,
) {
    AppModalBottomSheet(
        show = item != null,
        onDismissRequest = onDismiss,
        title = item?.displayName,
    ) {
        val clipboardManager = LocalClipboard.current
        val clipboardScope = rememberCoroutineScope()
        val current = item ?: return@AppModalBottomSheet
        val kind = current.kind
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
        ) {
            // 同名条目靠路径区分，这里给出完整位置并允许复制；打开书籍仍是单击，不占动作位。
            val location = LocalShelfSaf.readablePath(current.sourceRoot, current.path)
            if (location.isNotBlank()) {
                Text(
                    text = location,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .clickable(
                            onClickLabel = stringResource(R.string.copy_text),
                        ) {
                            clipboardScope.launch {
                                clipboardManager.setClipEntry(
                                    ClipEntry(ClipData.newPlainText("path", location))
                                )
                            }
                        },
                )
            }
            if (kind == LocalEntryKind.DIR || kind == LocalEntryKind.MANGA_DIR) {
                ActionRow(
                    label = stringResource(R.string.localplus_local_shelf_open_as_manga),
                ) { onOpenAsManga(current) }
            }
            if (kind != LocalEntryKind.DIR && kind != LocalEntryKind.SOURCE) {
                if (LocalShelfActions.canOpenWith(kind)) {
                    ActionRow(
                        label = stringResource(R.string.localplus_local_shelf_open_with),
                    ) { onOpenWith(current) }
                }
                if (!current.isPresent) {
                    ActionRow(
                        label = stringResource(R.string.localplus_local_shelf_relocate),
                    ) { onRelink(current) }
                }
                if (LocalShelfActions.canAddToShelf(kind, hasBook = current.book != null)) {
                    ActionRow(
                        label = stringResource(R.string.localplus_local_shelf_add_to_shelf),
                    ) { onAddToShelf(current) }
                }
                if (current.book != null) {
                    ActionRow(
                        label = stringResource(R.string.localplus_local_shelf_remove_from_shelf),
                    ) { onRemoveFromShelf(current) }
                }
                ActionRow(
                    label = stringResource(R.string.localplus_local_shelf_remove_from_library),
                ) { onRemoveEntry(current) }
                if (LocalShelfActions.canDeleteFile(kind)) {
                    ActionRow(
                        label = stringResource(R.string.localplus_local_shelf_delete_file),
                    ) { onDeleteFile(current) }
                }
            }
            ActionRow(label = stringResource(R.string.localplus_local_shelf_close)) { onDismiss() }
        }
    }
}

@Composable
private fun ActionRow(
    label: String,
    onClick: () -> Unit,
) {
    TextButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = label,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
