package io.legado.app.feature.reader.core.random

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 随机漫游「书架随机」的取数范围。
 *
 * 进入阅读页时由来源决定（普通书架是 [Bookshelf]，本地书库是 [LocalShelf]）；用户也可以在
 * 浮窗里手动切换。每个落点记录产生它的范围（见 [RandomRoamStop.scope]），遍历历史时恢复
 * 该落点自己的范围，而不是让整个会话永远停在最后一次手动选择的范围。
 */
@Serializable
sealed interface RandomRoamScope {

    /** 普通书架：`books` 表里已加入书架的纯文本书。 */
    @Serializable
    data object Bookshelf : RandomRoamScope

    /** 本地书库：`local_shelf.db` 索引里的文本书，未打开的书在随机时按需物化。 */
    @Serializable
    data object LocalShelf : RandomRoamScope

    /** 本地书库与普通书架的并集，按 `bookUrl` 去重。 */
    @Serializable
    data object LocalAndBookshelf : RandomRoamScope

    /**
     * 本地书库中某个目录下的文本书。
     *
     * [path] 是源相对路径，空串表示源根；[recursive] 为 true 时包含子目录。
     * [displayPath] 是选择时抓取的人类可读路径快照，只用于界面预览；范围身份仍由
     * [sourceId]、[path] 和 [recursive] 决定。
     */
    @Serializable
    data class LocalDirectory(
        val sourceId: String,
        val path: String,
        val recursive: Boolean,
        val displayPath: String = "",
    ) : RandomRoamScope
}

/**
 * 范围身份比较。
 *
 * 目录范围的 [RandomRoamScope.LocalDirectory.displayPath] 只是展示快照，换源名称或旧
 * saved state 缺失时不应影响入口范围、手动范围和历史落点是否指向同一个目录。
 */
fun RandomRoamScope.sameTarget(other: RandomRoamScope): Boolean = when {
    this is RandomRoamScope.LocalDirectory && other is RandomRoamScope.LocalDirectory ->
        sourceId == other.sourceId && path == other.path && recursive == other.recursive
    else -> this == other
}

/** 范围弹窗里的五个选项；目录选项需要结合当前书解析成 [RandomRoamScope.LocalDirectory]。 */
enum class RandomRoamScopeChoice {
    Bookshelf,
    LocalShelf,
    LocalAndBookshelf,
    CurrentDirectoryRecursive,
    CurrentDirectoryNonRecursive,
}

/** 前三个选项直接对应一个静态范围；目录选项返回 null，交给阅读器解析当前书路径。 */
fun RandomRoamScopeChoice.staticScopeOrNull(): RandomRoamScope? = when (this) {
    RandomRoamScopeChoice.Bookshelf -> RandomRoamScope.Bookshelf
    RandomRoamScopeChoice.LocalShelf -> RandomRoamScope.LocalShelf
    RandomRoamScopeChoice.LocalAndBookshelf -> RandomRoamScope.LocalAndBookshelf
    RandomRoamScopeChoice.CurrentDirectoryRecursive,
    RandomRoamScopeChoice.CurrentDirectoryNonRecursive -> null
}

/**
 * 持久化/进程重建用的范围编解码。
 *
 * 阅读路由本身由 Navigation 3 做序列化；这里只服务 `MainActivity` 的 Bundle 恢复，
 * 避免依赖枚举名导致目录范围丢失。
 */
object RandomRoamScopeCodec {

    private val json = Json { ignoreUnknownKeys = true }

    fun encode(scope: RandomRoamScope): String =
        json.encodeToString(RandomRoamScope.serializer(), scope)

    fun decode(raw: String?): RandomRoamScope? {
        if (raw.isNullOrBlank()) return null
        when (raw) {
            "Bookshelf" -> return RandomRoamScope.Bookshelf
            "LocalShelf" -> return RandomRoamScope.LocalShelf
        }
        return runCatching {
            json.decodeFromString(RandomRoamScope.serializer(), raw)
        }.getOrNull()
    }
}

/**
 * Navigation 3 / Saveable 路由字段的范围序列化。
 *
 * 上游枚举在 saved state 里是裸字符串（`"Bookshelf"` / `"LocalShelf"`）；改成 sealed
 * interface 后默认会编码成带 `type` 的对象，旧 back stack 无法解码。这里统一编码成
 * 字符串：旧枚举名可直接识别，目录范围则复用 [RandomRoamScopeCodec] 的 JSON 文本。
 * 路由字段类型保持 [RandomRoamScope]，不退回 String。
 */
object RandomRoamScopeSerializer : KSerializer<RandomRoamScope> {

    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("RandomRoamScope", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: RandomRoamScope) {
        encoder.encodeString(RandomRoamScopeCodec.encode(value))
    }

    override fun deserialize(decoder: Decoder): RandomRoamScope {
        val raw = decoder.decodeString()
        return RandomRoamScopeCodec.decode(raw)
            ?: throw SerializationException("Unsupported random roam scope: $raw")
    }
}

/**
 * 新阅读页挂载时应采用的范围。
 *
 * 跨书漫游/历史交接期间保留当前落点范围；其余情况（首次打开、配置变更、从另一个入口重开
 * 同一本书）接受入口范围。
 */
fun resolveEntryRoamScope(
    current: RandomRoamScope,
    entry: RandomRoamScope,
    handlingRoamHandoff: Boolean,
): RandomRoamScope = if (handlingRoamHandoff) current else entry
