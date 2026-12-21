package io.legado.app.ui.book.read

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.backdrop.Backdrop
import io.legado.app.R
import io.legado.app.ui.theme.LegadoTheme
import io.legado.app.ui.widget.components.AppVerticalSlider
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToInt

@Composable
internal fun MenuBottomBar(
    state: ReadBookUiState,
    eyeProtectionEnabled: Boolean,
    colors: ReadMenuColors,
    onIntent: (ReadBookIntent) -> Unit,
    context: Context,
    bottomPadding: Dp = 0.dp,
    buttonGlassEnabled: Boolean = false,
    backdrop: Backdrop? = null,
    labelColor: Color = LegadoTheme.colorScheme.onSurface,
    progressBarBehavior: String,
    onBrightnessPreview: (Int) -> Unit,
    seekState: StateFlow<ReadSeekUiState>,
) {
    // 只在本作用域收集定位流：翻页/拖动进度条不会再把整屏拖起来重组（见 ReadSeekUiState）。
    val seek by seekState.collectAsStateWithLifecycle()
    val seekMax = seek.seekMax.coerceAtLeast(0)
    val sliderMax = seekMax.toFloat().coerceAtLeast(1f)
    var sliderValue by remember {
        mutableFloatStateOf(
            seek.seekProgress.coerceIn(0, seekMax).toFloat()
        )
    }
    var sliderDragging by remember { mutableStateOf(false) }
    var previewPageIndex by remember { mutableIntStateOf(seek.seekProgress.coerceIn(0, seekMax)) }
    val toolButtonsBottomPadding = if (buttonGlassEnabled) 6.dp else 0.dp
    val contentBottomPadding = if (bottomPadding > toolButtonsBottomPadding) {
        bottomPadding - toolButtonsBottomPadding
    } else {
        0.dp
    }
    val progressCurrent = sliderValue.roundToInt().coerceIn(0, seekMax) + 1
    val progressTotal = seekMax + 1
    val progressValueDescription = stringResource(
        when (progressBarBehavior) {
            "page" -> R.string.a11y_read_progress_page
            "book" -> if (seek.seekEstimated) {
                R.string.a11y_read_progress_book_estimated
            } else {
                R.string.a11y_read_progress_book
            }
            else -> R.string.a11y_read_progress_chapter
        },
        progressCurrent,
        progressTotal,
    )

    fun commitSliderValue(value: Float) {
        val target = value.roundToInt().coerceIn(0, seekMax)
        sliderDragging = false
        sliderValue = target.toFloat()
        previewPageIndex = target
        when (progressBarBehavior) {
            "page" -> onIntent(ReadBookIntent.SkipToPage(target))
            "book" -> onIntent(ReadBookIntent.SeekToWholeBookPage(target))
            else -> onIntent(ReadBookIntent.SeekToChapter(target))
        }
    }

    fun updateSliderValue(value: Float) {
        val coercedValue = value.coerceIn(0f, sliderMax)
        sliderDragging = true
        sliderValue = coercedValue
        if (progressBarBehavior == "page") {
            val target = coercedValue.roundToInt().coerceIn(0, seekMax)
            if (target != previewPageIndex) {
                previewPageIndex = target
                onIntent(ReadBookIntent.SkipToPage(target))
            }
        }
    }

    LaunchedEffect(seek.seekProgress, seekMax, progressBarBehavior) {
        val progress = seek.seekProgress.coerceIn(0, seekMax)
        previewPageIndex = progress
        if (progressBarBehavior == "page" || !sliderDragging) {
            sliderValue = progress.toFloat()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
            )
            .padding(top = 8.dp, bottom = contentBottomPadding)
            .animateContentSize(),
    ) {
        if (state.menuConfig.showBrightnessView == "1") {
            BrightnessBar(
                brightness = state.menuConfig.readBrightness,
                onBrightnessChange = { value ->
                    onIntent(ReadBookIntent.SetBrightness(value))
                },
                brightnessAuto = state.menuConfig.brightnessAuto,
                onToggleAuto = {
                    onIntent(ReadBookIntent.ToggleBrightnessAuto(!state.menuConfig.brightnessAuto))
                },
                onTogglePosition = {},
                vertical = false,
                colors = colors,
                menuConfig = state.menuConfig,
                backdrop = backdrop,
                buttonGlassEnabled = buttonGlassEnabled,
                glassThumbEnabled = buttonGlassEnabled,
                onBrightnessPreview = onBrightnessPreview,
            )
            Spacer(Modifier.height(4.dp))
        }

        // Seek bar row: 进度条两侧的上一章/下一章只在 inline 预设下显示
        val chapterNav = state.menuConfig.chapterNav
        val showInlineChapterNav = chapterNav == ChapterNavPlacement.Inline
        AnimatedVisibility(visible = state.menuConfig.readSliderMode != "1") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (showInlineChapterNav) {
                    BottomBarGlassIconButton(
                        onClick = { onIntent(ReadBookIntent.PrevChapter) },
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        colors = colors,
                        backdrop = backdrop,
                        menuConfig = state.menuConfig,
                        glassEnabled = buttonGlassEnabled,
                        contentDescription = stringResource(R.string.previous_chapter),
                    )
                }

                ReadMenuSlider(
                    value = sliderValue.coerceIn(0f, sliderMax),
                    onValueChange = ::updateSliderValue,
                    onValueChangeFinished = {
                        commitSliderValue(sliderValue)
                    },
                    onValueCommit = ::commitSliderValue,
                    valueRange = 0f..sliderMax,
                    // 全书页数动辄数千：交给 Material Slider 当 steps 会逐格画刻度。
                    // 松开时再取整，刻度精度由 commitSliderValue 保证。
                    steps = if (progressBarBehavior == "book") {
                        0
                    } else {
                        (seekMax - 1).coerceAtLeast(0)
                    },
                    enabled = seekMax > 0,
                    backdrop = backdrop,
                    glassThumbEnabled = buttonGlassEnabled,
                    accessibilityLabel = stringResource(R.string.progress),
                    accessibilityValue = progressValueDescription,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp)
                )

                if (showInlineChapterNav) {
                    BottomBarGlassIconButton(
                        onClick = { onIntent(ReadBookIntent.NextChapter) },
                        icon = Icons.AutoMirrored.Filled.ArrowForward,
                        colors = colors,
                        backdrop = backdrop,
                        menuConfig = state.menuConfig,
                        glassEnabled = buttonGlassEnabled,
                        contentDescription = stringResource(R.string.next_chapter),
                    )
                }

                // 停靠在进度条右侧的按钮（v3 的「设置」就在这里）
                val progressSlotButtons = remember(
                    context,
                    state.menuConfig.progressBarButtons,
                    state.menuConfig.readSliderMode,
                    state.menuConfig.readMenuCustomIcons,
                    state.isLocalBook,
                    state.isLocalTxt,
                    state.bookSource,
                    eyeProtectionEnabled,
                    state.translationMode,
                    state.useReplaceRule,
                ) {
                    loadProgressSlotButtons(
                        context = context,
                        state = state,
                        eyeProtectionEnabled = eyeProtectionEnabled,
                        onIntent = onIntent,
                    )
                }
                progressSlotButtons.forEach { button ->
                    key(button.id) {
                        ToolButtonItem(
                            button = button,
                            state = state,
                            colors = colors,
                            backdrop = backdrop,
                            glassEnabled = buttonGlassEnabled,
                            labelColor = labelColor,
                            onIntent = onIntent,
                            showText = false,
                            modifier = Modifier.width(if (buttonGlassEnabled) 48.dp else 40.dp),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Tool buttons
        // isActive 是这里的快照，开关态必须进 key 列表，否则点击后高亮不刷新
        val toolButtons = remember(
            context,
            state.menuConfig.bottomBarButtons,
            state.menuConfig.chapterNav,
            state.menuConfig.readMenuCustomIcons,
            state.menuConfig.readSliderMode,
            state.menuConfig.progressBarButtons,
            state.isLocalBook,
            state.isLocalTxt,
            state.bookSource,
            state.isReadAloudRunning,
            state.isAutoPage,
            state.translationMode,
            state.useReplaceRule,
            state.useMultiSpeaker,
            state.multiRoleCast,
            eyeProtectionEnabled,
        ) {
            loadToolButtons(
                context = context,
                state = state,
                eyeProtectionEnabled = eyeProtectionEnabled,
                onIntent = onIntent,
            )
        }
        val catalogInRow = chapterNav == ChapterNavPlacement.Catalog &&
            toolButtons.any { it.id == "catalog" }
        // 目录被关掉时退回行末箭头，保证「目录两侧」预设下仍能翻章
        val rowEndChapterNav = chapterNav == ChapterNavPlacement.Catalog && !catalogInRow
        val buttonWidth = if (buttonGlassEnabled) 48.dp else 40.dp
        val pageSidePadding = when {
            rowEndChapterNav -> 0.dp
            catalogInRow -> 8.dp
            else -> 16.dp
        }

        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            // 「目录两侧」按屏幕宽度自适应：能放下就一排显示 7 个，窄屏/玻璃大按钮才翻页。
            // 其它布局仍遵守用户设置的每行图标数。
            val fitted = ((maxWidth - pageSidePadding * 2) / buttonWidth)
                .toInt()
                .coerceIn(3, 8)
            val itemsPerRow = if (catalogInRow) fitted else state.menuConfig.readMenuIconItemsPerRow
            val rowCount = state.menuConfig.readMenuIconRowCount
            val pages = remember(toolButtons, itemsPerRow, rowCount, catalogInRow) {
                buildToolButtonPages(toolButtons, itemsPerRow, rowCount, catalogInRow)
            }
            val pageCount = pages.size.coerceAtLeast(1)
            val pagerState = rememberPagerState(pageCount = { pageCount })

            // 按钮会随书变化（换源/下载等只对在线书显示），页数可能变少，把停留页收进合法范围
            LaunchedEffect(pageCount) {
                if (pagerState.currentPage > pageCount - 1) {
                    pagerState.scrollToPage(pageCount - 1)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (rowEndChapterNav) {
                    BottomBarGlassIconButton(
                        onClick = { onIntent(ReadBookIntent.PrevChapter) },
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        colors = colors,
                        backdrop = backdrop,
                        menuConfig = state.menuConfig,
                        glassEnabled = buttonGlassEnabled,
                        contentDescription = stringResource(R.string.previous_chapter),
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.weight(1f),
                ) { page ->
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = pageSidePadding)
                            .padding(bottom = toolButtonsBottomPadding),
                    ) {
                        pages.getOrNull(page).orEmpty().forEach { rowGroups ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                rowGroups.forEach { group ->
                                    // 三连组内部零间距，外层 SpaceBetween 只分布组与组
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(0.dp),
                                    ) {
                                        group.forEach { button ->
                                            // 按 id 记槽位：按钮列表随书/配置变化时，长按展开态不会错配
                                            key(button.id) {
                                                ToolButtonItem(
                                                    button = button,
                                                    state = state,
                                                    colors = colors,
                                                    backdrop = backdrop,
                                                    glassEnabled = buttonGlassEnabled,
                                                    labelColor = labelColor,
                                                    onIntent = onIntent,
                                                    showText = !(catalogInRow &&
                                                        button.id in ChapterNavButtonIds),
                                                    modifier = Modifier.width(buttonWidth),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if (rowEndChapterNav) {
                    BottomBarGlassIconButton(
                        onClick = { onIntent(ReadBookIntent.NextChapter) },
                        icon = Icons.AutoMirrored.Filled.ArrowForward,
                        colors = colors,
                        backdrop = backdrop,
                        menuConfig = state.menuConfig,
                        glassEnabled = buttonGlassEnabled,
                        contentDescription = stringResource(R.string.next_chapter),
                        modifier = Modifier.padding(end = 8.dp),
                    )
                }
            }
        }
    }
}

/**
 * 底栏图标分页：页 → 行 → 按钮组。
 *
 * `catalog` 模式下 `上一章 | 目录 | 下一章` 是一个不可分割的组，
 * 填充行时按组占位，绝不把三连组拆到两行/两页。
 */
internal fun buildToolButtonPages(
    buttons: List<ToolButtonDef>,
    perRow: Int,
    rowCount: Int,
    clusterCatalogNav: Boolean,
): List<List<List<List<ToolButtonDef>>>> {
    if (buttons.isEmpty()) return listOf(listOf(emptyList()))
    val navButtons = buttons.filter { it.id in ChapterNavButtonIds }
    val rest = buttons.filterNot { it.id in ChapterNavButtonIds }
    val catalogIndex = rest.indexOfFirst { it.id == "catalog" }
    val groups: List<List<ToolButtonDef>> = if (clusterCatalogNav && catalogIndex >= 0) {
        buildList {
            rest.take(catalogIndex).forEach { add(listOf(it)) }
            add(
                listOfNotNull(
                    navButtons.firstOrNull { it.id == "prev_chapter" },
                    rest[catalogIndex],
                    navButtons.firstOrNull { it.id == "next_chapter" },
                )
            )
            rest.drop(catalogIndex + 1).forEach { add(listOf(it)) }
        }
    } else {
        buttons.map { listOf(it) }
    }

    val rows = mutableListOf<List<List<ToolButtonDef>>>()
    var current = mutableListOf<List<ToolButtonDef>>()
    var slots = 0
    val capacity = perRow.coerceAtLeast(1)
    groups.forEach { group ->
        if (current.isNotEmpty() && slots + group.size > capacity) {
            rows += current.toList()
            current = mutableListOf()
            slots = 0
        }
        current += group
        slots += group.size
    }
    if (current.isNotEmpty()) rows += current.toList()
    if (rows.isEmpty()) rows += emptyList<List<ToolButtonDef>>()
    return rows.chunked(rowCount.coerceAtLeast(1))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BottomBarGlassIconButton(
    onClick: () -> Unit,
    icon: ImageVector,
    colors: ReadMenuColors,
    backdrop: Backdrop?,
    menuConfig: ReadMenuConfig,
    glassEnabled: Boolean,
    contentDescription: String? = null,
    modifier: Modifier = Modifier,
) {
    ReadMenuGlassIconButton(
        onClick = onClick,
        icon = icon,
        colors = colors,
        backdrop = backdrop,
        menuConfig = menuConfig,
        glassEnabled = glassEnabled,
        contentDescription = contentDescription,
        modifier = modifier,
    )
}

@Composable
internal fun BrightnessBar(
    brightness: Int,
    onBrightnessChange: (Int) -> Unit,
    brightnessAuto: Boolean,
    onToggleAuto: () -> Unit,
    onTogglePosition: () -> Unit,
    modifier: Modifier = Modifier,
    vertical: Boolean = false,
    colors: ReadMenuColors,
    menuConfig: ReadMenuConfig,
    backdrop: Backdrop? = null,
    buttonGlassEnabled: Boolean = false,
    glassThumbEnabled: Boolean = false,
    onBrightnessPreview: (Int) -> Unit,
) {
    var sliderValue by remember(vertical, buttonGlassEnabled) {
        mutableFloatStateOf(brightness.toFloat())
    }
    var sliderDragging by remember(vertical, buttonGlassEnabled) {
        mutableStateOf(false)
    }

    LaunchedEffect(brightness, brightnessAuto) {
        if (brightnessAuto) {
            sliderDragging = false
            sliderValue = brightness.toFloat()
        } else if (!sliderDragging) {
            sliderValue = brightness.toFloat()
        }
    }

    fun updateSliderValue(value: Float) {
        if (brightnessAuto) return
        sliderDragging = true
        sliderValue = value.coerceIn(0f, 100f)
        val target = value.roundToInt().coerceIn(0, 100)

        //直接先改亮度，如果在这里onBrightnessChange，会ANR
        onBrightnessPreview(target)
    }

    fun commitSliderValue(value: Float) {
        val target = value.roundToInt().coerceIn(0, 100)
        sliderDragging = false
        sliderValue = target.toFloat()
        if (brightnessAuto) return
        onBrightnessChange(target)
    }

    fun toggleAuto() {
        sliderDragging = false
        sliderValue = brightness.toFloat()
        onToggleAuto()
    }

    val brightnessValueDescription = stringResource(
        R.string.a11y_percent_value,
        sliderValue.roundToInt().coerceIn(0, 100),
    )

    if (vertical) {
        Column(
            modifier = modifier
                .width(if (buttonGlassEnabled) 64.dp else 56.dp)
                .padding(vertical = 12.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ReadMenuGlassIconButton(
                onClick = ::toggleAuto,
                icon = Icons.Filled.BrightnessAuto,
                colors = colors,
                backdrop = backdrop,
                menuConfig = menuConfig,
                glassEnabled = buttonGlassEnabled,
                selected = brightnessAuto,
                contentDescription = stringResource(R.string.brightness_follow_system),
            )
            AppVerticalSlider(
                value = sliderValue.coerceIn(0f, 100f),
                onValueChange = { value ->
                    if (brightnessAuto) return@AppVerticalSlider
                    updateSliderValue(value)
                },
                onValueChangeFinished = {
                    commitSliderValue(sliderValue)
                },
                valueRange = 0f..100f,
                enabled = !brightnessAuto,
                height = 168.dp,
                accessibilityLabel = stringResource(R.string.brightness),
                accessibilityValue = brightnessValueDescription,
            )
            ReadMenuGlassIconButton(
                onClick = onTogglePosition,
                icon = Icons.Filled.SwapHoriz,
                colors = colors,
                backdrop = backdrop,
                menuConfig = menuConfig,
                glassEnabled = buttonGlassEnabled,
                contentDescription = stringResource(R.string.brightness_bar_position),
            )
        }
    } else {
        val buttonSize = if (buttonGlassEnabled) 48.dp else 40.dp
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ReadMenuGlassIconButton(
                onClick = ::toggleAuto,
                icon = Icons.Filled.BrightnessAuto,
                colors = colors,
                backdrop = backdrop,
                menuConfig = menuConfig,
                glassEnabled = buttonGlassEnabled,
                selected = brightnessAuto,
                contentDescription = stringResource(R.string.brightness_follow_system),
            )
            ReadMenuSlider(
                value = sliderValue.coerceIn(0f, 100f),
                onValueChange = { value ->
                    if (brightnessAuto) return@ReadMenuSlider
                    updateSliderValue(value)
                },
                onValueChangeFinished = {
                    commitSliderValue(sliderValue)
                },
                onValueCommit = ::commitSliderValue,
                valueRange = 0f..100f,
                enabled = !brightnessAuto,
                backdrop = backdrop,
                glassThumbEnabled = glassThumbEnabled,
                accessibilityLabel = stringResource(R.string.brightness),
                accessibilityValue = brightnessValueDescription,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp),
            )
            Spacer(Modifier.width(buttonSize))
        }
    }
}
