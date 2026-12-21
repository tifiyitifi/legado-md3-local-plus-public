package io.legado.app.localplus.localshelf

/**
 * 系统目录选择器回调应该执行的动作。
 *
 * 选择器可能被两种流程复用：添加新源与重定位已有源。取消（`uri == null`）时两者都必须
 * 丢弃挂起意图，否则下一次普通「添加源」会被误当成重定位。
 */
sealed interface LocalShelfPickerTarget {

    data object None : LocalShelfPickerTarget

    data object AddSource : LocalShelfPickerTarget

    data class RelinkSource(val sourceId: String) : LocalShelfPickerTarget

    companion object {

        fun resolve(pendingRelinkId: String?, hasUri: Boolean): LocalShelfPickerTarget = when {
            !hasUri -> None
            pendingRelinkId != null -> RelinkSource(pendingRelinkId)
            else -> AddSource
        }
    }
}
