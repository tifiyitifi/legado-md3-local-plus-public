package io.legado.app.ui.book.read

import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import io.legado.app.data.repository.ReadSettingsRepository
import io.legado.app.help.coroutine.Coroutine
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File

/**
 * 阅读菜单按钮配置域（R2.2 续批）。
 *
 * 管顶栏/底栏按钮与「更多操作」菜单项的排序与开关，以及两处自定义图标的落盘。
 * 按钮列表本身仍住在 [ReadMenuConfig] 里（菜单栏各处直读，搬出去要改一大片 UI），
 * 故本 delegate **无自持状态**，和 [ReadConfigUpdateDelegate] 同形：一切读写经 [Host]。
 */
class ReadButtonConfigDelegate(
    private val context: Context,
    private val scope: CoroutineScope,
    private val readSettingsRepository: ReadSettingsRepository,
    private val host: Host,
) {

    interface Host {
        fun updateMenuConfig(transform: (ReadMenuConfig) -> ReadMenuConfig)

        /** 自定义图标落盘后走配置更新分发，通知菜单重读。 */
        fun applyConfigUpdate(update: ConfigUpdate)
    }

    /** 从 SharedPreferences 读回按钮配置，刷进 menuConfig。VM 构造时调一次。 */
    fun refresh() {
        migrateLegacyToolButtonPrefs()
        val titleBarButtons = loadButtonConfig(
            preferenceName = TITLE_BAR_ICON_PREFS,
            key = TITLE_BAR_ICON_KEY,
            defaultEnabled = DEFAULT_TITLE_BAR_ICON_IDS,
        )
        val progressSlotIds = loadProgressSlotIds()
        val bottomBarButtons = loadButtonConfig(
            preferenceName = TOOL_BUTTON_PREFS,
            key = TOOL_BUTTON_KEY,
            defaultEnabled = DEFAULT_BOTTOM_BAR_BUTTON_IDS,
        ).map { item ->
            // 停靠在进度条右侧的按钮不再占图标行；两边同时存在时以进度条为准
            if (item.id in progressSlotIds) item.copy(enabled = false) else item
        }
        val titleBarActions = loadButtonConfig(
            preferenceName = TITLE_BAR_ACTION_PREFS,
            key = TITLE_BAR_ACTION_KEY,
            defaultEnabled = DEFAULT_TITLE_BAR_ACTION_IDS,
        )
        host.updateMenuConfig {
            it.copy(
                titleBarButtons = titleBarButtons.toImmutableList(),
                bottomBarButtons = bottomBarButtons.toImmutableList(),
                titleBarActions = titleBarActions.toImmutableList(),
                chapterNav = chapterNav(),
                progressBarButtons = progressSlotIds.toImmutableList(),
                bottomBarPresets = loadBottomBarPresets().toImmutableList(),
            )
        }
    }

    fun saveTitleBarButtons(items: List<ReadBookButtonConfigItem>) {
        val normalized = normalizeButtonConfig(items)
        saveButtonConfig(TITLE_BAR_ICON_PREFS, TITLE_BAR_ICON_KEY, normalized)
        host.updateMenuConfig { it.copy(titleBarButtons = normalized.toImmutableList()) }
    }

    fun saveMenuButtons(
        items: List<ReadBookButtonConfigItem>,
        chapterNav: ChapterNavPlacement = chapterNav(),
        progressSlotIds: List<String> = loadProgressSlotIds(),
    ) {
        val slots = normalizeProgressSlotIds(progressSlotIds)
        val normalized = normalizeButtonConfig(items).map { item ->
            if (item.id in slots) item.copy(enabled = false) else item
        }
        saveButtonConfig(TOOL_BUTTON_PREFS, TOOL_BUTTON_KEY, normalized)
        saveChapterNav(chapterNav)
        saveProgressSlotIds(slots)
        host.updateMenuConfig {
            it.copy(
                bottomBarButtons = normalized.toImmutableList(),
                chapterNav = chapterNav,
                progressBarButtons = slots.toImmutableList(),
            )
        }
    }

    /** 用户预设池：立即落盘（预设是快照，不随配置页的取消回滚）。 */
    fun saveBottomBarPresets(presets: List<SavedBottomBarPreset>) {
        val normalized = normalizeSavedPresets(presets)
        toolButtonPrefs().edit()
            .putString(PRESETS_KEY, encodeBottomBarPresets(normalized))
            .apply()
        host.updateMenuConfig { it.copy(bottomBarPresets = normalized.toImmutableList()) }
    }

    /** 保存顶栏按钮的顺序与开关。 */
    fun saveTitleBarActions(items: List<ReadBookButtonConfigItem>) {
        val normalized = normalizeButtonConfig(items)
        saveButtonConfig(TITLE_BAR_ACTION_PREFS, TITLE_BAR_ACTION_KEY, normalized)
        host.updateMenuConfig { it.copy(titleBarActions = normalized.toImmutableList()) }
    }

    /**
     * 「更多操作」菜单项配置。与顶栏/底栏不同：存 DataStore（`moreActionsConfig`），
     * 未出现在配置串里的项默认**开启**（顶栏/底栏是默认关闭）。
     */
    fun saveMoreActions(items: List<ReadBookButtonConfigItem>) {
        val normalized = normalizeMoreActions(items)
        scope.launch {
            readSettingsRepository.update { settings ->
                settings.copy(
                    moreActionsConfig = normalized.joinToString(";") { "${it.id},${it.enabled}" }
                )
            }
        }
    }

    fun parseMoreActions(raw: String): List<ReadBookButtonConfigItem> {
        if (raw.isBlank()) return MoreActionIds.map { ReadBookButtonConfigItem(it, true) }
        val seen = mutableSetOf<String>()
        val items = raw.split(";").mapNotNull { token ->
            val parts = token.split(",")
            val id = parts.getOrNull(0)?.takeIf { it in MoreActionIds && seen.add(it) }
            val enabled = parts.getOrNull(1)?.toBooleanStrictOrNull()
            if (id != null && enabled != null) ReadBookButtonConfigItem(id, enabled) else null
        }.toMutableList()
        MoreActionIds.forEach { id ->
            if (seen.add(id)) items.add(ReadBookButtonConfigItem(id, true))
        }
        return items
    }

    private fun normalizeMoreActions(
        items: List<ReadBookButtonConfigItem>,
    ): List<ReadBookButtonConfigItem> {
        val seen = mutableSetOf<String>()
        val normalized = items.mapNotNull { item ->
            item.takeIf { it.id in MoreActionIds && seen.add(it.id) }
        }.toMutableList()
        MoreActionIds.forEach { id ->
            if (seen.add(id)) normalized.add(ReadBookButtonConfigItem(id, true))
        }
        return normalized
    }

    fun saveMenuCustomIcon(id: String, uri: Uri) {
        copyCustomIcon(id, uri, "read_menu_icons") { path ->
            ConfigUpdate.MenuCustomIcon(id, path)
        }
    }

    fun saveTitleBarCustomIcon(id: String, uri: Uri) {
        copyCustomIcon(id, uri, "title_bar_icons") { path ->
            ConfigUpdate.TitleBarCustomIcon(id, path)
        }
    }

    private fun copyCustomIcon(
        id: String,
        uri: Uri,
        directoryName: String,
        update: (path: String) -> ConfigUpdate,
    ) {
        Coroutine.async(scope, Dispatchers.IO) {
            val iconFile = File(context.filesDir, "$directoryName/$id.png")
            iconFile.parentFile?.mkdirs()
            context.contentResolver.openInputStream(uri)?.use { input ->
                iconFile.outputStream().use { output -> input.copyTo(output) }
            }
            host.applyConfigUpdate(update(iconFile.absolutePath))
        }
    }

    private fun loadButtonConfig(
        preferenceName: String,
        key: String,
        ids: List<String> = ReadMenuActionIds,
        defaultEnabled: Set<String> = DEFAULT_BOTTOM_BAR_BUTTON_IDS,
    ): List<ReadBookButtonConfigItem> {
        val prefs = context.getSharedPreferences(preferenceName, Context.MODE_PRIVATE)
        // 先按原样解析：旧版的本书/书架随机要在 normalize 里映射成 random_roam，
        // 这里不能提前用 ids 过滤，否则老配置的两个按钮会在这里就被丢掉。
        val raw = prefs.getString(key, null)
            ?.split(";")
            ?.mapNotNull { token ->
                val parts = token.split(",")
                val id = parts.getOrNull(0)?.takeIf { it.isNotBlank() }
                val enabled = parts.getOrNull(1)?.toBooleanStrictOrNull()
                if (id != null && enabled != null) {
                    ReadBookButtonConfigItem(id, enabled)
                } else {
                    null
                }
            }
            ?: emptyList()

        return if (raw.isEmpty()) {
            ids.map { id -> ReadBookButtonConfigItem(id = id, enabled = id in defaultEnabled) }
        } else {
            normalizeButtonConfig(raw, ids)
        }
    }

    /**
     * 只有全新安装（`tool_buttons` 无存值）才使用 v3 默认。
     * 老用户已有底栏配置但缺少新键时，补回旧行为：章节箭头在进度条两侧、进度槽为空。
     * 迁移只写缺失键，不覆盖用户已经保存过的选择。
     */
    private fun migrateLegacyToolButtonPrefs() {
        val prefs = toolButtonPrefs()
        val migration = planToolButtonConfigMigration(
            hasStoredToolButtons = prefs.contains(TOOL_BUTTON_KEY),
            hasChapterNav = prefs.contains(CHAPTER_NAV_KEY),
            hasProgressSlot = prefs.contains(PROGRESS_SLOT_KEY),
        )
        if (migration.chapterNav == null && migration.progressSlotIds == null) return
        prefs.edit {
            migration.chapterNav?.let { putString(CHAPTER_NAV_KEY, it.value) }
            migration.progressSlotIds?.let { putString(PROGRESS_SLOT_KEY, it.joinToString(";")) }
        }
    }

    fun chapterNav(): ChapterNavPlacement =
        toolButtonPrefs().getString(CHAPTER_NAV_KEY, null)
            ?.let(ChapterNavPlacement::fromValue)
            ?: ChapterNavPlacement.Catalog

    private fun saveChapterNav(placement: ChapterNavPlacement) {
        toolButtonPrefs().edit { putString(CHAPTER_NAV_KEY, placement.value) }
    }

    /**
     * 进度条右侧的按钮。没存过时跟随默认预设（v3 把「设置」停在那里），
     * 存过空串表示用户明确要把它放回图标行。
     */
    private fun loadProgressSlotIds(): List<String> {
        val raw = toolButtonPrefs().getString(PROGRESS_SLOT_KEY, null) ?: return DefaultProgressSlotIds
        return normalizeProgressSlotIds(raw.split(";").filter { it.isNotBlank() })
    }

    private fun saveProgressSlotIds(ids: List<String>) {
        toolButtonPrefs().edit { putString(PROGRESS_SLOT_KEY, ids.joinToString(";")) }
    }

    fun loadBottomBarPresets(): List<SavedBottomBarPreset> =
        decodeBottomBarPresets(toolButtonPrefs().getString(PRESETS_KEY, null))

    private fun toolButtonPrefs() =
        context.getSharedPreferences(TOOL_BUTTON_PREFS, Context.MODE_PRIVATE)

    private fun saveButtonConfig(
        preferenceName: String,
        key: String,
        items: List<ReadBookButtonConfigItem>,
    ) {
        val value = items.joinToString(";") { "${it.id},${it.enabled}" }
        context.getSharedPreferences(preferenceName, Context.MODE_PRIVATE)
            .edit()
            .putString(key, value)
            .apply()
    }

    /**
     * 归一化按钮配置：旧随机 id 映射成 `random_roam`，重复项按「任一启用即启用」合并，
     * 池里缺失的按钮补成停用并追加到末尾。位置取第一次出现处，保持用户排序。
     */
    private fun normalizeButtonConfig(
        items: List<ReadBookButtonConfigItem>,
        ids: List<String> = ReadMenuActionIds,
    ): List<ReadBookButtonConfigItem> = normalizeButtonConfigForIds(items, ids)

    private companion object {
        const val TITLE_BAR_ICON_PREFS = "title_bar_icons"
        const val TITLE_BAR_ICON_KEY = "icons"
        const val TOOL_BUTTON_PREFS = "tool_button_config"
        const val TOOL_BUTTON_KEY = "tool_buttons"
        const val CHAPTER_NAV_KEY = "chapter_nav"
        const val PROGRESS_SLOT_KEY = "progress_slot"
        const val PRESETS_KEY = "presets"
        const val TITLE_BAR_ACTION_PREFS = "title_bar_actions"
        const val TITLE_BAR_ACTION_KEY = "actions"

        /** v3 默认预设与「空底栏配置」必须一致，否则全新安装会显示成「自定义」。 */
        val DEFAULT_BOTTOM_BAR_BUTTON_IDS = DefaultBottomBarEnabledIds.toSet()

        /** 浮动图标行沿用经典按钮集，不要被底栏默认值带偏。 */
        val DEFAULT_TITLE_BAR_ICON_IDS = ClassicBottomBarEnabledIds.toSet()

        /**
         * 顶栏默认：下载、刷新、换源、更多菜单；
         * 目录规则（仅 TXT）与字符编码只对本地书生效，所以本地书默认仍是旧版那套。
         */
        val DEFAULT_TITLE_BAR_ACTION_IDS = setOf(
            "download",
            "refresh",
            "change_source",
            "toc_rule",
            "charset",
            "more_actions",
        )
    }
}

/** 需要补写的老配置键；null 表示该键已存在，不要覆盖。 */
internal data class ToolButtonConfigMigration(
    val chapterNav: ChapterNavPlacement?,
    val progressSlotIds: List<String>?,
)

/**
 * 按钮配置归一化（从 delegate 提出来的纯函数，便于单测）。
 *
 * 旧版的「本书随机」「书架随机」两个 id 都映射成 `random_roam`；两者同时存在时
 * 按「任一启用即启用」合并成一条，位置取第一次出现处。随后过滤未知 id、补齐池里
 * 缺失的停用项，落盘形态与配置页一致。
 */
internal fun normalizeButtonConfigForIds(
    items: List<ReadBookButtonConfigItem>,
    ids: List<String> = ReadMenuActionIds,
): List<ReadBookButtonConfigItem> {
    val merged = LinkedHashMap<String, ReadBookButtonConfigItem>()
    items.forEach { item ->
        val id = migrateLegacyRandomButtonId(item.id)
        if (id !in ids) return@forEach
        val existing = merged[id]
        merged[id] = if (existing == null) {
            ReadBookButtonConfigItem(id, item.enabled)
        } else {
            existing.copy(enabled = existing.enabled || item.enabled)
        }
    }
    val normalized = merged.values.toMutableList()
    ids.forEach { id ->
        if (id !in merged) normalized.add(ReadBookButtonConfigItem(id, false))
    }
    return normalized
}

/**
 * 老版本只存了 `tool_buttons`。它缺少章节箭头位置与进度槽键时按 V1 旧行为补齐；
 * 全新安装没有 `tool_buttons`，保持 v3 默认。
 */
internal fun planToolButtonConfigMigration(
    hasStoredToolButtons: Boolean,
    hasChapterNav: Boolean,
    hasProgressSlot: Boolean,
): ToolButtonConfigMigration {
    if (!hasStoredToolButtons) return ToolButtonConfigMigration(null, null)
    return ToolButtonConfigMigration(
        chapterNav = if (hasChapterNav) null else ChapterNavPlacement.Inline,
        progressSlotIds = if (hasProgressSlot) null else emptyList(),
    )
}
