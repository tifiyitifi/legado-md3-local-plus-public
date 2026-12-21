package io.legado.app.ui.book.read

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import io.legado.app.R
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 底栏章节箭头位置。
 *
 * 箭头本身不是按钮配置的一部分：`inline` 时渲染在进度条两侧（旧行为），
 * `catalog` 时和目录按钮组成不可拆分的「上一章 | 目录 | 下一章」组，`hidden` 时不显示。
 * 预设会把按钮清单和这个位置一起切换。
 */
enum class ChapterNavPlacement(val value: String) {
    Inline("inline"),
    Catalog("catalog"),
    Hidden("hidden"),
    ;

    companion object {
        fun fromValue(value: String?): ChapterNavPlacement =
            entries.firstOrNull { entry ->
                entry.value == value || (entry == Catalog && value == "bottom")
            } ?: Inline
    }
}

/**
 * 内置预设是**代码**，不是存储行（对齐 Aves 的 `0016-starter-presets-are-code-not-rows`）：
 * 标签跟随 locale、不需要 schema/迁移，用户改任何一项就显示「自定义」。
 */
enum class BuiltInBottomBarPreset(
    val id: String,
    @StringRes val titleRes: Int,
    @StringRes val descriptionRes: Int,
    val chapterNav: ChapterNavPlacement,
    val enabledIds: List<String>,
    /** 停靠到进度条右侧的按钮；与 [enabledIds]（图标行）互斥。 */
    val progressSlotIds: List<String> = emptyList(),
) {
    V3(
        id = "v3",
        titleRes = R.string.bottom_bar_preset_v3,
        descriptionRes = R.string.bottom_bar_preset_v3_desc,
        chapterNav = ChapterNavPlacement.Catalog,
        enabledIds = DefaultBottomBarEnabledIds,
        progressSlotIds = DefaultProgressSlotIds,
    ),
    V1(
        id = "v1",
        titleRes = R.string.bottom_bar_preset_v1,
        descriptionRes = R.string.bottom_bar_preset_v1_desc,
        chapterNav = ChapterNavPlacement.Inline,
        enabledIds = ClassicBottomBarEnabledIds,
    ),
    V2(
        id = "v2",
        titleRes = R.string.bottom_bar_preset_v2,
        descriptionRes = R.string.bottom_bar_preset_v2_desc,
        chapterNav = ChapterNavPlacement.Catalog,
        enabledIds = ClassicBottomBarEnabledIds,
    ),
    ;
}

/**
 * 用户保存的一套底栏布局快照。
 *
 * 只存启用项及其顺序：未启用项由 [buttonConfigForEnabledIds] 按当前按钮池补回，
 * 这样以后新增按钮不会让老预设丢项或报错。
 *
 * `enabledIds` 用普通 `List`：它是持久化/数据侧模型，跨进 Compose 边界时由
 * `ReadMenuConfig.bottomBarPresets` 的 `ImmutableList` 承载；对象整体替换、从不原地修改。
 */
@Immutable
@Serializable
data class SavedBottomBarPreset(
    val id: String,
    val name: String = "",
    val chapterNavValue: String = ChapterNavPlacement.Inline.value,
    val enabledIds: List<String> = emptyList(),
    /** 快照里的进度条右侧按钮，应用预设时一起恢复。 */
    val progressSlotIds: List<String> = emptyList(),
) {
    val chapterNav: ChapterNavPlacement get() = ChapterNavPlacement.fromValue(chapterNavValue)
}

/** v1/v2 的经典按钮清单；始终与 `ReadMenuActionIds` 的相对顺序一致。 */
internal val ClassicBottomBarEnabledIds = listOf(
    "search",
    "auto_page",
    "catalog",
    "read_aloud",
    "setting",
)

/**
 * v3（默认预设）的图标行：搜索、目录（两侧带章节箭头）、随机漫游，外加合并后的书籍管理。
 * 设置按钮不在这一行，它停靠在进度条右侧（见 [DefaultProgressSlotIds]）。
 */
internal val DefaultBottomBarEnabledIds = listOf(
    "search",
    "catalog",
    "random_roam",
    "book_manage",
)

/**
 * 旧版的「本书随机」「书架随机」两个按钮已合并成漫游面板。
 * 老配置与老预设读取时统一映射成 [RandomRoamButtonId]，避免按钮静默消失。
 */
internal const val RandomRoamButtonId = "random_roam"

internal fun migrateLegacyRandomButtonId(id: String): String = when (id) {
    "random_book_position", "random_shelf_book" -> RandomRoamButtonId
    else -> id
}

/** 目前只有「设置」适合停靠在进度条右侧：图标行放不下时才需要它。 */
internal val ProgressSlotButtonIds = setOf("setting")

internal val DefaultProgressSlotIds = listOf("setting")

/** 被底栏两侧箭头占用的按钮：`bottom` 预设下不再在图标网格里重复出现。 */
internal val ChapterNavButtonIds = setOf("prev_chapter", "next_chapter")

/**
 * 当前生效的预设：内置优先，其次用户预设；都不匹配返回 null（UI 显示「自定义」）。
 *
 * 只比较“启用项有序列表 + 箭头位置 + 进度条右侧按钮”，未启用项的顺序不影响判定 ——
 * 归一会把它们挂到末尾。
 */
internal fun matchBottomBarPreset(
    enabledIds: List<String>,
    chapterNav: ChapterNavPlacement,
    progressSlotIds: List<String>,
    savedPresets: List<SavedBottomBarPreset> = emptyList(),
): BottomBarPresetMatch? {
    BuiltInBottomBarPreset.entries
        .firstOrNull {
            it.chapterNav == chapterNav &&
                it.enabledIds == enabledIds &&
                it.progressSlotIds == progressSlotIds
        }
        ?.let { return BottomBarPresetMatch.BuiltIn(it) }
    savedPresets
        .firstOrNull {
            it.chapterNav == chapterNav &&
                it.enabledIds == enabledIds &&
                it.progressSlotIds == progressSlotIds
        }
        ?.let { return BottomBarPresetMatch.Saved(it) }
    return null
}

internal sealed interface BottomBarPresetMatch {
    data class BuiltIn(val preset: BuiltInBottomBarPreset) : BottomBarPresetMatch
    data class Saved(val preset: SavedBottomBarPreset) : BottomBarPresetMatch
}

/** 配置里的启用项 → 参与预设比对的稳定顺序。未知 id 丢弃（可能来自未来版本）。 */
internal fun enabledBottomBarIds(items: List<ReadBookButtonConfigItem>): List<String> =
    items.asSequence()
        .filter { it.enabled && it.id in ReadMenuActionIds }
        .map { it.id }
        .distinct()
        .toList()

/**
 * 预设的启用项 → 完整按钮配置。
 *
 * 启用项保持预设顺序在前，当前池里其余按钮以停用态追加到末尾 —— 与
 * `ReadButtonConfigDelegate.normalizeButtonConfig` 的落盘形态一致。
 */
internal fun buttonConfigForEnabledIds(enabledIds: List<String>): List<ReadBookButtonConfigItem> {
    val enabled = enabledIds.filter { it in ReadMenuActionIds }.distinct()
    val enabledSet = enabled.toSet()
    return enabled.map { ReadBookButtonConfigItem(it, enabled = true) } +
        ReadMenuActionIds.filterNot { it in enabledSet }
            .map { ReadBookButtonConfigItem(it, enabled = false) }
}

/** 读盘归一：丢弃空/重复/与内置同名的 id，未知按钮 id 丢弃，名称去空白并限长。 */
internal fun normalizeSavedPresets(
    presets: List<SavedBottomBarPreset>,
): List<SavedBottomBarPreset> {
    val builtInIds = BuiltInBottomBarPreset.entries.map { it.id }.toSet()
    val seen = mutableSetOf<String>()
    return presets.mapNotNull { preset ->
        val id = preset.id.trim()
        if (id.isEmpty() || id in builtInIds || !seen.add(id)) return@mapNotNull null
        SavedBottomBarPreset(
            id = id,
            name = preset.name.trim().take(PRESET_NAME_MAX_LENGTH),
            chapterNavValue = preset.chapterNav.value,
            enabledIds = preset.enabledIds
                .map(::migrateLegacyRandomButtonId)
                .filter { it in ReadMenuActionIds }
                .distinct(),
            progressSlotIds = normalizeProgressSlotIds(
                preset.progressSlotIds.map(::migrateLegacyRandomButtonId)
            ),
        )
    }
}

/** 进度条右侧只接受白名单里的按钮，且不能同时留在图标行。 */
internal fun normalizeProgressSlotIds(ids: List<String>): List<String> =
    ids.filter { it in ProgressSlotButtonIds }.distinct()

/** 预置池的落盘格式；带 version 便于以后改结构时迁移。 */
@Serializable
internal data class BottomBarPresetPayload(
    val version: Int = PRESET_PAYLOAD_VERSION,
    val presets: List<SavedBottomBarPreset> = emptyList(),
)

internal fun decodeBottomBarPresets(raw: String?): List<SavedBottomBarPreset> {
    if (raw.isNullOrBlank()) return emptyList()
    return runCatching {
        PRESET_JSON.decodeFromString<BottomBarPresetPayload>(raw)
    }.getOrNull()
        ?.takeIf { it.version == PRESET_PAYLOAD_VERSION }
        ?.let { normalizeSavedPresets(it.presets) }
        ?: emptyList()
}

internal fun encodeBottomBarPresets(presets: List<SavedBottomBarPreset>): String =
    PRESET_JSON.encodeToString(
        BottomBarPresetPayload(presets = normalizeSavedPresets(presets))
    )

private const val PRESET_PAYLOAD_VERSION = 1
private const val PRESET_NAME_MAX_LENGTH = 48

private val PRESET_JSON = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}
