package io.legado.app.localplus.localshelf

import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.legado.app.R
import io.legado.app.domain.model.settings.BookshelfSettings
import io.legado.app.localplus.localshelf.components.LocalShelfCleanupDialog
import io.legado.app.localplus.localshelf.components.LocalShelfDeleteFileDialog
import io.legado.app.localplus.localshelf.components.LocalShelfItemActionSheet
import io.legado.app.localplus.localshelf.components.LocalShelfMechanismHelp
import io.legado.app.localplus.localshelf.components.LocalShelfRemoveEntryDialog
import io.legado.app.localplus.localshelf.domain.LocalEntryKind
import io.legado.app.localplus.localshelf.domain.LocalShelfBookInfo
import io.legado.app.localplus.localshelf.domain.LocalShelfErrorText
import io.legado.app.localplus.localshelf.domain.LocalShelfItem
import io.legado.app.localplus.localshelf.domain.LocalShelfPath
import io.legado.app.localplus.localshelf.domain.LocalShelfMode
import io.legado.app.localplus.localshelf.domain.LocalShelfScanEta
import io.legado.app.localplus.localshelf.domain.LocalShelfScanState
import io.legado.app.ui.main.bookshelf.BookshelfGridItem
import io.legado.app.ui.theme.adaptiveContentPaddingBookshelfCoverGrid
import io.legado.app.ui.theme.LegadoTheme
import io.legado.app.ui.widget.components.EmptyMessage
import io.legado.app.ui.widget.components.card.GlassCard
import io.legado.app.ui.widget.components.image.cover.CoilBookCover
import io.legado.app.ui.widget.components.lazylist.FastScrollLazyVerticalGrid
import io.legado.app.ui.widget.components.progressIndicator.AppCircularProgressIndicator
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 本地书库在书架标签页里的内容区。
 *
 * 不再自带标题栏/搜索/菜单：这些交给书架顶栏，内容区只负责与普通书架一致的网格、
 * 文件夹下钻、扫描状态和空状态。
 */
@Composable
fun LocalShelfContent(
    state: LocalShelfUiState,
    onIntent: (LocalShelfIntent) -> Unit,
    settings: BookshelfSettings,
    gridState: LazyGridState,
    contentPadding: PaddingValues,
    bottomOverlayPadding: Dp,
    modifier: Modifier = Modifier,
) {
    val scan = state.scan
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val layoutMode = if (isLandscape) {
        settings.bookshelfLayoutModeLandscape
    } else {
        settings.bookshelfLayoutModePortrait
    }
    val layoutGrid = if (isLandscape) {
        settings.bookshelfLayoutGridLandscape
    } else {
        settings.bookshelfLayoutGridPortrait
    }
    val layoutList = if (isLandscape) {
        settings.bookshelfLayoutListLandscape
    } else {
        settings.bookshelfLayoutListPortrait
    }
    val isGridMode = layoutMode != 0
    val columns = if (isGridMode) layoutGrid else layoutList
    val immersive = isGridMode && settings.gridImmersiveActive
    val coverItemPadding = if (immersive) 0 else 4
    val gridCells = if (isGridMode && !settings.bookshelfGridFixedColumns) {
        GridCells.Adaptive(minSize = (settings.bookshelfGridCoverWidth + coverItemPadding * 2).dp)
    } else {
        GridCells.Fixed(columns.coerceAtLeast(1))
    }
    val spacing = if (immersive) 1.dp else 8.dp
    val showBreadcrumbs = state.mode == LocalShelfMode.PATH && state.breadcrumbs.isNotEmpty()
    val enabledSources = remember(state.sources) { state.sources.filter { it.enabled } }
    val problemSource = if (state.mode == LocalShelfMode.PATH) {
        enabledSources.firstOrNull { it.id == state.currentSourceId }
    } else {
        enabledSources.firstOrNull { !it.error.isNullOrBlank() }
            ?: enabledSources.firstOrNull()
    }
    val indexEmpty = enabledSources.isNotEmpty() &&
            enabledSources.sumOf { it.bookCount + it.dirCount } == 0
    var lastViewKey by remember {
        mutableStateOf(Triple(state.mode, state.currentSourceId, state.currentPath))
    }

    BackHandler(
        enabled = state.mode == LocalShelfMode.PATH && state.currentSourceId != null,
    ) { onIntent(LocalShelfIntent.NavigateUp) }

    LaunchedEffect(state.mode, state.currentSourceId, state.currentPath) {
        val key = Triple(state.mode, state.currentSourceId, state.currentPath)
        if (key != lastViewKey) {
            lastViewKey = key
            gridState.scrollToItem(0)
        }
    }
    LaunchedEffect(gridState, state.items.size) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .collect { last ->
                if (last >= state.items.size - 6 && state.hasMore) {
                    onIntent(LocalShelfIntent.LoadMore)
                }
            }
    }

    Box(modifier = modifier.fillMaxSize()) {
        when {
            state.isLoading && state.items.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    AppCircularProgressIndicator()
                }
            }

            state.sources.none { it.enabled } -> {
                LocalShelfEmptyState(
                    message = stringResource(R.string.localplus_local_shelf_empty_hint),
                    showHelp = true,
                    onAdd = { onIntent(LocalShelfIntent.ShowAddDialog(true)) },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            top = contentPadding.calculateTopPadding(),
                            bottom = bottomOverlayPadding,
                        ),
                )
            }

            state.items.isEmpty() -> {
                val error = problemSource?.error
                val localizedError = error?.takeIf { it.isNotBlank() }?.let { code ->
                    LocalShelfErrorText.resourceOf(code)?.let { stringResource(it) } ?: code
                }
                val emptyMessage = when {
                    state.isSearch -> stringResource(R.string.localplus_local_shelf_no_results)
                    state.scan?.running == true -> stringResource(
                        R.string.localplus_local_shelf_scanning,
                        problemSource?.displayName.orEmpty(),
                    )
                    !localizedError.isNullOrBlank() -> stringResource(
                        R.string.localplus_local_shelf_source_empty_error,
                        localizedError,
                    )
                    indexEmpty -> stringResource(R.string.localplus_local_shelf_index_empty_hint)
                    else -> stringResource(R.string.localplus_local_shelf_empty)
                }
                LocalShelfEmptyState(
                    message = emptyMessage,
                    showHelp = !state.isSearch && state.sources.isNotEmpty() && !indexEmpty && error.isNullOrBlank(),
                    onAdd = { onIntent(LocalShelfIntent.ShowAddDialog(true)) },
                    onRescan = problemSource?.let { source ->
                        {
                            if (state.mode == LocalShelfMode.PATH) {
                                onIntent(LocalShelfIntent.RescanSource(source.id))
                            } else {
                                onIntent(LocalShelfIntent.ScanAllSources)
                            }
                        }
                    },
                    onRelink = if (state.mode == LocalShelfMode.PATH && problemSource != null) {
                        { onIntent(LocalShelfIntent.ShowSourcesSheet(true)) }
                    } else {
                        null
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            top = contentPadding.calculateTopPadding(),
                            bottom = bottomOverlayPadding,
                        ),
                )
            }

            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = contentPadding.calculateTopPadding()),
                ) {
                    if (showBreadcrumbs) {
                        LocalShelfBreadcrumbs(
                            state = state,
                            onCrumb = { onIntent(LocalShelfIntent.NavigateToCrumb(it)) },
                        )
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        if (isGridMode) {
                            FastScrollLazyVerticalGrid(
                                columns = gridCells,
                                state = gridState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = adaptiveContentPaddingBookshelfCoverGrid(
                                    top = 0.dp,
                                    bottom = 8.dp.coerceAtLeast(bottomOverlayPadding),
                                    immersive = immersive,
                                ),
                                verticalArrangement = Arrangement.spacedBy(spacing),
                                horizontalArrangement = Arrangement.spacedBy(spacing),
                                showFastScroll = settings.showBookshelfFastScroller,
                            ) {
                                itemsIndexed(
                                    items = state.items,
                                    key = { _, item -> item.key },
                                ) { _, item ->
                                    LocalShelfGridEntry(
                                        item = item,
                                        settings = settings,
                                        gridStyle = settings.bookshelfGridLayout,
                                        immersive = immersive,
                                        titleSmallFont = settings.bookshelfTitleSmallFont,
                                        titleCenter = settings.bookshelfTitleCenter,
                                        titleMaxLines = settings.bookshelfTitleMaxLines,
                                        coverShadow = settings.bookshelfCoverShadow,
                                        onClick = { onIntent(LocalShelfIntent.OpenEntry(item)) },
                                        onLongClick = {
                                            onIntent(LocalShelfIntent.ShowItemActions(item))
                                        },
                                    )
                                }
                                if (state.isLoadingMore) {
                                    item(span = { GridItemSpan(maxLineSpan) }) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(16.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            AppCircularProgressIndicator()
                                        }
                                    }
                                }
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    start = 12.dp,
                                    end = 12.dp,
                                    bottom = 8.dp.coerceAtLeast(bottomOverlayPadding),
                                ),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                items(state.items, key = { it.key }) { item ->
                                    LocalShelfListEntry(
                                        item = item,
                                        settings = settings,
                                        onClick = { onIntent(LocalShelfIntent.OpenEntry(item)) },
                                        onLongClick = {
                                            onIntent(LocalShelfIntent.ShowItemActions(item))
                                        },
                                    )
                                }
                                if (state.isLoadingMore) {
                                    item {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(16.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            AppCircularProgressIndicator()
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (scan?.running == true) {
            LocalShelfScanBanner(
                scan = scan,
                onPause = { onIntent(LocalShelfIntent.PauseScan) },
                onResume = { onIntent(LocalShelfIntent.ResumeScan) },
                onCancel = { onIntent(LocalShelfIntent.CancelScan) },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(
                        start = 12.dp,
                        end = 12.dp,
                        bottom = bottomOverlayPadding + 12.dp,
                    ),
            )
        }
    }

    LocalShelfItemActionSheet(
        item = state.actionItem,
        onDismiss = { onIntent(LocalShelfIntent.DismissItemActions) },
        onOpenAsManga = { onIntent(LocalShelfIntent.OpenAsManga(it)) },
        onAddToShelf = { onIntent(LocalShelfIntent.AddToShelf(it)) },
        onOpenWith = { onIntent(LocalShelfIntent.OpenWith(it)) },
        onRelink = { onIntent(LocalShelfIntent.RelinkEntry(it)) },
        onRemoveFromShelf = { onIntent(LocalShelfIntent.RemoveFromShelf(it)) },
        onRemoveEntry = { onIntent(LocalShelfIntent.RemoveEntry(it)) },
        onDeleteFile = { onIntent(LocalShelfIntent.RequestDeleteFile(it)) },
    )

    LocalShelfRemoveEntryDialog(
        item = state.removeTarget,
        onConfirm = { onIntent(LocalShelfIntent.ConfirmRemoveEntry) },
        onDismiss = { onIntent(LocalShelfIntent.DismissRemoveEntry) },
    )

    LocalShelfDeleteFileDialog(
        target = state.deleteFileTarget,
        onConfirm = { onIntent(LocalShelfIntent.ConfirmDeleteFile) },
        onDismiss = { onIntent(LocalShelfIntent.DismissDeleteFile) },
    )

    LocalShelfCleanupDialog(
        show = state.showCleanupDialog,
        missingCount = state.missingCount,
        onConfirm = { onIntent(LocalShelfIntent.ConfirmCleanupMissing) },
        onDismiss = { onIntent(LocalShelfIntent.DismissCleanupDialog) },
    )
}

@Composable
private fun LocalShelfEmptyState(
    message: String,
    showHelp: Boolean,
    onAdd: () -> Unit,
    onRescan: (() -> Unit)? = null,
    onRelink: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            EmptyMessage(
                message = message,
                buttonText = stringResource(R.string.localplus_local_shelf_add),
                buttonImageVector = Icons.Default.CreateNewFolder,
                onButtonClick = onAdd,
            )
            if (onRescan != null || onRelink != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    onRescan?.let {
                        TextButton(onClick = it) {
                            Text(stringResource(R.string.localplus_local_shelf_rescan))
                        }
                    }
                    onRelink?.let {
                        TextButton(onClick = it) {
                            Text(stringResource(R.string.localplus_local_shelf_relink))
                        }
                    }
                }
            }
            if (showHelp) {
                Spacer(modifier = Modifier.size(16.dp))
                LocalShelfMechanismHelp(
                    initiallyExpanded = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun LocalShelfGridEntry(
    item: LocalShelfItem,
    settings: BookshelfSettings,
    gridStyle: Int,
    immersive: Boolean,
    titleSmallFont: Boolean,
    titleCenter: Boolean,
    titleMaxLines: Int,
    coverShadow: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val isDirectory = item.kind == LocalEntryKind.DIR || item.kind == LocalEntryKind.SOURCE ||
        (item.kind == LocalEntryKind.MANGA_DIR && item.book == null)
    val label = localEntryAccessibilityLabel(item, settings.localShelfDateFormat)
    BookshelfGridItem(
        cover = { modifier ->
            Box(modifier = modifier) {
                val coverUrl = item.book?.coverUrl
                when {
                    isDirectory -> LocalShelfFolderCard(
                        item = item,
                        dateFormat = settings.localShelfDateFormat,
                        modifier = Modifier.fillMaxSize(),
                    )
                    coverUrl.isNullOrBlank() -> LocalShelfFileCard(
                        item = item,
                        titleMaxLines = titleMaxLines,
                        dateFormat = settings.localShelfDateFormat,
                        modifier = Modifier.fillMaxSize(),
                    )
                    else -> LocalShelfCoverCard(
                        item = item,
                        coverUrl = coverUrl,
                        dateFormat = settings.localShelfDateFormat,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                if (!item.isPresent) {
                    Text(
                        text = stringResource(R.string.localplus_local_shelf_missing),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp)
                            .background(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(4.dp),
                            )
                            .padding(horizontal = 4.dp, vertical = 1.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
        },
        // 书名已经排进封面里，外层不再重复画标题
        title = null,
        gridStyle = gridStyle,
        immersive = immersive,
        titleSmallFont = titleSmallFont,
        titleCenter = titleCenter,
        titleMaxLines = titleMaxLines,
        coverShadow = coverShadow,
        accessibilityLabel = label,
        titleEndPadding = 0.dp,
        coverWidth = settings.bookshelfGridCoverWidth
            .takeIf { settings.bookshelfGridFixedCoverWidth },
        onClick = onClick,
        onLongClick = onLongClick,
    )
}

@Composable
private fun localSizeLabel(size: Long): String? =
    size.takeIf { it > 0 }?.let { Formatter.formatShortFileSize(LocalContext.current, it) }

@Composable
private fun localProgressText(book: LocalShelfBookInfo?): String? {
    if (book == null || book.isUnread) return null
    val text = book.progressText?.takeIf { it.isNotBlank() } ?: return null
    val percent = (book.progressFraction * 100).roundToInt()
    return if (percent > 0) "$text · $percent%" else text
}

/** 源根 + 相对路径；列表里省掉文件名本身（标题已经有），网格里不需要。 */
private fun localReadablePath(item: LocalShelfItem, includeName: Boolean): String {
    val relative = if (includeName) {
        item.path
    } else {
        LocalShelfPath.parent(item.path).orEmpty()
    }
    return listOf(item.sourceRoot, relative).filter { it.isNotBlank() }.joinToString("/")
}

/**
 * 无封面文件的「排版封面」：格式徽标在角上，书名居中排字，信息条贴底。
 *
 * 之前是把格式/大小/时间堆在封面顶部、中间留一大片空白；现在整张卡片被书名、
 * 进度和详情填满，字段各占固定位置，进度不会先被省略号吃掉。
 */
@Composable
private fun LocalShelfFileCard(
    item: LocalShelfItem,
    titleMaxLines: Int,
    dateFormat: String,
    modifier: Modifier = Modifier,
) {
    val palette = localShelfCardPalette(item.displayName)
    Column(
        modifier = modifier
            .background(Brush.verticalGradient(palette))
            .padding(5.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            LocalShelfFormatChip(item.format)
            Spacer(Modifier.weight(1f))
            localProgressPercent(item.book)?.let { percent ->
                Text(
                    text = percent,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                )
            }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = item.displayName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = titleMaxLines.coerceIn(2, 4),
                overflow = TextOverflow.Ellipsis,
            )
            item.book?.author?.takeIf { it.isNotBlank() }?.let { author ->
                Text(
                    text = author,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        LocalShelfCardFooter(item = item, showName = false, dateFormat = dateFormat)
    }
}

/** 有真封面时，书名和信息条压在封面底部，避免书名在封面里外各出现一次。 */
@Composable
private fun LocalShelfCoverCard(
    item: LocalShelfItem,
    coverUrl: String,
    dateFormat: String,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        CoilBookCover(
            name = item.book?.name ?: item.displayName,
            author = item.book?.author,
            path = coverUrl,
            bookUrl = item.book?.bookUrl,
            showTextOverlay = false,
            modifier = Modifier.fillMaxSize(),
        )
        LocalShelfCardFooter(
            item = item,
            showName = true,
            dateFormat = dateFormat,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
private fun LocalShelfFolderCard(
    item: LocalShelfItem,
    dateFormat: String,
    modifier: Modifier = Modifier,
) {
    val icon: ImageVector = if (item.kind == LocalEntryKind.SOURCE) {
        Icons.Default.Storage
    } else {
        Icons.Default.Folder
    }
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier
                .align(Alignment.Center)
                .size(40.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        if (item.kind == LocalEntryKind.MANGA_DIR) {
            Text(
                text = stringResource(R.string.localplus_local_shelf_manga),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(5.dp)
                    .background(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(4.dp),
                    )
                    .padding(horizontal = 4.dp, vertical = 1.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
        LocalShelfCardFooter(
            item = item,
            showName = true,
            dateFormat = dateFormat,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
private fun LocalShelfFormatChip(format: String?) {
    Text(
        text = format?.uppercase().orEmpty().ifBlank { "FILE" },
        modifier = Modifier
            .background(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f),
                shape = RoundedCornerShape(4.dp),
            )
            .padding(horizontal = 4.dp, vertical = 1.dp),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onPrimaryContainer,
        maxLines = 1,
    )
}

/**
 * 卡片底部信息条。固定为：书名（可选）/ 进度或未读 / 大小 / 日期。
 *
 * 日期单独占一行：网格卡片只有 100dp 左右宽，和大小拼在一行会在日期前就被省略号截掉。
 */
@Composable
private fun LocalShelfCardFooter(
    item: LocalShelfItem,
    showName: Boolean,
    dateFormat: String,
    modifier: Modifier = Modifier,
) {
    val book = item.book
    val isDirectory = item.kind == LocalEntryKind.DIR || item.kind == LocalEntryKind.SOURCE ||
        (item.kind == LocalEntryKind.MANGA_DIR && item.book == null)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
                shape = RoundedCornerShape(4.dp),
            )
            .padding(horizontal = 5.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (showName) {
            Text(
                text = item.displayName,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        item.pathHint?.let { hint ->
            Text(
                text = hint,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (isDirectory) {
            Text(
                text = stringResource(
                    R.string.localplus_local_shelf_folder_summary,
                    item.bookCount,
                    item.dirCount,
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        } else if (book != null && !book.isUnread) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = book.progressText.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = localProgressPercent(book).orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
            LinearProgressIndicator(
                progress = { book.progressFraction.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f),
            )
        } else {
            Text(
                text = stringResource(R.string.is_unread),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        localSizeLabel(if (isDirectory) item.totalBytes else item.size)?.let { size ->
            Text(
                text = size,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        LocalShelfDisplay.formatDate(item.modifiedAt, dateFormat)?.let { date ->
            Text(
                text = date,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/** 卡片底色：按书名取一个稳定的柔和色相，暗色下压暗，保证文字对比度。 */
@Composable
private fun localShelfCardPalette(name: String): List<Color> {
    val hash = name.hashCode()
    val hue = (if (hash == Int.MIN_VALUE) 0 else abs(hash)) % 360
    val dark = LegadoTheme.isDark
    return listOf(
        Color.hsv(
            hue = hue.toFloat(),
            saturation = if (dark) 0.32f else 0.16f,
            value = if (dark) 0.40f else 0.98f,
        ),
        MaterialTheme.colorScheme.surfaceVariant,
    )
}

private fun localProgressPercent(book: LocalShelfBookInfo?): String? =
    book?.takeUnless { it.isUnread }
        ?.progressFraction?.takeIf { it > 0f }
        ?.let { fraction -> "${(fraction * 100).roundToInt()}%" }

@Composable
private fun localFolderDetail(item: LocalShelfItem): String =
    localSizeLabel(item.totalBytes).orEmpty()

/** 列表路径：中间省略，末级目录比根目录更重要。 */
private fun localDisplayPath(item: LocalShelfItem): String =
    LocalShelfDisplay.middleEllipsis(
        text = localReadablePath(item, includeName = false),
        maxChars = LOCAL_PATH_MAX_CHARS,
    )

/** bodySmall 下大约能放下 18 个中文字符；更长的路径才需要中间省略。 */
private const val LOCAL_PATH_MAX_CHARS = 18

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LocalShelfListEntry(
    item: LocalShelfItem,
    settings: BookshelfSettings,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val isDirectory = item.kind == LocalEntryKind.DIR || item.kind == LocalEntryKind.SOURCE ||
        (item.kind == LocalEntryKind.MANGA_DIR && item.book == null)
    val label = localEntryAccessibilityLabel(item, settings.localShelfDateFormat)
    val compact = settings.bookshelfLayoutCompact
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .combinedClickable(
                    role = Role.Button,
                    onClick = onClick,
                    onLongClick = onLongClick,
                )
                .semantics(mergeDescendants = true) { contentDescription = label }
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(settings.bookshelfListCoverWidth.coerceIn(40, 120).dp)
                    .aspectRatio(5f / 7f)
                    .clip(RoundedCornerShape(4.dp)),
            ) {
                LocalShelfThumb(item = item, modifier = Modifier.fillMaxSize())
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = item.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = settings.bookshelfTitleMaxLines.coerceAtLeast(1),
                    overflow = TextOverflow.Ellipsis,
                )
                if (!compact) {
                    val path = localDisplayPath(item)
                    if (path.isNotBlank()) {
                        Text(
                            text = path,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    // 紧凑模式省掉了路径行，同名条目改为按需补一行区分路径。
                    item.pathHint?.let { hint ->
                        Text(
                            text = hint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (isDirectory) {
                    Text(
                        text = stringResource(
                            R.string.localplus_local_shelf_folder_summary,
                            item.bookCount,
                            item.dirCount,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    // 进度单独占一行：条 + 百分比固定，不会被后面的详情文本吃掉
                    LocalShelfListProgress(item.book)
                }
                val detail = if (isDirectory) {
                    localFolderDetail(item)
                } else {
                    localListDetail(item, settings.localShelfDateFormat)
                }
                if (detail.isNotBlank()) {
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (!item.isPresent) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = stringResource(R.string.localplus_local_shelf_missing),
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
        if (settings.bookshelfShowDivider) {
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
            )
        }
    }
}

/** 列表缩略图：目录是文件夹图标，无封面文件显示格式，有封面才画封面。 */
@Composable
private fun LocalShelfThumb(
    item: LocalShelfItem,
    modifier: Modifier = Modifier,
) {
    val isDirectory = item.kind == LocalEntryKind.DIR || item.kind == LocalEntryKind.SOURCE ||
        (item.kind == LocalEntryKind.MANGA_DIR && item.book == null)
    val coverUrl = item.book?.coverUrl
    when {
        isDirectory -> Box(
            modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (item.kind == LocalEntryKind.SOURCE) {
                    Icons.Default.Storage
                } else {
                    Icons.Default.Folder
                },
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }

        !coverUrl.isNullOrBlank() -> CoilBookCover(
            name = item.book.name,
            author = item.book.author,
            path = coverUrl,
            bookUrl = item.book.bookUrl,
            showTextOverlay = false,
            modifier = modifier,
        )

        else -> Box(
            modifier = modifier.background(
                Brush.verticalGradient(localShelfCardPalette(item.displayName))
            ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = item.format?.uppercase().orEmpty().ifBlank { "FILE" },
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
            )
        }
    }
}

/** 列表里的进度：`12/120 ▁▁▁▁ 62%`，百分比固定在最右，详情文本不会把它挤掉。 */
@Composable
private fun LocalShelfListProgress(book: LocalShelfBookInfo?) {
    if (book == null || book.isUnread) {
        Text(
            text = stringResource(R.string.is_unread),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        return
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = book.progressText.orEmpty(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        LinearProgressIndicator(
            progress = { book.progressFraction.coerceIn(0f, 1f) },
            modifier = Modifier
                .weight(1f)
                .height(3.dp),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f),
        )
        Text(
            text = localProgressPercent(book).orEmpty(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

/** 列表详情行：格式 · 大小 · 修改时间。日期在最后，被截断时损失最小。 */
@Composable
private fun localListDetail(item: LocalShelfItem, dateFormat: String): String =
    listOfNotNull(
        item.format?.uppercase()?.takeIf { it.isNotBlank() },
        localSizeLabel(item.size),
        LocalShelfDisplay.formatDate(item.modifiedAt, dateFormat),
    ).joinToString(" · ")

@Composable
private fun localEntryAccessibilityLabel(item: LocalShelfItem, dateFormat: String): String {
    val isDirectory = item.kind == LocalEntryKind.DIR || item.kind == LocalEntryKind.SOURCE ||
        (item.kind == LocalEntryKind.MANGA_DIR && item.book == null)
    val summary = buildList {
        if (isDirectory) {
            add(
                stringResource(
                    R.string.localplus_local_shelf_folder_summary,
                    item.bookCount,
                    item.dirCount,
                )
            )
            localSizeLabel(item.totalBytes)?.let(::add)
        } else {
            item.format?.let(::add)
            localReadablePath(item, includeName = true).takeIf { it.isNotBlank() }?.let(::add)
            localSizeLabel(item.size)?.let(::add)
            LocalShelfDisplay.formatDate(item.modifiedAt, dateFormat)?.let(::add)
            val book = item.book
            if (book == null || book.isUnread) {
                add(stringResource(R.string.is_unread))
            } else {
                localProgressText(book)?.let(::add)
            }
        }
    }.joinToString(" · ")
    return buildString {
        append(item.displayName)
        item.pathHint?.takeIf { it.isNotBlank() }?.let {
            append(", ")
            append(it)
        }
        if (summary.isNotBlank()) {
            append(", ")
            append(summary)
        }
        if (item.kind == LocalEntryKind.MANGA_DIR) {
            append(", ")
            append(stringResource(R.string.localplus_local_shelf_manga))
        }
        if (!item.isPresent) {
            append(", ")
            append(stringResource(R.string.localplus_local_shelf_missing))
        }
    }
}

@Composable
private fun LocalShelfBreadcrumbs(
    state: LocalShelfUiState,
    onCrumb: (LocalShelfCrumb) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        state.breadcrumbs.forEachIndexed { index, crumb ->
            if (index > 0) {
                Text(
                    text = "/",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val isLast = index == state.breadcrumbs.lastIndex
            Text(
                text = crumb.label,
                style = MaterialTheme.typography.bodySmall,
                color = if (isLast) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.primary
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clickable(enabled = !isLast) { onCrumb(crumb) }
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
private fun LocalShelfScanBanner(
    scan: LocalShelfScanState,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(scan.running, scan.scannedDirs) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1_000)
        }
    }
    val total = max(
        max(scan.totalEstimate, scan.discoveredDirs),
        max(scan.scannedDirs, 1),
    )
    val eta = if (scan.paused) {
        null
    } else {
        LocalShelfScanEta.remainingMillis(scan.scannedDirs, total, scan.startedAt, now)
    }
    GlassCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = if (scan.paused) {
                    stringResource(R.string.localplus_local_shelf_scan_paused)
                } else {
                    stringResource(
                        R.string.localplus_local_shelf_scanning,
                        scan.currentPath.ifBlank { scan.sourceName },
                    )
                },
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(
                    R.string.localplus_local_shelf_scan_progress_total,
                    scan.scannedDirs,
                    total,
                    scan.foundBooks,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (eta != null) {
                Text(
                    text = stringResource(
                        R.string.localplus_local_shelf_scan_eta,
                        DateUtils.formatElapsedTime(eta / 1_000),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            LinearProgressIndicator(
                progress = {
                    if (total > 0) {
                        (scan.scannedDirs.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = if (scan.paused) onResume else onPause) {
                    Text(
                        stringResource(
                            if (scan.paused) {
                                R.string.localplus_local_shelf_scan_resume
                            } else {
                                R.string.localplus_local_shelf_scan_pause
                            }
                        )
                    )
                }
                TextButton(onClick = onCancel) {
                    Text(stringResource(R.string.localplus_local_shelf_cancel))
                }
            }
        }
    }
}
