package io.legado.app.ui.book.read

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.RadioButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.legado.app.R
import io.legado.app.data.entities.Book
import io.legado.app.feature.reader.core.random.RandomRoamFadeEffect
import io.legado.app.feature.reader.core.random.RandomRoamPadAction
import io.legado.app.feature.reader.core.random.RandomRoamPadAppearance
import io.legado.app.feature.reader.core.random.RandomRoamPadLayout
import io.legado.app.feature.reader.core.random.RandomRoamScope
import io.legado.app.feature.reader.core.random.RandomRoamScopeChoice
import io.legado.app.ui.theme.LegadoTheme
import io.legado.app.ui.widget.components.alert.AppAlertDialog
import io.legado.app.ui.widget.components.button.series.SmallPlainButton
import io.legado.app.ui.widget.components.modalBottomSheet.AppModalBottomSheet
import io.legado.app.ui.widget.components.settingItem.SliderSettingItem
import io.legado.app.ui.widget.components.settingItem.SwitchSettingItem
import io.legado.app.ui.widget.components.settingItem.TinySettingItem
import io.legado.app.ui.widget.components.text.AppText
import kotlin.math.roundToInt

/**
 * 浮窗设置：固定信息行预览 + 3×3 动作格 + 可用动作 + 随机范围。
 *
 * 交互照 aves 的控制面板编辑器：点格子选动作，已用动作在别处禁用；关闭/设置必需但可以移动。
 */
@Composable
internal fun RandomRoamPadSettingsSheet(
    show: Boolean,
    layout: RandomRoamPadLayout,
    appearance: RandomRoamPadAppearance,
    scope: RandomRoamScope,
    scopeEnabled: Boolean,
    readerState: ReadBookUiState,
    book: Book?,
    bookDirectory: RandomRoamBookDirectory?,
    bookDirectoryResolved: Boolean,
    onDismiss: () -> Unit,
    onSaveLayout: (RandomRoamPadLayout) -> Unit,
    onSaveAppearance: (RandomRoamPadAppearance) -> Unit,
    onSelectScope: (RandomRoamScopeChoice) -> Unit,
) {
    val context = LocalContext.current
    val catalog = remember(readerState, scope) {
        buildRandomRoamPadActionCatalog(
            context = context,
            readerState = readerState,
            eyeProtectionActive = false,
            scope = scope,
        )
    }
    val infoByAction = remember(catalog) { catalog.associateBy { it.action } }
    var pickerSlot by remember(show) { mutableStateOf<Int?>(null) }
    var confirmReset by remember(show) { mutableStateOf(false) }

    AppModalBottomSheet(
        show = show,
        onDismissRequest = onDismiss,
        title = stringResource(R.string.random_roam_pad_settings_title),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AppText(
                text = stringResource(R.string.random_roam_pad_settings_banner),
                style = LegadoTheme.typography.labelSmall,
                color = LegadoTheme.colorScheme.onSurfaceVariant,
            )
            InfoPreviewRow(readerState = readerState, book = book)
            AppText(
                text = stringResource(R.string.random_roam_pad_layout),
                style = LegadoTheme.typography.labelMediumEmphasized,
            )
            SlotGrid(
                layout = layout,
                infoByAction = infoByAction,
                onSlotClick = { index -> pickerSlot = index },
            )
            AppText(
                text = stringResource(R.string.random_roam_pad_available),
                style = LegadoTheme.typography.labelMediumEmphasized,
            )
            AvailableActions(
                layout = layout,
                catalog = catalog,
                onAdd = { action -> onSaveLayout(layout.withActionAdded(action)) },
            )
            AppText(
                text = stringResource(R.string.random_roam_scope_title),
                style = LegadoTheme.typography.labelMediumEmphasized,
            )
            RandomRoamScopeOptions(
                current = scope,
                currentDirectory = bookDirectory,
                currentDirectoryResolved = bookDirectoryResolved,
                enabled = scopeEnabled,
                onSelect = onSelectScope,
            )
            RandomRoamAppearanceOptions(
                appearance = appearance,
                onChange = onSaveAppearance,
            )
            SmallPlainButton(
                onClick = { confirmReset = true },
                text = stringResource(R.string.random_roam_pad_reset),
            )
        }
    }

    ActionPickerDialog(
        slot = pickerSlot,
        layout = layout,
        catalog = catalog,
        onDismiss = { pickerSlot = null },
        onSaveLayout = { next ->
            onSaveLayout(next)
            pickerSlot = null
        },
    )

    AppAlertDialog(
        show = confirmReset,
        onDismissRequest = { confirmReset = false },
        title = stringResource(R.string.random_roam_pad_reset),
        text = stringResource(R.string.random_roam_pad_reset_confirm),
        confirmText = stringResource(R.string.random_roam_pad_reset),
        onConfirm = {
            confirmReset = false
            onSaveLayout(RandomRoamPadLayout.Default)
        },
        onDismiss = { confirmReset = false },
    )
}

@Composable
private fun InfoPreviewRow(readerState: ReadBookUiState, book: Book?) {
    val bookName = book?.name?.takeIf { it.isNotBlank() }
        ?: readerState.bookName.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.random_roam)
    val chapterIndex = readerState.durChapterIndex.coerceAtLeast(0)
    val chapter = readerState.chapterName.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.random_roam_chapter_format, chapterIndex + 1)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(LegadoTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        AppText(text = bookName, style = LegadoTheme.typography.labelMediumEmphasized)
        AppText(
            text = chapter,
            style = LegadoTheme.typography.labelSmall,
            color = LegadoTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SlotGrid(
    layout: RandomRoamPadLayout,
    infoByAction: Map<RandomRoamPadAction, RandomRoamPadActionInfo>,
    onSlotClick: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        repeat(RandomRoamPadLayout.Rows) { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                repeat(RandomRoamPadLayout.Columns) { column ->
                    val index = row * RandomRoamPadLayout.Columns + column
                    val action = layout.actionAt(index)
                    val info = action?.let(infoByAction::get)
                    SlotCell(
                        index = index,
                        action = action,
                        info = info,
                        required = action?.let(layout::isRequired) == true,
                        onClick = { onSlotClick(index) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun SlotCell(
    index: Int,
    action: RandomRoamPadAction?,
    info: RandomRoamPadActionInfo?,
    required: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val row = index / RandomRoamPadLayout.Columns + 1
    val column = index % RandomRoamPadLayout.Columns + 1
    val label = info?.label ?: action?.storageKey ?: stringResource(R.string.random_roam_pad_empty)
    val description = when {
        action == null -> stringResource(R.string.random_roam_slot_empty_a11y, row, column)
        required -> stringResource(
            R.string.random_roam_slot_action_required_a11y,
            row,
            column,
            label,
        )
        else -> stringResource(R.string.random_roam_slot_action_a11y, row, column, label)
    }
    Column(
        modifier = modifier
            .height(72.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(LegadoTheme.colorScheme.surfaceVariant)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = description }
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (action == null) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = null,
                tint = LegadoTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        } else {
            Icon(
                imageVector = info?.icon ?: Icons.Default.Add,
                contentDescription = null,
                tint = LegadoTheme.colorScheme.onSurface,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppText(
                text = label,
                modifier = Modifier.weight(1f, fill = false),
                fontSize = 11.sp,
                maxLines = 1,
                textAlign = TextAlign.Center,
                overflow = TextOverflow.Ellipsis,
                color = LegadoTheme.colorScheme.onSurface,
            )
            if (required) {
                Spacer(Modifier.width(2.dp))
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = stringResource(R.string.random_roam_locked_a11y),
                    tint = LegadoTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(11.dp),
                )
            }
        }
    }
}

@Composable
private fun AvailableActions(
    layout: RandomRoamPadLayout,
    catalog: List<RandomRoamPadActionInfo>,
    onAdd: (RandomRoamPadAction) -> Unit,
) {
    val used = layout.actions.toSet()
    val available = catalog.filterNot { it.action in used }
    if (available.isEmpty() || layout.firstEmptySlot < 0) {
        AppText(
            text = stringResource(R.string.random_roam_pad_full),
            style = LegadoTheme.typography.labelSmall,
            color = LegadoTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    Column {
        available.forEach { info ->
            val addDescription = stringResource(R.string.random_roam_add_action_a11y, info.label)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button) { onAdd(info.action) }
                    .semantics(mergeDescendants = true) {
                        contentDescription = addDescription
                    }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = info.icon,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    AppText(text = info.label)
                    info.subtitle?.let {
                        AppText(
                            text = it,
                            style = LegadoTheme.typography.labelSmall,
                            color = LegadoTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    tint = LegadoTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun ActionPickerDialog(
    slot: Int?,
    layout: RandomRoamPadLayout,
    catalog: List<RandomRoamPadActionInfo>,
    onDismiss: () -> Unit,
    onSaveLayout: (RandomRoamPadLayout) -> Unit,
) {
    val target = slot ?: return
    val current = layout.actionAt(target)
    val usedElsewhere = remember(layout, target) {
        layout.actions.toSet() - setOfNotNull(current)
    }
    // 满格时不能通过替换必需动作来“挪位”，否则 safe() 会悄悄挤掉另一个用户动作。
    val requiredMoveBlocked = current?.let(layout::isRequired) == true &&
        layout.firstEmptySlot < 0
    AppAlertDialog(
        show = true,
        onDismissRequest = onDismiss,
        title = stringResource(R.string.random_roam_pad_pick_title),
        onDismiss = onDismiss,
        content = {
            Column {
                if (requiredMoveBlocked) {
                    AppText(
                        text = stringResource(R.string.random_roam_pad_full),
                        style = LegadoTheme.typography.labelSmall,
                        color = LegadoTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (current != null && layout.canClear(target)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSaveLayout(layout.withSlot(target, null)) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null)
                        Spacer(Modifier.width(12.dp))
                        AppText(stringResource(R.string.random_roam_pad_clear))
                    }
                }
                catalog.forEach { info ->
                    val used = info.action in usedElsewhere
                    val selectable = !used && !requiredMoveBlocked
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable(enabled = selectable) {
                                onSaveLayout(layout.withSlot(target, info.action))
                            }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = info.icon,
                            contentDescription = null,
                            tint = if (used) {
                                LegadoTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                            } else {
                                LegadoTheme.colorScheme.onSurface
                            },
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            AppText(
                                text = info.label,
                                color = if (used) {
                                    LegadoTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                                } else {
                                    LegadoTheme.colorScheme.onSurface
                                },
                            )
                            info.subtitle?.let {
                                AppText(
                                    text = it,
                                    style = LegadoTheme.typography.labelSmall,
                                    color = LegadoTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (info.action == current) {
                            Icon(Icons.Default.Check, contentDescription = null)
                        } else if (used) {
                            Icon(
                                Icons.Default.Lock,
                                contentDescription = stringResource(R.string.random_roam_locked_a11y),
                                tint = LegadoTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
    )
}

/** 「浮窗防遮挡」的配置区：自动动作、系统缩放、已知问题和直接防遮终态。 */
@Composable
private fun RandomRoamAppearanceOptions(
    appearance: RandomRoamPadAppearance,
    onChange: (RandomRoamPadAppearance) -> Unit,
) {
    val resources = LocalResources.current
    var knownIssuesExpanded by rememberSaveable { mutableStateOf(false) }

    AppText(
        text = stringResource(R.string.random_roam_fade_title),
        style = LegadoTheme.typography.labelMediumEmphasized,
    )
    SwitchSettingItem(
        title = stringResource(R.string.random_roam_fade_enable),
        description = stringResource(R.string.random_roam_fade_enable_summary),
        checked = appearance.autoBlockEnabled,
        onCheckedChange = { onChange(appearance.copy(autoBlockEnabled = it)) },
    )
    if (appearance.autoBlockEnabled) {
        SliderSettingItem(
            title = stringResource(R.string.random_roam_fade_delay),
            value = appearance.startDelaySeconds.toFloat(),
            defaultValue = RandomRoamPadAppearance.DefaultStartDelaySeconds.toFloat(),
            valueRange = RandomRoamPadAppearance.MinSeconds.toFloat()..
                RandomRoamPadAppearance.MaxStartDelaySeconds.toFloat(),
            steps = RandomRoamPadAppearance.MaxStartDelaySeconds - 2,
            valueLabel = { value ->
                resources.getString(R.string.random_roam_fade_seconds_value, value.roundToInt())
            },
            onValueChange = { value ->
                onChange(appearance.copy(startDelaySeconds = value.roundToInt()).normalized())
            },
        )
        AppText(
            text = stringResource(R.string.random_roam_fade_section),
            style = LegadoTheme.typography.labelMediumEmphasized,
        )
        SwitchSettingItem(
            title = stringResource(R.string.random_roam_fade_toggle),
            checked = appearance.autoFadeEnabled,
            onCheckedChange = { onChange(appearance.copy(autoFadeEnabled = it)) },
        )
        if (appearance.autoFadeEnabled) {
            BlockAlphaSlider(
                title = stringResource(R.string.random_roam_fade_alpha),
                alpha = appearance.autoFadeTargetAlpha,
                onChange = { alpha ->
                    onChange(appearance.copy(autoFadeTargetAlpha = alpha).normalized())
                },
            )
            BlockEffectChoices(
                effect = appearance.autoFadeEffect,
                onSelect = { onChange(appearance.copy(autoFadeEffect = it)) },
            )
            if (appearance.autoFadeEffect == RandomRoamFadeEffect.Gradient) {
                BlockDurationSlider(
                    title = stringResource(R.string.random_roam_fade_duration),
                    seconds = appearance.autoFadeDurationSeconds,
                    defaultValue = RandomRoamPadAppearance.DefaultFadeDurationSeconds,
                    onChange = { seconds ->
                        onChange(appearance.copy(autoFadeDurationSeconds = seconds).normalized())
                    },
                )
            }
        }
        AppText(
            text = stringResource(R.string.random_roam_fade_collapse),
            style = LegadoTheme.typography.labelMediumEmphasized,
        )
        SwitchSettingItem(
            title = stringResource(R.string.random_roam_fade_collapse_icon),
            description = stringResource(R.string.random_roam_fade_collapse_icon_summary),
            checked = appearance.autoCollapseEnabled,
            onCheckedChange = { onChange(appearance.copy(autoCollapseEnabled = it)) },
        )
        if (appearance.autoCollapseEnabled) {
            BlockEffectChoices(
                effect = appearance.autoCollapseEffect,
                onSelect = { onChange(appearance.copy(autoCollapseEffect = it)) },
            )
            if (appearance.autoCollapseEffect == RandomRoamFadeEffect.Gradient) {
                BlockDurationSlider(
                    title = stringResource(R.string.random_roam_fade_collapse_duration),
                    seconds = appearance.autoCollapseDurationSeconds,
                    defaultValue = RandomRoamPadAppearance.DefaultCollapseDurationSeconds,
                    onChange = { seconds ->
                        onChange(
                            appearance.copy(autoCollapseDurationSeconds = seconds).normalized(),
                        )
                    },
                )
            }
        }
    }
    SwitchSettingItem(
        title = stringResource(R.string.random_roam_fade_ignore_system_scale),
        description = stringResource(R.string.random_roam_fade_ignore_system_scale_summary),
        checked = appearance.ignoreSystemMotionScale,
        onCheckedChange = { onChange(appearance.copy(ignoreSystemMotionScale = it)) },
    )
    TinySettingItem(
        title = stringResource(R.string.random_roam_fade_known_issues),
        expanded = knownIssuesExpanded,
        onExpandChange = { knownIssuesExpanded = it },
        expandContent = {
            AppText(
                text = stringResource(R.string.random_roam_fade_known_issue),
                style = LegadoTheme.typography.labelSmall,
                color = LegadoTheme.colorScheme.onSurfaceVariant,
            )
        },
    )

    AppText(
        text = stringResource(R.string.random_roam_fade_manual_title),
        style = LegadoTheme.typography.labelMediumEmphasized,
    )
    AppText(
        text = stringResource(R.string.random_roam_fade_manual_summary),
        style = LegadoTheme.typography.labelSmall,
        color = LegadoTheme.colorScheme.onSurfaceVariant,
    )
    SwitchSettingItem(
        title = stringResource(R.string.random_roam_fade_toggle),
        checked = appearance.manualFadeEnabled,
        onCheckedChange = { onChange(appearance.copy(manualFadeEnabled = it)) },
    )
    if (appearance.manualFadeEnabled) {
        BlockAlphaSlider(
            title = stringResource(R.string.random_roam_fade_manual_alpha),
            alpha = appearance.manualTargetAlpha,
            onChange = { alpha ->
                onChange(appearance.copy(manualTargetAlpha = alpha).normalized())
            },
        )
    }
    SwitchSettingItem(
        title = stringResource(R.string.random_roam_fade_manual_collapse),
        checked = appearance.manualCollapseEnabled,
        onCheckedChange = { onChange(appearance.copy(manualCollapseEnabled = it)) },
    )
    SmallPlainButton(
        onClick = { onChange(RandomRoamPadAppearance.Default) },
        text = stringResource(R.string.random_roam_fade_reset),
    )
}

/** 目标透明度的百分比滑杆。 */
@Composable
private fun BlockAlphaSlider(
    title: String,
    alpha: Float,
    onChange: (Float) -> Unit,
) {
    SliderSettingItem(
        title = title,
        value = (alpha * 100).roundToInt().toFloat(),
        defaultValue = (RandomRoamPadAppearance.DefaultTargetAlpha * 100).roundToInt().toFloat(),
        valueRange = (RandomRoamPadAppearance.MinTargetAlpha * 100)..
            (RandomRoamPadAppearance.MaxTargetAlpha * 100),
        steps = 17,
        valueLabel = { value -> "${value.roundToInt()}%" },
        onValueChange = { value -> onChange(value / 100f) },
    )
}

/** 过渡效果的单选：渐变 / 瞬时。 */
@Composable
private fun BlockEffectChoices(
    effect: RandomRoamFadeEffect,
    onSelect: (RandomRoamFadeEffect) -> Unit,
) {
    AppText(
        text = stringResource(R.string.random_roam_fade_effect),
        style = LegadoTheme.typography.labelMediumEmphasized,
    )
    RandomRoamAppearanceChoice(
        title = stringResource(R.string.random_roam_fade_effect_gradient),
        selected = effect == RandomRoamFadeEffect.Gradient,
        onClick = { onSelect(RandomRoamFadeEffect.Gradient) },
    )
    RandomRoamAppearanceChoice(
        title = stringResource(R.string.random_roam_fade_effect_instant),
        selected = effect == RandomRoamFadeEffect.Instant,
        onClick = { onSelect(RandomRoamFadeEffect.Instant) },
    )
}

/** 1-10 秒的动画时长滑杆。 */
@Composable
private fun BlockDurationSlider(
    title: String,
    seconds: Int,
    defaultValue: Int,
    onChange: (Int) -> Unit,
) {
    val resources = LocalResources.current
    SliderSettingItem(
        title = title,
        value = seconds.toFloat(),
        defaultValue = defaultValue.toFloat(),
        valueRange = RandomRoamPadAppearance.MinSeconds.toFloat()..
            RandomRoamPadAppearance.MaxDurationSeconds.toFloat(),
        steps = RandomRoamPadAppearance.MaxDurationSeconds - 2,
        valueLabel = { value ->
            resources.getString(R.string.random_roam_fade_seconds_value, value.roundToInt())
        },
        onValueChange = { value -> onChange(value.roundToInt()) },
    )
}

@Composable
private fun RandomRoamAppearanceChoice(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    description: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            AppText(text = title)
            description?.let {
                AppText(
                    text = it,
                    style = LegadoTheme.typography.labelSmall,
                    color = LegadoTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * 五个范围选项。
 *
 * 目录项在点击时抓取当前书所在目录，之后跨书或进入子目录都不会自动更新；选中态只比较
 * 当前 active scope 自己的 sourceId/path/recursive，不再跟随当前书目录。当前书目录只用于
 * “点击后会抓取哪个目录”的预览。
 */
@Composable
internal fun RandomRoamScopeOptions(
    current: RandomRoamScope,
    currentDirectory: RandomRoamBookDirectory?,
    currentDirectoryResolved: Boolean,
    enabled: Boolean = true,
    onSelect: (RandomRoamScopeChoice) -> Unit,
) {
    val activeDirectory = current as? RandomRoamScope.LocalDirectory
    val currentDirectoryPath = currentDirectory?.let { directory ->
        directory.displayPath.takeIf { it.isNotBlank() }
            ?: directory.path.ifBlank { "/" }
    }
    val options = listOf(
        RandomRoamScopeChoice.Bookshelf to R.string.random_roam_scope_bookshelf,
        RandomRoamScopeChoice.LocalShelf to R.string.random_roam_scope_local,
        RandomRoamScopeChoice.LocalAndBookshelf to R.string.random_roam_scope_combined,
        RandomRoamScopeChoice.CurrentDirectoryRecursive to
            R.string.random_roam_scope_current_dir_recursive,
        RandomRoamScopeChoice.CurrentDirectoryNonRecursive to
            R.string.random_roam_scope_current_dir_non_recursive,
    )
    Column {
        AppText(
            text = activeDirectory?.let { directory ->
                val path = directory.displayPath.ifBlank { directory.path }.ifBlank { "/" }
                stringResource(
                    if (directory.recursive) {
                        R.string.random_roam_scope_active_directory_recursive
                    } else {
                        R.string.random_roam_scope_active_directory_non_recursive
                    },
                    path,
                )
            } ?: stringResource(R.string.random_roam_scope_no_directory_set),
            style = LegadoTheme.typography.labelSmall,
            color = LegadoTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        options.forEach { (choice, titleRes) ->
            val isDirectory = choice == RandomRoamScopeChoice.CurrentDirectoryRecursive ||
                choice == RandomRoamScopeChoice.CurrentDirectoryNonRecursive
            val recursive = choice == RandomRoamScopeChoice.CurrentDirectoryRecursive
            val selected = when (choice) {
                RandomRoamScopeChoice.Bookshelf -> current == RandomRoamScope.Bookshelf
                RandomRoamScopeChoice.LocalShelf -> current == RandomRoamScope.LocalShelf
                RandomRoamScopeChoice.LocalAndBookshelf ->
                    current == RandomRoamScope.LocalAndBookshelf

                RandomRoamScopeChoice.CurrentDirectoryRecursive,
                RandomRoamScopeChoice.CurrentDirectoryNonRecursive ->
                    isDirectoryScopeSelected(current, recursive)
            }
            val captureAvailable = currentDirectory != null
            // 已选中的目录范围即使当前书不可定位也要保持可用；再次点击只在能抓取时更新。
            val optionEnabled = enabled && (!isDirectory || selected || captureAvailable)
            val directoryHint = if (isDirectory) {
                when {
                    selected && !captureAvailable && currentDirectoryResolved ->
                        stringResource(R.string.random_roam_scope_capture_unavailable_keep)
                    selected -> null
                    currentDirectoryPath != null ->
                        stringResource(R.string.random_roam_scope_capture_preview, currentDirectoryPath)
                    currentDirectoryResolved ->
                        stringResource(R.string.random_roam_scope_capture_unavailable)
                    else ->
                        stringResource(R.string.random_roam_scope_directory_resolving)
                }
            } else {
                null
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(
                        selected = selected,
                        enabled = optionEnabled,
                        role = Role.RadioButton,
                        onClick = {
                            if (!isDirectory || captureAvailable || !selected) {
                                onSelect(choice)
                            }
                        },
                    )
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = selected, onClick = null, enabled = optionEnabled)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    AppText(
                        text = stringResource(titleRes),
                        color = if (optionEnabled) {
                            LegadoTheme.colorScheme.onSurface
                        } else {
                            LegadoTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                        },
                    )
                    directoryHint?.let {
                        AppText(
                            text = it,
                            style = LegadoTheme.typography.labelSmall,
                            color = LegadoTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        if (activeDirectory != null) {
            AppText(
                text = stringResource(R.string.random_roam_scope_directory_pinned_hint),
                style = LegadoTheme.typography.labelSmall,
                color = LegadoTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * 目录选项的选中态只看 active scope 自己的递归设置。
 *
 * 目录范围是点击时抓取的快照；当前书之后进入子目录或换到别的源，都不应让已抓取的
 * 范围显示为未选中。
 */
internal fun isDirectoryScopeSelected(
    current: RandomRoamScope,
    recursive: Boolean,
): Boolean = current is RandomRoamScope.LocalDirectory && current.recursive == recursive
