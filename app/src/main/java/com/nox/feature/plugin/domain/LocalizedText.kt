package com.nox.feature.plugin.domain

/**
 * 面向使用者展示的插件文本：清单里写成单一字符串（对所有语言生效），
 * 或语言标签到文本的映射（可含 `default` 键）。
 *
 * 取值顺序：完整标签（`zh-CN`）→ 语言部分（`zh`）→ `default` → `en` → 第一项。
 */
data class LocalizedText(val values: Map<String, String>) {

    init {
        require(values.isNotEmpty()) { "LocalizedText 至少需要一项文本" }
    }

    fun resolve(languageTag: String): String {
        val tag = normalize(languageTag)
        val language = tag.substringBefore('-')
        return values[tag]
            ?: values[language]
            // 同语言、不同区域：zh 能找到 zh-CN / zh-TW 等，取第一个命中的。
            // 2026-11-29 上游同步：App 语言选项存的是不带区域的 zh，
            // 而插件清单里普遍用 zh-CN 作为键，只按精确/语言匹配会全部退回英文。
            // 改用「跟随系统」时系统 locale 恰好是 zh-CN，所以以前看起来是正常的。
            ?: values.entries.firstOrNull { it.key.startsWith("$language-") }?.value
            ?: values[DEFAULT_KEY]
            ?: values["en"]
            ?: values.values.first()
    }

    companion object {
        const val DEFAULT_KEY = "default"

        fun single(text: String) = LocalizedText(mapOf(DEFAULT_KEY to text))

        /** 标签统一为小写、`-` 分隔，`zh_CN` 与 `zh-cn` 视为同一个。 */
        fun normalize(tag: String): String = tag.trim().lowercase().replace('_', '-')
    }
}
