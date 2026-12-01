package com.nox.feature.settings.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * atom 兜底通道的格式转换测试。
 *
 * 背景：GitHub REST 接口未登录按 IP 限 60 次/小时，而插件商店也用同一份配额，
 * 配额一旦耗尽，更新检查就拿不到任何数据。atom feed 是网页端点、不受限流，
 * 但它返回的是 HTML，必须转成 CHANGELOG 的 `- **短语**：说明` 形式，
 * 否则关于页会退化成一大段带标签的纯文本，或条目全丢。
 *
 * 这里锁定两个不可回退的性质：
 *  1. HTML 标签必须被完全剥离（不能把 `<li>` 漏到界面上）
 *  2. 条目必须能被 parseReleaseNotes 的正则认出来（`- **X**：说明`）
 */
class AtomFeedParseTest {

    /** GitHub atom 里 content 的真实形态（已做 XML 转义）。 */
    private val escapedBlock = """
        &lt;p&gt;设置里的「系统规则」改名为「提示词」。&lt;/p&gt;
        &lt;h3&gt;改进&lt;/h3&gt;
        &lt;ul&gt;
        &lt;li&gt;&lt;strong&gt;「提示词」入口更名并换位置&lt;/strong&gt;：位置从 MCP 之后移到插件之后。&lt;/li&gt;
        &lt;/ul&gt;
        &lt;h3&gt;修复&lt;/h3&gt;
        &lt;ul&gt;
        &lt;li&gt;&lt;strong&gt;同版本号的修复更新收不到提示&lt;/strong&gt;：现在会同时比对内部版本号。&lt;/li&gt;
        &lt;/ul&gt;
    """.trimIndent()

    @Test
    fun convertsEscapedHtmlToNotes() {
        val notes = atomHtmlToNotes(escapedBlock)

        // 概括段保留为纯文本
        assertTrue("应保留概括段落，实际: $notes", notes.contains("设置里的「系统规则」改名为「提示词」。"))
        // 分类小标题保留为 ### 形式（parseReleaseNotes 靠它定 kind）
        assertTrue("应保留 ### 分类", notes.contains("### 改进"))
        assertTrue("应保留 ### 分类", notes.contains("### 修复"))
        // 条目转成 - **X**：说明
        assertTrue("条目应转成 markdown", notes.contains("- **「提示词」入口更名并换位置**："))
        assertTrue("条目应转成 markdown", notes.contains("- **同版本号的修复更新收不到提示**："))
    }

    @Test
    fun stripsAllHtmlTags() {
        val notes = atomHtmlToNotes(escapedBlock)
        // 不能有任何残留标签（<p> <li> <ul> <strong> <h3>）
        assertFalse("不应残留 HTML 标签，实际: $notes", notes.contains("<p>"))
        assertFalse("不应残留 HTML 标签", notes.contains("<li>"))
        assertFalse("不应残留 HTML 标签", notes.contains("<ul>"))
        assertFalse("不应残留 HTML 标签", notes.contains("<strong>"))
        assertFalse("不应残留 HTML 标签", notes.contains("<h3>"))
    }

    /**
     * 关键：转换后的文本必须能被 parseReleaseNotes 的条目正则认出。
     * 这条正则要求行首 `- `、粗体短语、中英文冒号分隔。
     */
    @Test
    fun itemRegexMatchesConvertedNotes() {
        val notes = atomHtmlToNotes(escapedBlock)
        val itemRegex = Regex("""^-\s+\*\*(.+?)\*\*\s*[：:]\s*(.*)$""", RegexOption.MULTILINE)
        val matches = itemRegex.findAll(notes).toList()
        assertEquals("应认出 2 条条目，实际 ${matches.size} 条", 2, matches.size)
        assertEquals("「提示词」入口更名并换位置", matches[0].groupValues[1].trim())
        assertEquals("同版本号的修复更新收不到提示", matches[1].groupValues[1].trim())
    }

    @Test
    fun emptyInputReturnsEmpty() {
        assertEquals("", atomHtmlToNotes(""))
        assertEquals("", atomHtmlToNotes("   "))
    }

    @Test
    fun handlesPlainParagraphWithoutList() {
        val notes = atomHtmlToNotes("&lt;p&gt;只有一句话的版本。&lt;/p&gt;")
        assertEquals("只有一句话的版本。", notes)
    }

    @Test
    fun handlesCodeTag() {
        val notes = atomHtmlToNotes("&lt;li&gt;&lt;strong&gt;修 settings 参数&lt;/strong&gt;：把 &lt;code&gt;settings&lt;/code&gt; 当文件路径拦下的问题。&lt;/li&gt;")
        assertTrue("应保留正文", notes.contains("把 settings 当文件路径拦下的问题。"))
        assertFalse("不应残留 code 标签", notes.contains("<code>"))
        assertFalse("不应残留转义字符", notes.contains("&lt;"))
    }
}

/**
 * 资产名 → versionCode 解析测试。
 *
 * 这是 atom 兜底通道仍能区分「同版本号修复版」的关键：atom 会剥掉正文里的
 * `<!-- aimax-versionCode:N -->` 注释，但资产文件名不受限流影响，
 * CI 已把 `-vc<N>` 编进名字（见 android-release.yml）。
 * 这条链路一旦断，装了旧包的用户就永远收不到修复版提示。
 */
class AssetNameVersionCodeTest {

    @Test
    fun parsesVersionCodeFromArm64Asset() {
        val html = """<a href="/x/AiMax-arm64-1.0.7-vc197-20261129.apk">AiMax-arm64-1.0.7-vc197-20261129.apk</a>"""
        assertEquals(197, parseVersionCodeFromAssetName(html))
    }

    @Test
    fun parsesVersionCodeWithSummarySegment() {
        val html = """href="/x/AiMax-arm64-1.0.7-vc197-fix-update-20261129.apk"""
        assertEquals(197, parseVersionCodeFromAssetName(html))
    }

    @Test
    fun parsesFromUniversalAndX8664() {
        assertEquals(198, parseVersionCodeFromAssetName("AiMax-universal-1.0.7-vc198-20261129.apk"))
        assertEquals(199, parseVersionCodeFromAssetName("AiMax-x86_64-1.0.7-vc199-20261129.apk"))
    }

    /** 旧格式（无 -vc 段）必须返回 null，让调用方退化为只比 versionName，不能误报。 */
    @Test
    fun returnsNullForLegacyAssetName() {
        assertNull(parseVersionCodeFromAssetName("AiMax-arm64-1.0.7-20261129.apk"))
    }

    @Test
    fun returnsNullForEmptyOrGarbage() {
        assertNull(parseVersionCodeFromAssetName(""))
        assertNull(parseVersionCodeFromAssetName("<html>no assets here</html>"))
        // mapping 文件不是 apk，不该被当成资产
        assertNull(parseVersionCodeFromAssetName("AiMax-universal-1.0.7-mapping.txt.gz"))
    }

    /** 一个页面里有多个架构的资产时，取到的是同一个 versionCode（同一版必然一致）。 */
    @Test
    fun multipleArchAssetsYieldSameCode() {
        val html = """
            AiMax-arm64-1.0.7-vc197-20261129.apk
            AiMax-universal-1.0.7-vc197-20261129.apk
            AiMax-x86_64-1.0.7-vc197-20261129.apk
        """.trimIndent()
        assertEquals(197, parseVersionCodeFromAssetName(html))
    }
}
