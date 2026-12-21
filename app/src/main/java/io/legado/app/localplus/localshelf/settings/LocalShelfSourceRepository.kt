package io.legado.app.localplus.localshelf.settings

import com.google.gson.annotations.SerializedName
import io.legado.app.constant.PreferKey
import io.legado.app.localplus.localshelf.domain.LocalScanStatus
import io.legado.app.localplus.localshelf.domain.LocalShelfMode
import io.legado.app.localplus.localshelf.domain.LocalShelfSettings
import io.legado.app.localplus.localshelf.domain.LocalShelfSort
import io.legado.app.localplus.localshelf.domain.LocalShelfSource
import io.legado.app.localplus.localshelf.domain.LocalSourceKind
import io.legado.app.help.config.AppConfigStore
import io.legado.app.help.config.compatDsString
import io.legado.app.utils.GSON
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * 本地书库的源定义与视图偏好。
 *
 * 不落主库：源是设备相关的用户配置，索引库可以重建；一次原子写入一个 JSON key，
 * 扫描状态更新不会覆盖用户同时切换的视图/递归开关。
 */
class LocalShelfSourceRepository {

    val settings: Flow<LocalShelfSettings> = AppConfigStore
        .observeString(PreferKey.localShelfSettings)
        .map(::decode)
        .distinctUntilChanged()

    val currentSettings: LocalShelfSettings
        get() = decode(AppConfigStore.getString(PreferKey.localShelfSettings))

    fun update(transform: (LocalShelfSettings) -> LocalShelfSettings) {
        AppConfigStore.atomicUpdate(
            read = { prefs -> decode(prefs.compatDsString(PreferKey.localShelfSettings)) },
            toPrefMap = { settings -> mapOf(PreferKey.localShelfSettings to encode(settings)) },
            transform = transform,
        )
    }

    fun addSource(source: LocalShelfSource) {
        update { current ->
            if (current.sources.any {
                    it.id == source.id ||
                        (it.kind == source.kind && it.location == source.location)
                }
            ) {
                current
            } else {
                current.copy(sources = current.sources + source)
            }
        }
    }

    fun removeSource(sourceId: String) {
        update { current -> current.copy(sources = current.sources.filterNot { it.id == sourceId }) }
    }

    fun updateSource(sourceId: String, transform: (LocalShelfSource) -> LocalShelfSource) {
        update { current ->
            current.copy(
                sources = current.sources.map { source ->
                    if (source.id == sourceId) transform(source) else source
                },
            )
        }
    }

    fun setMode(mode: LocalShelfMode) = update { it.copy(mode = mode) }
    fun setIncludeSubdirs(value: Boolean) = update { it.copy(includeSubdirs = value) }
    fun setShowFolders(value: Boolean) = update { it.copy(showFolders = value) }
    fun setIncludeMissing(value: Boolean) = update { it.copy(includeMissing = value) }
    fun setSort(sort: LocalShelfSort, descending: Boolean) =
        update { it.copy(sort = sort, sortDescending = descending) }

    fun setLastLocation(sourceId: String?, path: String) =
        update { it.copy(lastSourceId = sourceId, lastPath = path) }

    private fun encode(settings: LocalShelfSettings): String = GSON.toJson(settings.toJson())

    private fun decode(raw: String?): LocalShelfSettings {
        if (raw.isNullOrBlank()) return LocalShelfSettings()
        val dto = runCatching { GSON.fromJson(raw, SettingsJson::class.java) }.getOrNull()
            ?: return LocalShelfSettings()
        return LocalShelfSettings(
            sources = dto.sources.orEmpty().mapNotNull { it.toDomain() },
            mode = dto.mode ?: LocalShelfMode.BOOKS,
            includeSubdirs = dto.includeSubdirs ?: false,
            showFolders = dto.showFolders ?: true,
            sort = dto.sort ?: LocalShelfSort.NAME,
            sortDescending = dto.sortDescending ?: false,
            includeMissing = dto.includeMissing ?: false,
            lastSourceId = dto.lastSourceId,
            lastPath = dto.lastPath.orEmpty(),
        )
    }

    private fun LocalShelfSettings.toJson(): SettingsJson = SettingsJson(
        sources = sources.map { it.toJson() },
        mode = mode,
        includeSubdirs = includeSubdirs,
        showFolders = showFolders,
        sort = sort,
        sortDescending = sortDescending,
        includeMissing = includeMissing,
        lastSourceId = lastSourceId,
        lastPath = lastPath,
    )

    private fun LocalShelfSource.toJson(): SourceJson = SourceJson(
        id = id,
        displayName = displayName,
        location = location,
        kind = kind,
        scanRecursive = scanRecursive,
        enabled = enabled,
        addedAt = addedAt,
        lastScanAt = lastScanAt,
        lastScanStatus = lastScanStatus,
        lastError = lastError,
        lastDirCount = lastDirCount,
        emptyRootScanSuspect = emptyRootScanSuspect,
    )

    private fun SourceJson.toDomain(): LocalShelfSource? {
        val id = id ?: return null
        val location = location ?: return null
        return LocalShelfSource(
            id = id,
            displayName = displayName.orEmpty(),
            location = location,
            kind = kind ?: LocalSourceKind.TREE_URI,
            scanRecursive = scanRecursive ?: true,
            enabled = enabled ?: true,
            addedAt = addedAt ?: 0L,
            lastScanAt = lastScanAt,
            lastScanStatus = lastScanStatus ?: LocalScanStatus.IDLE,
            lastError = lastError,
            lastDirCount = lastDirCount,
            emptyRootScanSuspect = emptyRootScanSuspect ?: false,
        )
    }

    /**
     * 持久化 DTO：每个字段都必须写死 [SerializedName]。
     *
     * release 开启 R8 后，字段名会随每次构建的映射被混淆；只靠字段名反射的 Gson
     * 在升级换包后会把旧 JSON 读成默认值，导致本地书库源与视图设置静默丢失。
     */
    internal data class SettingsJson(
        @SerializedName("sources") val sources: List<SourceJson>? = null,
        @SerializedName("mode") val mode: LocalShelfMode? = null,
        @SerializedName("includeSubdirs") val includeSubdirs: Boolean? = null,
        @SerializedName("showFolders") val showFolders: Boolean? = null,
        @SerializedName("sort") val sort: LocalShelfSort? = null,
        @SerializedName("sortDescending") val sortDescending: Boolean? = null,
        @SerializedName("includeMissing") val includeMissing: Boolean? = null,
        @SerializedName("lastSourceId") val lastSourceId: String? = null,
        @SerializedName("lastPath") val lastPath: String? = null,
    )

    internal data class SourceJson(
        @SerializedName("id") val id: String? = null,
        @SerializedName("displayName") val displayName: String? = null,
        @SerializedName("location") val location: String? = null,
        @SerializedName("kind") val kind: LocalSourceKind? = null,
        @SerializedName("scanRecursive") val scanRecursive: Boolean? = null,
        @SerializedName("enabled") val enabled: Boolean? = null,
        @SerializedName("addedAt") val addedAt: Long? = null,
        @SerializedName("lastScanAt") val lastScanAt: Long? = null,
        @SerializedName("lastScanStatus") val lastScanStatus: LocalScanStatus? = null,
        @SerializedName("lastError") val lastError: String? = null,
        @SerializedName("lastDirCount") val lastDirCount: Int? = null,
        @SerializedName("emptyRootScanSuspect") val emptyRootScanSuspect: Boolean? = null,
    )
}
