package io.legado.app.localplus.localshelf.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.legado.app.R
import io.legado.app.localplus.localshelf.LocalShelfArchiveChoice
import io.legado.app.ui.widget.components.modalBottomSheet.AppModalBottomSheet

/**
 * 多书压缩包的条目选择弹层。
 *
 * 状态由 ViewModel 的 [LocalShelfArchiveChoice] 持有；这里是纯展示与回调。
 */
@Composable
fun LocalShelfArchiveEntryDialog(
    choice: LocalShelfArchiveChoice?,
    onChoose: (LocalShelfArchiveChoice, String) -> Unit,
    onDismiss: () -> Unit,
) {
    val current = choice ?: return
    AppModalBottomSheet(
        show = true,
        onDismissRequest = onDismiss,
        title = stringResource(R.string.localplus_local_shelf_choose_archive_entry),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
        ) {
            items(current.names, key = { it }) { name ->
                TextButton(
                    onClick = { onChoose(current, name) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = name,
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
