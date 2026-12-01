package com.nox.feature.settings.data.remote

import android.content.Context
import android.os.Build
import com.nox.R
import com.nox.core.util.FileLogger
import com.nox.feature.settings.data.repository.UpdateChannel
import java.io.File
import com.nox.feature.settings.presentation.component.compareVersions
import com.nox.feature.settings.presentation.component.parseVersionTag
import com.google.gson.JsonParser
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Release 里的一个更新包资产。 */
data class UpdateAsset(
    val name: String,
    val url: String,
    val size: Long,
    /**
     * GitHub API 的 `digest` 字段（形如 `sha256:...`）。较早的 release 可能没有该字段，
     * 缺失时不阻断下载，只跳过摘要校验（签名校验才是安全锚，见 [ApkVerifier]）。
     */
    val sha256: String?
)

/** 更新日记里的一条：分类 + 标题 + 具体说明。 */
data class ChangelogItem(
    val title: String,
    val detail: String,
    /**
     * 分类：added / improved / fixed / synced，空串表示未分类。
     *
     * v1.0.5 及更早的 CHANGELOG 没有 ### 分类小标题，解析结果为空串，
     * UI 遇到空串时直接平铺、不加标签——不能因为格式演进把老版本显示弄乱。
     */
    val kind: String = ""
)

/** 单个版本的更新日志与更新包。 */
data class VersionUpdate(
    val tag: String,
    val changelog: String,
    val asset: UpdateAsset? = null,
    /** Release 发布时间（ISO-8601），关于页的更新日志列表用它显示日期；旧接口无此字段时为空串。 */
    val publishedAt: String = "",
    /** 一句话概括这一版，来自 CHANGELOG.md 版本标题下的首段。 */
    val summary: String = "",
    /** 结构化条目；来自内置 changelog.json 时有值，来自 GitHub Release 时为空。 */
    val items: List<ChangelogItem> = emptyList(),
    /**
     * 该 Release 的 versionCode（从正文的 `<!-- aimax-versionCode:N -->` 读出）。
     * 内置 changelog.json 没有这个值，为 null。
     * 用途：自动检查的去重标记靠它区分「同版本号重发的修复版」。
     */
    val versionCode: Int? = null
)

/** 拉取到的更新信息：最新版本号 + 从当前版本到最新的更新日志。 */
data class UpdateInfo(
    val latestTag: String,
    val changelog: String,
    val updates: List<VersionUpdate>
) {
    /** 最新版本的更新包（应用内下载用）；该 Release 没挂 APK 资产时为 null。 */
    val latestAsset: UpdateAsset? get() = updates.firstOrNull()?.asset
}

/** 检查更新结果。 */
sealed interface UpdateCheckResult {
    data object UpToDate : UpdateCheckResult
    data class NewVersion(val info: UpdateInfo) : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

/**
 * 从 GitHub Releases 拉取版本信息并生成更新日志。
 *
 * 稳定版通道过滤预发布（RC），最新版通道包含预发布；只统计严格高于当前版本的 release，
 * 更新日志按版本从高到低拼接（版本号 + 正文，轻量清理 markdown 标题/粗体）。
 * 结果不落盘，由调用方按需展示。
 */
@Singleton
class UpdateCheckService @Inject constructor(
    @param:ApplicationContext private val context: Context
) {
    suspend fun checkForUpdate(
        currentVersion: String,
        currentVersionCode: Long?,
        channel: UpdateChannel
    ): UpdateCheckResult =
        withContext(Dispatchers.IO) {
            runCatching {
                // 拉取结果要分三类：拿到数据 / 没拿到但能兜底 / 彻底失败。
                // 以前这里写的是 `fetchReleases() ?: return@runCatching UpToDate`——
                // 于是 GitHub 匿名配额耗尽（HTTP 403）被静默当成「已是最新」，
                // 用户看到的是「一会儿能检测到新版本、一会儿检测不到」，像有延迟。
                //
                // 现在三级兑底：API → atom（不耗配额）→ 本地快照。
                // 只要 atom 能通，版本判定就不会因为配额被卡住。
                var outcome = fetchReleases()
                if (outcome !is ReleasesFetch.Ok) {
                    FileLogger.w(TAG, "API 通道不可用（${outcome.describe()}），改试 atom")
                    val viaAtom = fetchReleasesFromAtom()
                    if (viaAtom is ReleasesFetch.Ok) {
                        // atom 拿不到正文里的 versionCode，但资产名里有。
                        // 只查最顶上一个（最新版），多查只是多打一次网页请求。
                        // 拿不到也不影响：isNewer 会退化为只比 versionName。
                        val top = viaAtom.releases.firstOrNull()
                        val withCode = if (top != null && top.versionCode == null) {
                            val code = fetchAssetVersionCode(top.rawTag)
                            if (code != null) {
                                FileLogger.i(TAG, "atom 通道从资产名补到 versionCode=$code")
                                viaAtom.releases.map { if (it.rawTag == top.rawTag) it.copy(versionCode = code) else it }
                            } else {
                                viaAtom.releases
                            }
                        } else {
                            viaAtom.releases
                        }
                        outcome = ReleasesFetch.Ok(withCode)
                    }
                }
                val releases = when (outcome) {
                    is ReleasesFetch.Ok -> outcome.releases
                    else -> {
                        // API 与 atom 都不可用（完全断网），才退到本地快照。
                        // 限流时宁可给出「基于 N 小时前的数据」，
                        // 也不能把「没问到」说成「没有新版本」。
                        val cached = readCachedReleases()
                        if (cached.isNullOrEmpty()) {
                            FileLogger.w(TAG, "检测更新失败且无本地快照，按失败返回: ${outcome.describe()}")
                            return@runCatching outcome.toFailure()
                        }
                        FileLogger.w(
                            TAG,
                            "检测更新失败，改用本地快照（${cached.size} 个版本）: ${outcome.describe()}"
                        )
                        cached
                    }
                }

                val updates = releases
                    .filter { if (channel == UpdateChannel.STABLE) !it.prerelease else true }
                    .filter { isNewer(it, currentVersion, currentVersionCode) }
                    .sortedWith { a, b -> compareReleases(b, a) }

                if (updates.isEmpty()) {
                    UpdateCheckResult.UpToDate
                } else {
                    val versionUpdates = updates.map { toVersionUpdate(it) }
                    UpdateCheckResult.NewVersion(
                        UpdateInfo(
                            latestTag = versionUpdates.first().tag,
                            changelog = versionUpdates.joinToString("\n\n") { "${it.tag}\n${it.changelog}" },
                            updates = versionUpdates
                        )
                    )
                }
            }.getOrElse {
                FileLogger.e(TAG, "检测更新异常: ${it.javaClass.simpleName}: ${it.message}")
                UpdateCheckResult.Error(it.message ?: context.getString(R.string.about_network_error))
            }
        }

    /**
     * 这个 Release 是否比本机版本新。
     *
     * 两层判据：
     *  1. versionName 更大 → 是新版（常规升级）
     *  2. versionName 相等，但 Release 的 versionCode 比本机大 → 也是新版
     *
     * 第 2 条是 2026-11-29 补的。之前只比 versionName，同版本号重发时
     * （1.0.7 → 1.0.7，只改内容不升版本号）两边字符串相等，判定为已是最新，
     * 已经装了旧包的用户永远收不到通知——而真实区别在 versionCode。
     *
     * 旧 Release 正文里没有 versionCode 标记，解析为 null，退化为只比 versionName，
     * 与改动前行为一致，不会因为升级 App 而对旧版本产生误报。
     */
    private fun isNewer(release: ReleaseInfo, currentVersion: String, currentVersionCode: Long?): Boolean {
        val byName = compareVersions(release.version, currentVersion)
        if (byName != 0) return byName > 0
        val remoteCode = release.versionCode ?: return false
        val localCode = currentVersionCode ?: return false
        return remoteCode.toLong() > localCode
    }

    /** 排序用：先比版本号，相等时比 versionCode（缺省当 0）。 */
    private fun compareReleases(a: ReleaseInfo, b: ReleaseInfo): Int {
        val byName = compareVersions(a.version.removePrefix("v"), b.version.removePrefix("v"))
        if (byName != 0) return byName
        return (a.versionCode ?: 0).compareTo(b.versionCode ?: 0)
    }

    /**
     * 拉取全部历史版本（不按当前版本过滤），供「更新内容」卡片与「更多更新日记」使用。
     *
     * [checkForUpdate] 只返回「比当前版本新」的版本，无法充当历史日志；这里并集处理：
     * 历史页面需要从新到旧完整列表，所以单独开一个入口，并带上发布时间供列表展示。
     * 失败时返回空列表由调用方展示空态，不弹错——关于页不应因为网络问题变成错误页。
     */
    /**
     * 更新日记：内置 + 远端合并，两侧各管一半场景。
     *
     * 内置数据由 Gradle 任务 `generateChangelog` 在构建时解析仓库根 `CHANGELOG.md` 生成，
     * 写入 assets/changelog.json，跟着 APK 走。
     *
     * | 场景 | 谁兜住 |
     * |---|---|
     * | 断网 / GitHub API 限流（匿名 60 次/小时）/ 代理不通 | 内置（`remote` 为空 → 直接返回 bundled） |
     * | 装了旧包、仓库已有新版本 | 远端（带 release 资产，更新检查要用） |
     * | 本地包比远端新（debug/预发，还没发 Release） | 内置（按 tag 补齐缺的版本） |
     *
     * 合并策略按 tag 去重：远端数据提供下载 asset 与 versionCode；同一个 tag 的
     * 发布时间、摘要与条目以 APK 内置 CHANGELOG 为准，因为它是项目自己维护的
     * 版本日期事实源。任一侧为空时直接返回另一侧，所以「网络挂了」只会少掉新版本，
     * 不会变成空白页。
     */
    suspend fun fetchAllReleases(): List<VersionUpdate> = withContext(Dispatchers.IO) {
        val bundled = readBundledChangelog()
        val remote = runCatching {
            // 同上：API 失败时先试 atom，再退到本地快照，别让关于页因为一次 403 变成空列表。
            var outcome = fetchReleases()
            if (outcome !is ReleasesFetch.Ok) {
                val viaAtom = fetchReleasesFromAtom()
                if (viaAtom is ReleasesFetch.Ok) outcome = viaAtom
            }
            val remoteReleases = when (outcome) {
                is ReleasesFetch.Ok -> outcome.releases
                else -> {
                    FileLogger.w(TAG, "拉取更新日记失败: ${outcome.describe()}")
                    readCachedReleases().orEmpty()
                }
            }
            remoteReleases
                .sortedWith { a, b -> compareVersions(b.version, a.version) }
                .map { toVersionUpdate(it) }
        }.getOrDefault(emptyList())
        // 合并两侧：远端负责「装了旧包也能看到新版本」，内置负责「本地包比远端新」
        // （debug/预发布阶段常见：包里已有 v1.0.3 的说明，但 v1.0.3 还没发 Release）。
        // 按 tag 去重时优先保留远端——它带 release 资产，更新检查要用。
        if (remote.isEmpty()) return@withContext bundled
        if (bundled.isEmpty()) return@withContext remote
        val merged = LinkedHashMap<String, VersionUpdate>()
        // 先放内置数据，再合并远端资产：同一个正式版本的日期与文案以随 APK
        // 构建的 CHANGELOG 为准。Release.published_at 是 GitHub 元数据，曾出现
        // 多个旧版本显示为同一天，且 UTC 日期直接截取会跨日错位。
        bundled.forEach { merged[it.tag] = it }
        remote.forEach { remoteEntry ->
            val bundledEntry = merged[remoteEntry.tag]
            merged[remoteEntry.tag] = if (bundledEntry == null) {
                remoteEntry
            } else {
                preferBundledReleaseMetadata(remoteEntry, bundledEntry)
            }
        }
        // compareVersions 按 '.' 切分后逐段 toIntOrNull()，遇到 'v' 前缀会把它
        // 和后面第一段一起吞掉（"v1.0.3" -> [0, 3]，主版本号丢失），
        // 所以这里先剥掉 v 再比。
        merged.values.sortedWith { a, b ->
            compareVersions(b.tag.removePrefix("v"), a.tag.removePrefix("v"))
        }
    }

    /** 读取 APK 内置的更新日志（assets/changelog.json）。失败返回空列表。 */
    private fun readBundledChangelog(): List<VersionUpdate> = runCatching {
        val raw = context.assets.open("changelog.json").bufferedReader().use { it.readText() }
        val root = JsonParser.parseString(raw).asJsonObject
        val entries = root.getAsJsonArray("entries") ?: return emptyList()
        entries.mapNotNull { el ->
            val obj = runCatching { el.asJsonObject }.getOrNull() ?: return@mapNotNull null
            val tag = obj.get("tag")?.asString ?: return@mapNotNull null
            val date = obj.get("date")?.asString.orEmpty()
            val summary = obj.get("summary")?.asString.orEmpty()
            val items = obj.getAsJsonArray("items")?.mapNotNull { itemEl ->
                val item = runCatching { itemEl.asJsonObject }.getOrNull() ?: return@mapNotNull null
                ChangelogItem(
                    title = item.get("title")?.asString.orEmpty(),
                    detail = item.get("detail")?.asString.orEmpty(),
                    kind = item.get("kind")?.asString.orEmpty()
                )
            }.orEmpty()
            VersionUpdate(
                tag = tag,
                // changelog 保留纯文本形态，供不支持分条渲染的场景（如更新弹窗）使用
                changelog = items.joinToString("\n") { "· ${it.title}：${it.detail}" },
                publishedAt = date,
                summary = summary,
                items = items
            )
        }
    }.getOrDefault(emptyList())

    /**
     * 拉取 GitHub Releases 并解析。
     *
     * 返回的是三分结果而不是「列表或 null」：调用方必须能区分「确实没有新版本」与
     * 「这次没问到」。GitHub 匿名接口限额 60 次/小时，超限返回 HTTP 403，
     * 旧实现把 403 和「无更新」混成一个结果，导致界面表现为「有时能检测到、有时不能」。
     */
    private fun fetchReleases(): ReleasesFetch = runCatching {
        val req = okhttp3.Request.Builder()
            .url("$GITHUB_RELEASES_API?per_page=100")
            .header("Accept", "application/vnd.github+json")
            .build()
        SHARED_CLIENT.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                val remaining = resp.header("x-ratelimit-remaining")?.toIntOrNull()
                val resetAt = resp.header("x-ratelimit-reset")?.toLongOrNull()
                // 403 在 GitHub 上是「超配额」或「触发滥用检测」，两者都只能等；
                // 429 是标准限流码。其余 4xx/5xx 按普通 HTTP 错误报，不谎称已是最新。
                val limited = isRateLimitedStatus(resp.code)
                FileLogger.w(
                    TAG,
                    "拉取 Release 失败: HTTP ${resp.code}, remaining=$remaining, reset=$resetAt"
                )
                ReleasesFetch.HttpError(
                    statusCode = resp.code,
                    rateLimitResetAt = resetAt.takeIf { limited }
                )
            } else {
                val body = resp.body?.string().orEmpty()
                val parsed = parseReleasesBody(body)
                if (parsed == null) {
                    FileLogger.w(TAG, "拉取 Release 成功但解析失败，正文长度 ${body.length}")
                    ReleasesFetch.ParseError
                } else {
                    // 只缓存成功且可解析的正文，避免把错误页存成快照
                    writeCachedReleasesBody(body)
                    ReleasesFetch.Ok(parsed)
                }
            }
        }
    }.getOrElse {
        FileLogger.w(TAG, "拉取 Release 异常: ${it.javaClass.simpleName}: ${it.message}")
        ReleasesFetch.NetworkError(it.message)
    }

    /**
     * atom 兜底通道：`/releases.atom` 是网页端点，**不消耗 API 配额**。
     *
     * 为什么需要它：GitHub 未登录的 REST 接口按出口 IP 限 60 次/小时，
     * 而 `PluginIndexClient`、插件商店也用同一份配额。配额耗尽时更新检查拿不到数据，
     * 只能报错让用户等——但等回来往往又被打满。atom 没这个限制，能保证版本判定始终可用。
     *
     * 能拿到什么：版本号、更新时间、完整更新日记（HTML，需转纯文本）。
     * 拿不到什么：`<!-- aimax-versionCode:N -->` 注释会被 GitHub 剥离，所以无法区分
     * 「同版本号重发的修复版」。调用方需把 [ReleaseInfo.versionCode] 当作 null 处理。
     */
    private fun fetchReleasesFromAtom(): ReleasesFetch = runCatching {
        val req = okhttp3.Request.Builder()
            .url(GITHUB_RELEASES_ATOM)
            .header("Accept", "application/atom+xml")
            .build()
        SHARED_CLIENT.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                FileLogger.w(TAG, "拉取 atom 失败: HTTP ${resp.code}")
                return@use ReleasesFetch.HttpError(resp.code, null)
            }
            val body = resp.body?.string().orEmpty()
            val parsed = parseAtomFeed(body)
            if (parsed.isEmpty()) {
                FileLogger.w(TAG, "atom 解析为空，正文长度 ${body.length}")
                ReleasesFetch.ParseError
            } else {
                FileLogger.i(TAG, "通过 atom 兜底拿到 ${parsed.size} 个版本")
                ReleasesFetch.Ok(parsed)
            }
        }
    }.getOrElse {
        FileLogger.w(TAG, "拉取 atom 异常: ${it.javaClass.simpleName}: ${it.message}")
        ReleasesFetch.NetworkError(it.message)
    }

    /**
     * 解析 atom feed。
     *
     * 结构：`<entry>` 里 `<id>` 末尾是 tag，`<updated>` 是时间，
     * `<content type="html">` 是转义过的更新日记。
     * atom 只返回最近 10 个版本，对更新检查足够（只需知道有没有新版）。
     */
    private fun parseAtomFeed(xml: String): List<ReleaseInfo> {
        if (xml.isBlank()) return emptyList()
        val entries = Regex("<entry>(.*?)</entry>", RegexOption.DOT_MATCHES_ALL)
            .findAll(xml)
            .map { it.groupValues[1] }
            .toList()
        return entries.mapNotNull { entry ->
            val id = Regex("<id>([^<]+)</id>").find(entry)?.groupValues?.get(1) ?: return@mapNotNull null
            // id 形如 tag:github.com,2008:Repository/1465461154/v1.0.7，取最后一段
            val rawTag = id.substringAfterLast('/').trim()
            if (rawTag.isBlank()) return@mapNotNull null
            val version = parseVersionTag(rawTag) ?: return@mapNotNull null
            val updated = Regex("<updated>([^<]+)</updated>").find(entry)?.groupValues?.get(1).orEmpty()
            val contentHtml = Regex(
                "<content[^>]*>(.*?)</content>",
                setOf(RegexOption.DOT_MATCHES_ALL)
            ).find(entry)?.groupValues?.get(1).orEmpty()
            ReleaseInfo(
                version = version,
                rawTag = rawTag,
                // atom 的日记是 HTML，需转回 CHANGELOG 的 `- **短语**：说明` 形式，
                // 否则 parseReleaseNotes 认不出条目，关于页会退化成一大段纯文本。
                notes = atomHtmlToNotes(contentHtml),
                prerelease = false, // atom 不标预发布；稳定版通道用不到，最新版通道会少 RC
                publishedAt = updated,
                assets = emptyList(), // atom 没有资产列表，应用内下载不可用，只能跳浏览器
                // atom 正文里的注释被 GitHub 剥掉，但资产名里带 -vc<N>，从那边取。
                // 资产名要另外请求 expanded_assets，这里先留空，由 needVersionCode 补。
                versionCode = null
            )
        }
    }

    /**
     * 从 `releases/expanded_assets/<tag>` 页拿资产名，解析出 `-vc<N>-` 里的 versionCode。
     *
     * 这个端点是网页端口，不消耗 API 配额（实测 HTTP 200）——这是 atom 兜底通道
     * 仍能区分「同版本号修复版」的关键。返回 null 表示该 Release 没带版本码（旧包）
     * 或请求失败，调用方退化为「只比 versionName」。
     */
    private fun fetchAssetVersionCode(rawTag: String): Int? = runCatching {
        val url = "https://github.com/steveneng2020/AiMax/releases/expanded_assets/$rawTag"
        val req = okhttp3.Request.Builder().url(url).build()
        SHARED_CLIENT.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val html = resp.body?.string().orEmpty()
            parseVersionCodeFromAssetName(html)
        }
    }.getOrNull()

    /** 把 Releases API 的 JSON 数组解析成 [ReleaseInfo]；结构不符返回 null。 */
    private fun parseReleasesBody(body: String): List<ReleaseInfo>? {
        if (body.isBlank()) return null
        val array = runCatching { JsonParser.parseString(body).asJsonArray }.getOrNull() ?: return null
        return array.mapNotNull { el ->
            val obj = runCatching { el.asJsonObject }.getOrNull() ?: return@mapNotNull null
            val tag = obj.get("tag_name")?.asString ?: return@mapNotNull null
            val version = parseVersionTag(tag) ?: return@mapNotNull null
            val notes = obj.get("body")?.asString.orEmpty()
            ReleaseInfo(
                version = version,
                rawTag = tag,
                notes = notes,
                prerelease = obj.get("prerelease")?.asBoolean ?: false,
                publishedAt = obj.get("published_at")?.asString.orEmpty(),
                assets = parseAssets(obj),
                versionCode = parseVersionCodeMarker(notes)
            )
        }
    }

    /** 保存一份成功拉取的原始正文，供限流/断网时兜底（放 filesDir，不放 cacheDir 免得被系统清掉）。 */
    private fun writeCachedReleasesBody(body: String) {
        runCatching {
            val dir = File(context.filesDir, NOX_DIR).apply { mkdirs() }
            File(dir, RELEASES_CACHE_FILE).writeText(body)
        }
    }

    /** 读上一份成功快照；文件缺失或超过 [RELEASES_CACHE_MAX_AGE_MS] 视为无快照（过旧的数据会误报版本）。 */
    private fun readCachedReleases(): List<ReleaseInfo>? = runCatching {
        val file = File(File(context.filesDir, NOX_DIR), RELEASES_CACHE_FILE)
        if (!file.isFile) return null
        if (System.currentTimeMillis() - file.lastModified() > RELEASES_CACHE_MAX_AGE_MS) return null
        if (file.length() <= 0L || file.length() > RELEASES_CACHE_MAX_BYTES) return null
        parseReleasesBody(file.readText())
    }.getOrNull()

    /** 拉取失败 → 用户可读的错误（限流带上「还需等几分钟」，别让人以为是自己网络坏了）。 */
    private fun ReleasesFetch.toFailure(): UpdateCheckResult.Error = when (this) {
        is ReleasesFetch.HttpError -> {
            val message = if (rateLimitResetAt != null) {
                val waitMinutes = rateLimitWaitMinutes(rateLimitResetAt, System.currentTimeMillis())
                // 两句拼成一个 message：弹窗就一个正文区，分开要额外管道一个字段不划算。
                // 第二句必须保留——用户看到的「一会儿能检测到一会儿不能」就是它造成的。
                context.getString(R.string.about_rate_limited, waitMinutes) + "\n\n" +
                    context.getString(R.string.about_rate_limited_detail)
            } else {
                context.getString(R.string.about_http_error, statusCode)
            }
            UpdateCheckResult.Error(message)
        }
        is ReleasesFetch.NetworkError -> UpdateCheckResult.Error(
            message ?: context.getString(R.string.about_network_error)
        )
        ReleasesFetch.ParseError -> UpdateCheckResult.Error(context.getString(R.string.about_parse_error))
        is ReleasesFetch.Ok -> UpdateCheckResult.Error(context.getString(R.string.about_network_error))
    }

    /** 失败原因的一行描述，只进日志。 */
    private fun ReleasesFetch.describe(): String = when (this) {
        is ReleasesFetch.Ok -> "OK(${releases.size})"
        is ReleasesFetch.HttpError -> "HTTP $statusCode" + (rateLimitResetAt?.let { ", resetAt=$it" } ?: "")
        is ReleasesFetch.NetworkError -> "network: $message"
        ReleasesFetch.ParseError -> "parse-error"
    }

    /**
     * 从 Release 正文的 HTML 注释里读 versionCode。
     *
     * 约定：CI 在正文第一行写入 `<!-- aimax-versionCode:194 -->`（见 android-release.yml）。
     * HTML 注释在 GitHub 页面不渲染，用户看不到；API 返回的 body 原样带回来。
     * 旧 Release 没这行，返回 null，回退到「只比 versionName」的旧行为。
     */
    private fun parseVersionCodeMarker(body: String): Int? {
        val m = VERSION_CODE_MARKER.find(body) ?: return null
        return m.groupValues[1].toIntOrNull()
    }

    private fun toVersionUpdate(release: ReleaseInfo): VersionUpdate {
        val notes = release.notes.trim()
        // Release 正文由 CHANGELOG.md 解析生成（见 android-release.yml），结构与内置
        // changelog.json 同源：第一段是概括，之后每行 `- **短语**：说明` 是条目。
        // 这里还原成结构化数据，否则关于页会退化成分不了条的纯文本，
        // 与内置数据渲染出两种样式（用户看得见的格式不一致）。
        val (summary, items) = parseReleaseNotes(notes)
        return VersionUpdate(
            tag = release.rawTag,
            changelog = if (notes.isEmpty()) {
                context.getString(R.string.about_no_changelog)
            } else {
                cleanMarkdown(notes)
            },
            asset = selectUpdateAsset(release.assets, release.rawTag, preferredAbiToken(Build.SUPPORTED_ABIS.toList())),
            publishedAt = release.publishedAt,
            summary = summary,
            items = items,
            versionCode = release.versionCode
        )
    }

    /**
     * 把 Release 正文解析成「概括 + 条目」。
     *
     * 认得的格式（就是本仓库 CHANGELOG.md 的写法）：
     * ```
     * 一句话概括。
     *
     * - **短语**：说明
     * - **短语**：说明
     * ```
     * 认不出的格式一律退化为空 items，调用方会回落到 changelog 纯文本渲染。
     */
    private fun parseReleaseNotes(notes: String): Pair<String, List<ChangelogItem>> {
        if (notes.isBlank()) return "" to emptyList()
        val itemRegex = Regex("""^-\s+\*\*(.+?)\*\*(?:[（(][A-Za-z_][A-Za-z0-9_.]*[）)])?\s*[：:]\s*(.*)$""")
        // 分类小标题 → kind。与 scripts/parse-changelog.py 的 SECTION_KINDS 保持一致：
        // 同一份 CHANGELOG 两处解析，分类口径必须一致，否则 App 与 Release 页对不上。
        // 未收录的小标题不改变 kind，沿用上一个——纯排版小标题（如「### 细节」）
        // 不会把已分类的条目打回未分类。
        val kindByHeading = mapOf(
            "新增" to "added",
            "新功能" to "added",
            "改进" to "polished",
            "体验改进" to "polished",
            "交互改进" to "polished",
            "优化" to "improved",
            "性能优化" to "improved",
            "体验优化" to "improved",
            "修复" to "fixed",
            "问题修复" to "fixed",
            "上游同步" to "synced",
            "同步上游" to "synced",
        )
        var summary = ""
        var currentKind = ""
        val items = mutableListOf<ChangelogItem>()
        notes.lines().forEach { raw ->
            val line = raw.trim()
            if (line.isEmpty()) return@forEach
            if (line.startsWith("<!--")) return@forEach
            // ### 分类小标题：更新当前分类，不产出条目
            if (line.startsWith("###")) {
                currentKind = kindByHeading[line.removePrefix("###").trim()] ?: ""
                return@forEach
            }
            val m = itemRegex.find(line)
            if (m != null) {
                items += ChangelogItem(
                    title = m.groupValues[1].trim(),
                    detail = m.groupValues[2].trim(),
                    kind = currentKind
                )
                return@forEach
            }
            // 第一条非条目文本当作概括；后续散落文本忽略（不塞进条目，免得格式错乱）
            if (summary.isEmpty() && !line.startsWith("-") && !line.startsWith("*")) {
                summary = line
            }
        }
        return summary to items
    }

    /** 轻量清理 markdown：去掉行首标题符与粗体标记，并删除 GitHub 自动生成的标题/链接行，保留纯文本便于直接阅读。 */
    private fun cleanMarkdown(text: String): String = text
        .lines()
        .map { it.trimEnd().replace("**", "") }
        .map { it.replace(Regex("^#{1,6}\\s+"), "") }
        .filterNot { line ->
            val t = line.trim()
            t.startsWith("What's Changed") ||
                t.startsWith("What's New") ||
                t.startsWith("Full Changelog:")
        }
        .joinToString("\n")

    /** Releases 拉取结果：把「没有新版本」和「没拿到数据」彻底分开。 */
    private sealed interface ReleasesFetch {
        /** 成功拿到并解析出发布列表（列表为空也是成功，说明仓库真的没有 Release）。 */
        data class Ok(val releases: List<ReleaseInfo>) : ReleasesFetch

        /**
         * 非 2xx 响应。[rateLimitResetAt] 非空表示配额耗尽（GitHub 的 403/429），
         * 值为配额重置时刻的 epoch 秒，用来告诉用户还要等多久。
         */
        data class HttpError(val statusCode: Int, val rateLimitResetAt: Long?) : ReleasesFetch

        /** 网络层失败：DNS、超时、代理不通、TLS 失败等。 */
        data class NetworkError(val message: String?) : ReleasesFetch

        /** 响应体不是预期的 JSON 数组结构。 */
        data object ParseError : ReleasesFetch
    }

    private data class ReleaseInfo(
        val version: String,
        val rawTag: String,
        val notes: String,
        val prerelease: Boolean,
        val publishedAt: String = "",
        val assets: List<UpdateAsset>,
        /**
         * 本 Release 的 versionCode，从正文的 `<!-- aimax-versionCode:N -->` 注释读出。
         *
         * 为什么需要：只比 versionName 时，同版本号重发（1.0.7 → 1.0.7，只改内容）
         * 会被判成「已是最新」，装了旧包的人永远收不到通知。而真实区别在 versionCode。
         * 旧 Release（本次之前发的）正文里没有这个注释，解析为 null，按旧规则比对。
         */
        val versionCode: Int? = null
    )

    /** 解析 Release 的资产列表；`digest` 只认 sha256，其它算法（或缺失）一律置 null。 */
    private fun parseAssets(obj: com.google.gson.JsonObject): List<UpdateAsset> =
        obj.getAsJsonArray("assets")?.mapNotNull { el ->
            val asset = runCatching { el.asJsonObject }.getOrNull() ?: return@mapNotNull null
            val name = asset.get("name")?.asString ?: return@mapNotNull null
            val url = asset.get("browser_download_url")?.asString ?: return@mapNotNull null
            UpdateAsset(
                name = name,
                url = url,
                size = asset.get("size")?.asLong ?: 0L,
                sha256 = asset.get("digest")?.asString
                    ?.takeIf { it.startsWith(SHA256_PREFIX, ignoreCase = true) }
                    ?.substring(SHA256_PREFIX.length)
                    ?.takeIf { it.isNotBlank() }
            )
        } ?: emptyList()

    private companion object {
        const val GITHUB_RELEASES_API = "https://api.github.com/repos/steveneng2020/AiMax/releases"

        /**
         * atom 备用通道。网页端点，**不走 API 配额**（实测 HTTP 200，1.1s）。
         * 代价：不带 versionCode 标记、不带资产列表、不标预发布。
         */
        const val GITHUB_RELEASES_ATOM = "https://github.com/steveneng2020/AiMax/releases.atom"

        const val SHA256_PREFIX = "sha256:"

        const val TAG = "UpdateCheck"

        /** 与 `~/.nox` 同目录，AI 读更新信息时能一并看到快照。 */
        const val NOX_DIR = "nox"
        const val RELEASES_CACHE_FILE = "releases-snapshot.json"

        /** 快照最多用 7 天：再旧就可能与本机版本对不上，宁可报错也不误报。 */
        const val RELEASES_CACHE_MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000

        /** 快照上限 4MB，防止异常响应把文件写爆。 */
        const val RELEASES_CACHE_MAX_BYTES = 4L * 1024 * 1024

        /** Release 正文里的 versionCode 标记，由 CI 写入：`<!-- aimax-versionCode:194 -->`。 */
        val VERSION_CODE_MARKER = Regex("""<!--\s*aimax-versionCode:\s*(\d+)\s*-->""")

        val SHARED_CLIENT by lazy {
            okhttp3.OkHttpClient.Builder()
                .proxyAuthenticator(com.nox.core.net.AppProxy.okHttpAuthenticator)
                .build()
        }
    }
}

/**
 * 限流判定：GitHub 超配额返 403，标准限流码是 429。
 *
 * 单独抽出来是因为它决定了「到底要不要告诉用户去等」——403 当普通错误处理
 * 会把「等一会就好」变成「检查失败」，用户会反复重试白白耗更多配额。
 */
internal fun preferBundledReleaseMetadata(remote: VersionUpdate, bundled: VersionUpdate): VersionUpdate =
    remote.copy(
        publishedAt = bundled.publishedAt,
        summary = bundled.summary,
        items = bundled.items,
        changelog = bundled.changelog
    )

internal fun isRateLimitedStatus(statusCode: Int): Boolean = statusCode == 403 || statusCode == 429

/**
 * 限流重置还要等多少分钟（向上取整，最少 1 分钟）。
 *
 * resetAt 是 epoch 秒；当前时间已过重置点（或系统时间偏差导致算出负数）时返回 1，
 * 不返回 0——已过期却还报限流说明这次响应拿的就是旧配额，等一下重试即可。
 */
internal fun rateLimitWaitMinutes(resetAtEpochSeconds: Long, nowEpochMillis: Long): Int {
    val waitSeconds = resetAtEpochSeconds - nowEpochMillis / 1000
    if (waitSeconds <= 0) return 1
    return ((waitSeconds + 59) / 60).toInt()
}

/**
 * 从资产名里抠版本码：`AiMax-arm64-1.0.7-vc197-20261129.apk` → 197。
 *
 * 单个 HTML 里有多个同名条目（文件、校验、镜像都指向同一 APK），取第一个匹配就够。
 * 找不到返回 null：旧 Release 的资产名里没这段，调用方退化为「只比 versionName」。
 */
internal fun parseVersionCodeFromAssetName(html: String): Int? {
    if (html.isBlank()) return null
    val m = Regex("""AiMax-[a-z0-9_]+-[0-9.]+-vc(\d+)-""").find(html) ?: return null
    return m.groupValues[1].toIntOrNull()
}

/**
 * atom 的 HTML 正文 → CHANGELOG 风格纯文本。
 *
 * 只处理本仓库用到的四种结构：段落、`<h3>` 小标题、`<li><strong>X</strong>：说明` 条目、
 * `<strong>`/`<code>` 内联标记。认不出的标签一律剥掉，宁可少样式也不要吐标签。
 *
 * 放在文件级是为了能单测：它是 atom 兜底通道的唯一格式转换点，
 * 一旦转错，关于页会把 HTML 标签当正文显示，或条目全丢。
 */
internal fun atomHtmlToNotes(html: String): String {
    if (html.isBlank()) return ""
    var s = html
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&amp;", "&") // 放最后，避免把 &amp;lt; 二次解码
    s = s.replace(Regex("<h3>\\s*(.*?)\\s*</h3>", RegexOption.DOT_MATCHES_ALL)) { m ->
        "\n### ${m.groupValues[1].trim()}\n"
    }
    s = s.replace(Regex("<li>\\s*(.*?)\\s*</li>", RegexOption.DOT_MATCHES_ALL)) { m ->
        "\n- ${m.groupValues[1].trim()}\n"
    }
    s = s.replace(Regex("<p>\\s*(.*?)\\s*</p>", RegexOption.DOT_MATCHES_ALL)) { m ->
        "\n${m.groupValues[1].trim()}\n"
    }
    // <strong>X</strong> → **X**，让 parseReleaseNotes 的条目正则能认出来
    s = s.replace(Regex("<strong>\\s*(.*?)\\s*</strong>", RegexOption.DOT_MATCHES_ALL)) { m ->
        "**${m.groupValues[1].trim()}**"
    }
    s = s.replace(Regex("</?code>"), "")
    s = s.replace(Regex("<[^>]+>"), "") // 剩余未知标签直接剥掉
    return s.lines()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .joinToString("\n")
        .trim()
}

/**
 * 设备主 ABI 对应的资产名架构段：按 [supportedAbis] 的优先顺序取第一个支持的架构
 * （`arm64-v8a` → `arm64`，`x86_64` → `x86_64`）。都不支持时返回 null，调用方退回 universal 包。
 */
internal fun preferredAbiToken(supportedAbis: List<String>): String? =
    supportedAbis.firstNotNullOfOrNull { abi ->
        when (abi.lowercase()) {
            "arm64-v8a" -> "arm64"
            "x86_64" -> "x86_64"
            else -> null
        }
    }

/**
 * Release 资产名里可能出现的品牌前缀。
 *
 * 历史原因保留两种：上游 CI 产 `nox-*`，本仓库 CI 产 `AiMax-*`（含构建日期与更新摘要）。
 * 只认一个前缀会让另一边的包永远匹配不到——实测改名后一度导致应用内更新退化为跳浏览器。
 */
private val UPDATE_ASSET_PREFIXES = listOf("AiMax", "nox")

/**
 * 从 Release 资产里挑出更新包。
 *
 * 资产命名由 CI 决定（`AiMax-<架构>-<版本>[-vc<N>][-<摘要>]-<日期>.apk`，
 * 见 `.github/workflows/android-release.yml`）。同一 Release 里还混着 `mapping.txt.gz`，
 * 所以只认 `.apk` 结尾。
 *
 * **为什么不能简单地取第一个前缀匹配**：2026-11-29 把版本码编进资产名时，
 * GitHub 不会删掉同名 tag 下的旧资产，于是一个 Release 里同时存在
 *   AiMax-arm64-1.0.7-20261129.apk        （旧，vc197）
 *   AiMax-arm64-1.0.7-vc198-20261129.apk （新，vc198）
 * 前缀匹配会先命中旧包，装完仍是 197，下次检查又提示有更新——无限循环。
 * 所以带 `-vc<N>` 的资产优先级更高，号大者胜出；都带或都不带时维持列表顺序。
 *
 * 退让顺序：精确名 → 带 vc 的架构包 → 架构包 → universal。
 */
internal fun selectUpdateAsset(assets: List<UpdateAsset>, rawTag: String, abiToken: String?): UpdateAsset? {
    val apks = assets.filter { it.name.endsWith(".apk", ignoreCase = true) }

    /** 从单个资产名里取 `-vc<N>-` 的 N；无则 null。 */
    fun versionCodeOf(name: String): Int? =
        Regex("""-vc(\d+)-""").find(name)?.groupValues?.get(1)?.toIntOrNull()

    /** 带版本码的优先，号大的优先；与 versionCode 缺失（旧包）时排后面。 */
    fun bestOf(candidates: List<UpdateAsset>): UpdateAsset? = candidates
        .maxWithOrNull(
            compareBy<UpdateAsset> { versionCodeOf(it.name) ?: -1 }
                // 同号（或都无号）时保持 API 返回顺序：用负下标让靠前者胜出
                .thenBy { -apks.indexOf(it) }
        )

    for (prefix in UPDATE_ASSET_PREFIXES) {
        if (abiToken != null) {
            apks.firstOrNull { it.name.equals("$prefix-$abiToken-$rawTag.apk", ignoreCase = true) }?.let { return it }
            bestOf(apks.filter { it.name.startsWith("$prefix-$abiToken-", ignoreCase = true) })?.let { return it }
        }
        bestOf(apks.filter { it.name.startsWith("$prefix-universal-", ignoreCase = true) })?.let { return it }
    }
    return null
}
