package io.legado.app.localplus.toc

import io.legado.app.data.entities.Book

/**
 * 本地 TXT 目录规则的来源。
 *
 * 只靠 `book.tocUrl` 是否为空无法区分“用户手动选择”和“旧逻辑自动写入”，
 * 因此把来源持久化到 [Book.ReadConfig.tocRuleOrigin]：
 * - [USER] 用户手动编辑或选择，智能识别不得静默覆盖；
 * - [SMART] 智能识别自动写入，可在文件变化后重新评估；
 * - [LEGACY] 旧规则库兜底写入，可在文件变化后由智能识别替换。
 *
 * 旧版本没有这个字段，读取为 null；null 且已有规则时按手动规则处理，避免升级后误伤。
 */
enum class TxtTocRuleOrigin {
    USER,
    SMART,
    LEGACY;

    companion object {
        fun parse(value: String?): TxtTocRuleOrigin? =
            entries.firstOrNull { it.name == value }
    }
}

fun Book.tocRuleOrigin(): TxtTocRuleOrigin? =
    TxtTocRuleOrigin.parse(config.tocRuleOrigin)

fun Book.setTocRuleOrigin(origin: TxtTocRuleOrigin?) {
    config.tocRuleOrigin = origin?.name
}
