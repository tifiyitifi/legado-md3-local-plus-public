package io.legado.app.feature.reader.core.random

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList

/**
 * 随机漫游浮窗里的一个动作。
 *
 * 内置动作覆盖随机、历史、设置和范围；[ReaderMenu] 复用阅读器底栏/顶栏的现有动作，
 * 因此用户可以把「删除书籍」「目录」「搜索」等放到浮窗里。
 */
@Immutable
sealed interface RandomRoamPadAction {

    val storageKey: String

    data object ThisBook : RandomRoamPadAction {
        override val storageKey: String = "this_book"
    }

    data object ShelfRandom : RandomRoamPadAction {
        override val storageKey: String = "shelf_random"
    }

    data object Close : RandomRoamPadAction {
        override val storageKey: String = "close"
    }

    data object Previous : RandomRoamPadAction {
        override val storageKey: String = "previous"
    }

    data object Next : RandomRoamPadAction {
        override val storageKey: String = "next"
    }

    data object History : RandomRoamPadAction {
        override val storageKey: String = "history"
    }

    data object Settings : RandomRoamPadAction {
        override val storageKey: String = "settings"
    }

    data object Scope : RandomRoamPadAction {
        override val storageKey: String = "scope"
    }

    /** 跳过计时，直接进入防遮挡终态。 */
    data object DirectBlock : RandomRoamPadAction {
        override val storageKey: String = "manual_fade"
    }

    data class ReaderMenu(val id: String) : RandomRoamPadAction {
        override val storageKey: String = "menu:$id"
    }

    companion object {
        fun fromStorageKey(raw: String?): RandomRoamPadAction? = when {
            raw.isNullOrBlank() || raw == NULL_KEY -> null
            raw == ThisBook.storageKey -> ThisBook
            raw == ShelfRandom.storageKey -> ShelfRandom
            raw == Close.storageKey -> Close
            raw == Previous.storageKey -> Previous
            raw == Next.storageKey -> Next
            raw == History.storageKey -> History
            raw == Settings.storageKey -> Settings
            raw == Scope.storageKey -> Scope
            raw == DirectBlock.storageKey -> DirectBlock
            raw.startsWith(MENU_PREFIX) ->
                raw.removePrefix(MENU_PREFIX).takeIf { it.isNotBlank() }?.let(::ReaderMenu)
            else -> null
        }

        internal const val MENU_PREFIX = "menu:"
        internal const val NULL_KEY = "-"
    }
}

/** 内置的随机动作；至少保留一个，否则浮窗就没有随机入口了。 */
val RandomRoamPadAction.isRandomAction: Boolean
    get() = this == RandomRoamPadAction.ThisBook || this == RandomRoamPadAction.ShelfRandom

/**
 * 浮窗 9 个动作格的布局。
 *
 * 信息行固定在顶部，不参与布局；编辑器只编辑下面 3×3 的格子。布局是全局设置，
 * 与当前书无关；阅读菜单动作在运行时再按当前书过滤。
 */
@Immutable
data class RandomRoamPadLayout(
    val slots: ImmutableList<RandomRoamPadAction?>,
) {

    val actions: List<RandomRoamPadAction>
        get() = slots.filterNotNull()

    val firstEmptySlot: Int
        get() = slots.indexOf(null)

    fun actionAt(index: Int): RandomRoamPadAction? = slots.getOrNull(index)

    fun isRequired(action: RandomRoamPadAction): Boolean =
        action == RandomRoamPadAction.Close || action == RandomRoamPadAction.Settings

    fun canClear(index: Int): Boolean {
        val action = actionAt(index) ?: return false
        if (isRequired(action)) return false
        if (action.isRandomAction && actions.count { it.isRandomAction } <= 1) return false
        return true
    }

    fun withSlot(index: Int, action: RandomRoamPadAction?): RandomRoamPadLayout {
        if (index !in slots.indices) return this
        if (action == null && !canClear(index)) return this
        if (action != null && slots.any { slot -> slot == action }) return this
        // 满格时替换必需动作会迫使 safe() 再挤掉另一个用户动作；宁可拒绝并让设置页
        // 显示“已满”，也不要静默丢动作。
        if (action != null &&
            actionAt(index)?.let(::isRequired) == true &&
            firstEmptySlot < 0
        ) {
            return this
        }
        val next = slots.toMutableList()
        next[index] = action
        return safe(next)
    }

    fun withActionAdded(action: RandomRoamPadAction): RandomRoamPadLayout {
        if (slots.any { it == action }) return this
        val index = firstEmptySlot
        if (index < 0) return this
        return withSlot(index, action)
    }

    companion object {
        const val SlotCount = 9
        const val Columns = 3
        const val Rows = 3

        val DefaultSlots: ImmutableList<RandomRoamPadAction?> = persistentListOf(
            RandomRoamPadAction.ThisBook,
            RandomRoamPadAction.ShelfRandom,
            RandomRoamPadAction.Close,
            RandomRoamPadAction.Previous,
            RandomRoamPadAction.Next,
            RandomRoamPadAction.History,
            RandomRoamPadAction.Settings,
            RandomRoamPadAction.Scope,
            RandomRoamPadAction.DirectBlock,
        )

        val Default = RandomRoamPadLayout(DefaultSlots)

        /**
         * 修复手工改坏/旧版本留下的布局：固定 9 格、去重，并保证关闭、设置和至少一个随机动作。
         *
         * 修复只补必需项，不会把用户已经排好的其他动作搬来搬去。
         */
        fun safe(raw: List<RandomRoamPadAction?>): RandomRoamPadLayout {
            val result = MutableList<RandomRoamPadAction?>(SlotCount) { null }
            val seen = HashSet<RandomRoamPadAction>()
            raw.take(SlotCount).forEachIndexed { index, action ->
                if (action == null || !seen.add(action)) return@forEachIndexed
                result[index] = action
            }
            if (result.none { it?.isRandomAction == true }) {
                ensureRequired(result, RandomRoamPadAction.ThisBook, preferred = 0)
            }
            ensureRequired(result, RandomRoamPadAction.Close, preferred = 2)
            ensureRequired(result, RandomRoamPadAction.Settings, preferred = 6)
            return RandomRoamPadLayout(result.toImmutableList())
        }

        fun fromStorage(raw: String?): RandomRoamPadLayout {
            if (raw.isNullOrBlank()) return Default
            val parts = raw.split(STORAGE_SEPARATOR)
            val versioned = parts.firstOrNull() == STORAGE_VERSION
            val slotsPart = if (versioned) parts.drop(1) else parts
            if (slotsPart.size != SlotCount) return Default
            val parsed = slotsPart.map(RandomRoamPadAction::fromStorageKey).toMutableList()
            // v1 没有直接防遮动作：老布局第 9 格为空时补上。v2 尊重用户手动清空。
            if (!versioned &&
                parsed.none { it == RandomRoamPadAction.DirectBlock } &&
                parsed.lastOrNull() == null
            ) {
                parsed[parsed.lastIndex] = RandomRoamPadAction.DirectBlock
            }
            return safe(parsed)
        }

        fun encode(layout: RandomRoamPadLayout): String =
            STORAGE_VERSION + STORAGE_SEPARATOR +
                layout.slots.joinToString(STORAGE_SEPARATOR.toString()) { action ->
                    action?.storageKey ?: RandomRoamPadAction.NULL_KEY
                }

        private fun ensureRequired(
            slots: MutableList<RandomRoamPadAction?>,
            action: RandomRoamPadAction,
            preferred: Int,
        ) {
            if (slots.contains(action)) return
            val target = preferred.takeIf { slots[it] == null }
                ?: slots.indexOfFirst { it == null }
            if (target >= 0) {
                slots[target] = action
                return
            }
            // 全满时只替换一个非必需、非随机动作；没有就替换最后一格，保证浮窗可关闭/可编辑。
            val replace = slots.indexOfLast { it != null && !isProtected(it) }
            slots[if (replace >= 0) replace else slots.lastIndex] = action
        }

        private fun isProtected(action: RandomRoamPadAction): Boolean =
            action == RandomRoamPadAction.Close ||
                action == RandomRoamPadAction.Settings ||
                action.isRandomAction

        private const val STORAGE_SEPARATOR = ';'
        private const val STORAGE_VERSION = "v2"
    }
}
