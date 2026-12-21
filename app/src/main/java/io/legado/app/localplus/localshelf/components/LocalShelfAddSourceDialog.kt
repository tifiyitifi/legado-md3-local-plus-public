package io.legado.app.localplus.localshelf.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.legado.app.R

@Composable
fun LocalShelfAddSourceDialog(
    show: Boolean,
    recursive: Boolean,
    onRecursiveChange: (Boolean) -> Unit,
    onPickFolder: () -> Unit,
    onAddPath: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    if (!show) return
    var path by remember(show) { mutableStateOf("") }
    val recursiveLabel = stringResource(R.string.localplus_local_shelf_recursive)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.localplus_local_shelf_add)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = path,
                    onValueChange = { path = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(stringResource(R.string.localplus_local_shelf_add_hint)) },
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = recursive,
                        onCheckedChange = onRecursiveChange,
                        modifier = Modifier.semantics { contentDescription = recursiveLabel },
                    )
                    Text(stringResource(R.string.localplus_local_shelf_recursive))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onPickFolder) {
                Text(stringResource(R.string.localplus_local_shelf_pick_folder))
            }
        },
        dismissButton = {
            Row {
                TextButton(
                    onClick = { onAddPath(path.trim()) },
                    enabled = path.isNotBlank(),
                ) {
                    Text(stringResource(R.string.localplus_local_shelf_add_path))
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.localplus_local_shelf_cancel))
                }
            }
        },
    )
}
