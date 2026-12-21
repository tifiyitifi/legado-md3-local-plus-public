package io.legado.app.localplus.localshelf.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.legado.app.R
import io.legado.app.localplus.localshelf.domain.LocalScanStatus
import io.legado.app.localplus.localshelf.domain.LocalShelfErrorText
import io.legado.app.localplus.localshelf.domain.LocalShelfSourceUi
import io.legado.app.ui.widget.components.modalBottomSheet.AppModalBottomSheet
import kotlinx.collections.immutable.ImmutableList

@Composable
fun LocalShelfSourcesSheet(
    show: Boolean,
    sources: ImmutableList<LocalShelfSourceUi>,
    onDismiss: () -> Unit,
    onToggleEnabled: (String, Boolean) -> Unit,
    onToggleRecursive: (String, Boolean) -> Unit,
    onRescan: (String) -> Unit,
    onRelink: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    val enabledLabel = stringResource(R.string.localplus_local_shelf_enabled)
    val recursiveLabel = stringResource(R.string.localplus_local_shelf_recursive)
    AppModalBottomSheet(
        show = show,
        onDismissRequest = onDismiss,
        title = stringResource(R.string.localplus_local_shelf_sources),
    ) {
        LazyColumn(modifier = Modifier.fillMaxWidth()) {
            items(sources, key = { it.id }) { source ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = source.displayName.ifBlank { source.location },
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = source.location,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Switch(
                            checked = source.enabled,
                            onCheckedChange = { onToggleEnabled(source.id, it) },
                            modifier = Modifier.semantics {
                                contentDescription = enabledLabel + " " + source.displayName
                            },
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Checkbox(
                            checked = source.scanRecursive,
                            onCheckedChange = { onToggleRecursive(source.id, it) },
                            modifier = Modifier.semantics {
                                contentDescription = recursiveLabel + " " + source.displayName
                            },
                        )
                        Text(stringResource(R.string.localplus_local_shelf_recursive))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        TextButton(onClick = { onRescan(source.id) }) {
                            Text(stringResource(R.string.localplus_local_shelf_rescan))
                        }
                        TextButton(onClick = { onRelink(source.id) }) {
                            Text(stringResource(R.string.localplus_local_shelf_relink))
                        }
                        TextButton(onClick = { onRemove(source.id) }) {
                            Text(stringResource(R.string.localplus_local_shelf_remove))
                        }
                        Text(
                            text = statusText(source),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (source.status == LocalScanStatus.ERROR) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                HorizontalDivider()
            }
            item {
                LocalShelfMechanismHelp(
                    initiallyExpanded = false,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun statusText(source: LocalShelfSourceUi): String {
    val error = source.error
    val localizedError = if (!error.isNullOrBlank()) {
        val resId = LocalShelfErrorText.resourceOf(error)
        if (resId != null) stringResource(resId) else error
    } else {
        null
    }
    return when {
        localizedError != null ->
            stringResource(R.string.localplus_local_shelf_source_error, localizedError)

        source.status == LocalScanStatus.SCANNING ->
            stringResource(R.string.localplus_local_shelf_scanning, source.displayName)

        else -> stringResource(
            R.string.localplus_local_shelf_scan_progress,
            source.dirCount,
            source.bookCount,
        )
    }
}
