package io.legado.app.localplus.localshelf

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.legado.app.R
import io.legado.app.domain.model.settings.BookshelfSettings
import io.legado.app.localplus.localshelf.components.LocalShelfAddSourceDialog
import io.legado.app.localplus.localshelf.components.LocalShelfArchiveEntryDialog
import io.legado.app.localplus.localshelf.components.LocalShelfMechanismHelpSheet
import io.legado.app.localplus.localshelf.components.LocalShelfSourcesSheet
import io.legado.app.localplus.localshelf.data.LocalShelfSaf
import io.legado.app.localplus.localshelf.domain.LocalEntryKind
import io.legado.app.localplus.localshelf.domain.LocalShelfItem
import io.legado.app.localplus.localshelf.domain.LocalSourceKind
import io.legado.app.utils.takePersistablePermissionSafely
import io.legado.app.utils.toastOnUi

/**
 * 书架「本地书库」标签的宿主：选择器、权限、效果和弹层都留在这里，
 * 浏览内容交给 [LocalShelfContent]，这样它和普通书架共享同一套布局与顶栏。
 */
@Composable
fun LocalShelfTabHost(
    viewModel: LocalShelfViewModel,
    settings: BookshelfSettings,
    contentPadding: PaddingValues,
    bottomOverlayPadding: Dp,
    gridState: LazyGridState,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var recursive by rememberSaveable { mutableStateOf(true) }
    var pendingRelinkId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingRelinkItem by remember { mutableStateOf<LocalShelfItem?>(null) }
    val currentRecursive by rememberUpdatedState(recursive)

    val pickRelinkFile = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        val item = pendingRelinkItem
        pendingRelinkItem = null
        if (uri != null && item != null) {
            uri.takePersistablePermissionSafely(context)
            viewModel.onIntent(LocalShelfIntent.RelinkEntryTo(item, uri.toString()))
        }
    }

    val pickRelinkFolder = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        val item = pendingRelinkItem
        pendingRelinkItem = null
        if (uri != null && item != null) {
            val treeUri = LocalShelfSaf.normalizeTreeUri(uri)
            treeUri.takePersistablePermissionSafely(context)
            viewModel.onIntent(LocalShelfIntent.RelinkEntryTo(item, treeUri.toString()))
        }
    }

    val selectFolder = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        // 先消费挂起意图：用户取消时也必须清空，否则下一次「添加源」会被误当成重定位。
        val target = LocalShelfPickerTarget.resolve(pendingRelinkId, uri != null)
        pendingRelinkId = null
        if (uri != null) {
            uri.takePersistablePermissionSafely(context)
            val normalized = LocalShelfSaf.normalizeTreeUri(uri)
            if (normalized != uri) {
                normalized.takePersistablePermissionSafely(context)
            }
            when (target) {
                is LocalShelfPickerTarget.RelinkSource -> viewModel.onIntent(
                    LocalShelfIntent.RelinkSource(
                        sourceId = target.sourceId,
                        location = normalized.toString(),
                        kind = LocalSourceKind.TREE_URI,
                    ),
                )

                LocalShelfPickerTarget.AddSource -> viewModel.onIntent(
                    LocalShelfIntent.AddSource(
                        location = normalized.toString(),
                        kind = LocalSourceKind.TREE_URI,
                        scanRecursive = currentRecursive,
                    ),
                )

                LocalShelfPickerTarget.None -> Unit
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.onIntent(LocalShelfIntent.Initialize)
    }
    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is LocalShelfEffect.Toast -> context.toastOnUi(effect.message)
                is LocalShelfEffect.PickRelinkTarget -> {
                    pendingRelinkItem = effect.item
                    if (effect.item.kind == LocalEntryKind.MANGA_DIR) {
                        pickRelinkFolder.launch(null)
                    } else {
                        pickRelinkFile.launch(arrayOf("*/*"))
                    }
                }
                is LocalShelfEffect.OpenFile -> context.openWith(effect.uri, effect.mimeType)
            }
        }
    }

    LocalShelfContent(
        state = state,
        onIntent = viewModel::onIntent,
        settings = settings,
        gridState = gridState,
        contentPadding = contentPadding,
        bottomOverlayPadding = bottomOverlayPadding,
        modifier = modifier,
    )

    LocalShelfAddSourceDialog(
        show = state.showAddDialog,
        recursive = recursive,
        onRecursiveChange = { recursive = it },
        onPickFolder = { selectFolder.launch(null) },
        onAddPath = { path ->
            if (path.isNotBlank()) {
                val kind = if (path.startsWith("content://")) {
                    LocalSourceKind.TREE_URI
                } else {
                    LocalSourceKind.FILE_PATH
                }
                if (kind == LocalSourceKind.TREE_URI) {
                    path.toUri().takePersistablePermissionSafely(context)
                }
                viewModel.onIntent(
                    LocalShelfIntent.AddSource(
                        location = path,
                        kind = kind,
                        scanRecursive = recursive,
                    ),
                )
            }
        },
        onDismiss = {
            viewModel.onIntent(LocalShelfIntent.ShowAddDialog(false))
        },
    )

    LocalShelfSourcesSheet(
        show = state.showSourcesSheet,
        sources = state.sources,
        onDismiss = { viewModel.onIntent(LocalShelfIntent.ShowSourcesSheet(false)) },
        onToggleEnabled = { id, enabled ->
            viewModel.onIntent(LocalShelfIntent.ToggleSourceEnabled(id, enabled))
        },
        onToggleRecursive = { id, value ->
            viewModel.onIntent(LocalShelfIntent.ToggleSourceRecursive(id, value))
        },
        onRescan = { id -> viewModel.onIntent(LocalShelfIntent.RescanSource(id)) },
        onRelink = { id ->
            pendingRelinkId = id
            viewModel.onIntent(LocalShelfIntent.ShowSourcesSheet(false))
            selectFolder.launch(null)
        },
        onRemove = { id -> viewModel.onIntent(LocalShelfIntent.RemoveSource(id)) },
    )

    LocalShelfArchiveEntryDialog(
        choice = state.archiveChoice,
        onChoose = { choice, name ->
            when (choice.purpose) {
                LocalShelfArchivePurpose.OPEN ->
                    viewModel.onIntent(LocalShelfIntent.OpenArchiveEntry(choice.item, name))

                LocalShelfArchivePurpose.ADD ->
                    viewModel.onIntent(LocalShelfIntent.AddArchiveEntryToShelf(choice.item, name))
            }
        },
        onDismiss = { viewModel.onIntent(LocalShelfIntent.DismissArchiveChoice) },
    )

    LocalShelfMechanismHelpSheet(
        show = state.showHelp,
        onDismiss = { viewModel.onIntent(LocalShelfIntent.ShowHelp(false)) },
    )
}

private fun Context.openWith(uriString: String, mimeType: String?) {
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uriString.toUri(), mimeType ?: "*/*")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val chooser = Intent.createChooser(intent, getString(R.string.localplus_local_shelf_open_with))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        startActivity(chooser)
    } catch (_: ActivityNotFoundException) {
        toastOnUi(R.string.localplus_local_shelf_no_app)
    }
}
