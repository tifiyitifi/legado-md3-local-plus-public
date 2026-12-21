package io.legado.app.ui.book.read.sheet

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.legado.app.R
import io.legado.app.ui.book.read.BottomBarPresetMatch
import io.legado.app.ui.book.read.BuiltInBottomBarPreset
import io.legado.app.ui.book.read.ChapterNavButtonIds
import io.legado.app.ui.book.read.ChapterNavPlacement
import io.legado.app.ui.book.read.ConfigUpdate
import io.legado.app.ui.book.read.ReadBookButtonConfigItem
import io.legado.app.ui.book.read.ReadBookIntent
import io.legado.app.ui.book.read.SavedBottomBarPreset
import io.legado.app.ui.book.read.buttonConfigForEnabledIds
import io.legado.app.ui.book.read.enabledBottomBarIds
import io.legado.app.ui.book.read.matchBottomBarPreset
import io.legado.app.ui.theme.LegadoTheme
import io.legado.app.ui.widget.components.ReorderableConfigList
import io.legado.app.ui.widget.components.alert.AppAlertDialog
import io.legado.app.ui.widget.components.button.ToggleChip
import io.legado.app.ui.widget.components.button.series.SmallOutlinedButton
import io.legado.app.ui.widget.components.button.series.SmallPlainButton
import io.legado.app.ui.widget.components.dialog.TextListInputDialog
import io.legado.app.ui.widget.components.modalBottomSheet.AppModalBottomSheet
import io.legado.app.ui.widget.components.text.AppText
import java.util.UUID

/**
 * 底栏按钮配置页。
 *
 * 预设（v1/v2 + 用户自建）与按钮清单共用一份草稿：选预设只填充草稿，点「保存」才写配置；
 * 预设池本身（新建/重命名/覆盖/删除）立即落盘，避免「点了取消却把预设删了」的半提交。
 */
@Composable
internal fun BottomBarConfigSheet(
    show: Boolean,
    items: List<ReadBookButtonConfigItem>,
    customIcons: Map<String, String>,
    chapterNav: ChapterNavPlacement,
    progressSlotIds: List<String>,
    presets: List<SavedBottomBarPreset>,
    onDismissRequest: () -> Unit,
    onIntent: (ReadBookIntent) -> Unit,
) {
    val context = LocalContext.current
    // 只按 show 重置草稿：预设池变化（立即落盘）不能把正在编辑的按钮清掉。
    var draftItems by remember(show) { mutableStateOf(items) }
    var draftNav by remember(show) { mutableStateOf(chapterNav) }
    var draftProgressSlots by remember(show) { mutableStateOf(progressSlotIds) }
    var creatingPreset by remember(show) { mutableStateOf(false) }
    var renamingPreset by remember(show) { mutableStateOf<SavedBottomBarPreset?>(null) }
    var deletingPreset by remember(show) { mutableStateOf<SavedBottomBarPreset?>(null) }

    // 停靠在进度条右侧的按钮不参与图标行排序
    val gridItems = remember(draftItems, draftProgressSlots) {
        draftItems.filterNot { it.id in draftProgressSlots }
    }
    val enabledIds = remember(gridItems) { enabledBottomBarIds(gridItems) }
    val activePreset = remember(enabledIds, draftNav, draftProgressSlots, presets) {
        matchBottomBarPreset(enabledIds, draftNav, draftProgressSlots, presets)
    }
    val hiddenAutoNavHint = stringResource(R.string.bottom_bar_preset_nav_bottom_hidden)
    val entries = remember(gridItems, draftNav, hiddenAutoNavHint) {
        val base = buildButtonIconEntries(gridItems, context)
        if (draftNav == ChapterNavPlacement.Catalog) {
            base.map { entry ->
                if (entry.id in ChapterNavButtonIds) {
                    entry.copy(subtitle = hiddenAutoNavHint)
                } else {
                    entry
                }
            }
        } else {
            base
        }
    }
    val nextPresetName = stringResource(R.string.bottom_bar_preset_default_name, presets.size + 1)

    fun savePresets(updated: List<SavedBottomBarPreset>) {
        onIntent(ReadBookIntent.SaveBottomBarPresets(updated))
    }

    AppModalBottomSheet(
        show = show,
        onDismissRequest = onDismissRequest,
        title = stringResource(R.string.config_btn),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
        ) {
            BottomBarPresetSection(
                activePreset = activePreset,
                presets = presets,
                onApplyBuiltIn = { preset ->
                    draftItems = buttonConfigForEnabledIds(preset.enabledIds)
                    draftNav = preset.chapterNav
                    draftProgressSlots = preset.progressSlotIds
                },
                onApplySaved = { preset ->
                    draftItems = buttonConfigForEnabledIds(preset.enabledIds)
                    draftNav = preset.chapterNav
                    draftProgressSlots = preset.progressSlotIds
                },
                onCreate = { creatingPreset = true },
                onOverwrite = { preset ->
                    savePresets(
                        presets.map {
                            if (it.id == preset.id) {
                                it.copy(
                                    chapterNavValue = draftNav.value,
                                    enabledIds = enabledIds,
                                    progressSlotIds = draftProgressSlots,
                                )
                            } else {
                                it
                            }
                        }
                    )
                },
                onRename = { renamingPreset = it },
                onDelete = { deletingPreset = it },
            )

            ProgressSlotSection(
                docked = draftProgressSlots,
                onDockedChange = { updated ->
                    draftProgressSlots = updated
                    // 双向同步：停靠时从图标行停用，取消停靠时重新启用，避免按钮凭空消失
                    draftItems = draftItems.map { item ->
                        if (item.id == SETTING_ID) item.copy(enabled = SETTING_ID !in updated) else item
                    }
                },
            )

            ReorderableConfigList(
                initialEntries = entries,
                customIcons = customIcons,
                onSelectIcon = { id -> onIntent(ReadBookIntent.OpenMenuCustomIconPicker(id)) },
                onClearIcon = { id ->
                    onIntent(ReadBookIntent.UpdateConfig(ConfigUpdate.MenuCustomIcon(id, "")))
                },
                onDismiss = onDismissRequest,
                onConfirm = { confirmed ->
                    onIntent(
                        ReadBookIntent.SaveMenuButtonConfig(
                            items = confirmed.map { ReadBookButtonConfigItem(it.id, it.enabled) },
                            chapterNav = draftNav,
                            progressSlotIds = draftProgressSlots,
                        )
                    )
                    onDismissRequest()
                },
                reorderEnabledFirst = true,
                onEntriesChanged = { changed ->
                    draftItems = changed.map { ReadBookButtonConfigItem(it.id, it.enabled) }
                },
            )
        }
    }

    TextListInputDialog(
        show = creatingPreset,
        title = stringResource(R.string.bottom_bar_preset_new),
        hint = stringResource(R.string.bottom_bar_preset_name_hint),
        initialValue = nextPresetName,
        onDismissRequest = { creatingPreset = false },
        onConfirm = { name ->
            creatingPreset = false
            savePresets(
                presets + SavedBottomBarPreset(
                    id = UUID.randomUUID().toString(),
                    name = name.trim().ifBlank { nextPresetName },
                    chapterNavValue = draftNav.value,
                    enabledIds = enabledIds,
                    progressSlotIds = draftProgressSlots,
                )
            )
        },
    )

    TextListInputDialog(
        data = renamingPreset,
        title = stringResource(R.string.bottom_bar_preset_rename),
        hint = stringResource(R.string.bottom_bar_preset_name_hint),
        initialValue = { it.name },
        onDismissRequest = { renamingPreset = null },
        onConfirm = { preset, name ->
            renamingPreset = null
            savePresets(
                presets.map {
                    if (it.id == preset.id) {
                        it.copy(name = name.trim().ifBlank { preset.name })
                    } else {
                        it
                    }
                }
            )
        },
    )

    AppAlertDialog(
        show = deletingPreset != null,
        onDismissRequest = { deletingPreset = null },
        title = stringResource(R.string.bottom_bar_preset_delete),
        text = stringResource(
            R.string.bottom_bar_preset_delete_confirm,
            deletingPreset?.name.orEmpty(),
        ),
        confirmText = stringResource(R.string.delete),
        onConfirm = {
            deletingPreset?.let { target -> savePresets(presets.filterNot { it.id == target.id }) }
            deletingPreset = null
        },
        onDismiss = { deletingPreset = null },
    )
}

@Composable
private fun ProgressSlotSection(
    docked: List<String>,
    onDockedChange: (List<String>) -> Unit,
) {
    val selectedDescription = stringResource(R.string.a11y_state_selected)
    val unselectedDescription = stringResource(R.string.a11y_state_unselected)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        AppText(
            text = stringResource(R.string.bottom_bar_progress_slot),
            style = LegadoTheme.typography.labelMediumEmphasized,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 16.dp),
        ) {
            ToggleChip(
                label = stringResource(R.string.setting),
                selected = SETTING_ID in docked,
                onToggle = {
                    onDockedChange(
                        if (SETTING_ID in docked) emptyList() else listOf(SETTING_ID)
                    )
                },
                checkedContentDescription = selectedDescription,
                uncheckedContentDescription = unselectedDescription,
            )
        }
        AppText(
            text = stringResource(R.string.bottom_bar_progress_slot_hint),
            style = LegadoTheme.typography.labelSmall,
            color = LegadoTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
}

private const val SETTING_ID = "setting"

@Composable
private fun BottomBarPresetSection(
    activePreset: BottomBarPresetMatch?,
    presets: List<SavedBottomBarPreset>,
    onApplyBuiltIn: (BuiltInBottomBarPreset) -> Unit,
    onApplySaved: (SavedBottomBarPreset) -> Unit,
    onCreate: () -> Unit,
    onOverwrite: (SavedBottomBarPreset) -> Unit,
    onRename: (SavedBottomBarPreset) -> Unit,
    onDelete: (SavedBottomBarPreset) -> Unit,
) {
    val selectedDescription = stringResource(R.string.a11y_state_selected)
    val unselectedDescription = stringResource(R.string.a11y_state_unselected)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        AppText(
            text = stringResource(R.string.bottom_bar_preset),
            style = LegadoTheme.typography.labelMediumEmphasized,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            contentPadding = PaddingValues(horizontal = 16.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(BuiltInBottomBarPreset.entries, key = { it.id }) { preset ->
                ToggleChip(
                    label = stringResource(preset.titleRes),
                    selected = (activePreset as? BottomBarPresetMatch.BuiltIn)?.preset == preset,
                    onToggle = { onApplyBuiltIn(preset) },
                    checkedContentDescription = selectedDescription,
                    uncheckedContentDescription = unselectedDescription,
                )
            }
            items(presets, key = { it.id }) { preset ->
                ToggleChip(
                    label = preset.name,
                    selected = (activePreset as? BottomBarPresetMatch.Saved)?.preset?.id == preset.id,
                    onToggle = { onApplySaved(preset) },
                    checkedContentDescription = selectedDescription,
                    uncheckedContentDescription = unselectedDescription,
                )
            }
            item(key = "save_as_preset") {
                SmallOutlinedButton(
                    onClick = onCreate,
                    text = stringResource(R.string.bottom_bar_preset_save),
                )
            }
        }
        when (activePreset) {
            null -> {
                AppText(
                    text = stringResource(R.string.bottom_bar_preset_custom_hint),
                    style = LegadoTheme.typography.labelSmall,
                    color = LegadoTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }

            is BottomBarPresetMatch.BuiltIn -> {
                AppText(
                    text = stringResource(activePreset.preset.descriptionRes),
                    style = LegadoTheme.typography.labelSmall,
                    color = LegadoTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }

            is BottomBarPresetMatch.Saved -> {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(horizontal = 12.dp),
                ) {
                    SmallPlainButton(
                        onClick = { onOverwrite(activePreset.preset) },
                        text = stringResource(R.string.bottom_bar_preset_overwrite),
                    )
                    SmallPlainButton(
                        onClick = { onRename(activePreset.preset) },
                        text = stringResource(R.string.bottom_bar_preset_rename),
                    )
                    SmallPlainButton(
                        onClick = { onDelete(activePreset.preset) },
                        text = stringResource(R.string.delete),
                        contentColor = LegadoTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}
