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
     * 该 Release 的 versionCode（从正文的 `<!-- aigo-versionCode:N -->` 读出）。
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
                val outcome = fetchReleases()
                val releases = when (outcome) {
                    is ReleasesFetch.Ok -> outcome.releases
                    else -> {
                        // 失败时优先用上一份成功快照判定：限流/断网时宁可给出「基于 N 小时前的数据」，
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
     * 合并策略按 tag 去重且**优先保留远端**：远端那条带 `asset`，
     * 更新检查靠它下载；内置那条只有说明文字。
     * 任一侧为空时直接返回另一侧，所以「网络挂了」只会少掉新版本，
     * 不会变成空白页。
     */
    suspend fun fetchAllReleases(): List<VersionUpdate> = withContext(Dispatchers.IO) {
        val bundled = readBundledChangelog()
        val remote = runCatching {
            // 同上：失败（限流/断网）时退到本地快照，别让关于页因为一次 403 变成空列表。
            val remoteReleases = when (val outcome = fetchReleases()) {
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
        remote.forEach { merged[it.tag] = it }
        bundled.forEach { entry ->
            if (!merged.containsKey(entry.tag)) {
                merged[entry.tag] = entry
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
     * 约定：CI 在正文第一行写入 `<!-- aigo-versionCode:194 -->`（见 android-release.yml）。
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
        val itemRegex = Regex("""^-\s+\*\*(.+?)\*\*\s*[：:]\s*(.*)$""")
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
         * 本 Release 的 versionCode，从正文的 `<!-- aigo-versionCode:N -->` 注释读出。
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
        const val GITHUB_RELEASES_API = "https://api.github.com/repos/steveneng2020/AiGo/releases"
        const val SHA256_PREFIX = "sha256:"

        const val TAG = "UpdateCheck"

        /** 与 `~/.nox` 同目录，AI 读更新信息时能一并看到快照。 */
        const val NOX_DIR = "nox"
        const val RELEASES_CACHE_FILE = "releases-snapshot.json"

        /** 快照最多用 7 天：再旧就可能与本机版本对不上，宁可报错也不误报。 */
        const val RELEASES_CACHE_MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000

        /** 快照上限 4MB，防止异常响应把文件写爆。 */
        const val RELEASES_CACHE_MAX_BYTES = 4L * 1024 * 1024

        /** Release 正文里的 versionCode 标记，由 CI 写入：`<!-- aigo-versionCode:194 -->`。 */
        val VERSION_CODE_MARKER = Regex("""<!--\s*aigo-versionCode:\s*(\d+)\s*-->""")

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
 * 历史原因保留两种：上游 CI 产 `nox-*`，本仓库 CI 产 `AiGo-*`（含构建日期与更新摘要）。
 * 只认一个前缀会让另一边的包永远匹配不到——实测改名后一度导致应用内更新退化为跳浏览器。
 */
private val UPDATE_ASSET_PREFIXES = listOf("AiGo", "nox")

/**
 * 从 Release 资产里挑出更新包。
 *
 * 资产命名由 CI 决定（`AiGo-<架构>-<版本>-<摘要>.apk`，见 `.github/workflows/android-release.yml`）。
 * 同一 Release 里还混着 `mapping.txt.gz`，所以只认 `.apk` 结尾；精确名没命中时依次退让为
 * 「含架构段」→ `universal`，都不命中返回 null（该版本没有可用安装包，只能去浏览器下载）。
 * 一律按 API 返回的资产名匹配，不自己拼下载 URL——CI 曾因段序拼错导致资产匹配不上。
 */
internal fun selectUpdateAsset(assets: List<UpdateAsset>, rawTag: String, abiToken: String?): UpdateAsset? {
    val apks = assets.filter { it.name.endsWith(".apk", ignoreCase = true) }
    for (prefix in UPDATE_ASSET_PREFIXES) {
        if (abiToken != null) {
            apks.firstOrNull { it.name.equals("$prefix-$abiToken-$rawTag.apk", ignoreCase = true) }?.let { return it }
            apks.firstOrNull { it.name.startsWith("$prefix-$abiToken-", ignoreCase = true) }?.let { return it }
        }
        apks.firstOrNull { it.name.startsWith("$prefix-universal-", ignoreCase = true) }?.let { return it }
    }
    return null
}
